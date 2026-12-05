package com.eip.modules.compliance.adapter.in.bff;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.PlanoAcaoDTO;
import com.eip.modules.compliance.application.PlanoAcaoService;
import com.eip.modules.compliance.application.PlanoAcaoService.Entrada;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.PlanoAcaoPrioridade;
import com.eip.modules.compliance.domain.model.PlanoAcaoStatus;
import com.eip.modules.compliance.domain.port.out.LicencaPlanoAcaoPort.Evidencia;
import com.eip.modules.compliance.domain.port.out.LicencaPlanoAcaoPort.Plano;

import lombok.RequiredArgsConstructor;

/** Aba Planos de Acao da licenca e evidencias (requisitos 12.7 e 12.9). */
@RestController
@RequestMapping("/bff/compliance/licencas/{id}/planos-acao")
@RequiredArgsConstructor
public class PlanoAcaoBffController {

    private final PlanoAcaoService service;

    /** Corpo de POST e PUT (campos do {@link PlanoAcaoDTO}); {@code version} so no PUT. */
    public record PlanoEntrada(String title, String description, String responsibleId, LocalDate dueDate,
            String priority, String status, Long version) {
    }

    /** Evidencia anexada (metadados; o download usa URL assinada em outro endpoint, quando houver). */
    public record EvidenciaDTO(String id, String planId, String fileName, String contentType, long sizeBytes,
            String uploadedBy, Instant uploadedAt) {
    }

    @GetMapping
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<PlanoAcaoDTO> listar(@PathVariable UUID id) {
        return service.listar(id).stream().map(PlanoAcaoBffController::dto).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(ComplianceRbac.EDIT)
    public PlanoAcaoDTO criar(@PathVariable UUID id, @RequestBody PlanoEntrada body) {
        return dto(service.criar(id, entrada(body)));
    }

    @PutMapping("/{planoId}")
    @PreAuthorize(ComplianceRbac.EDIT)
    public PlanoAcaoDTO atualizar(@PathVariable UUID id, @PathVariable UUID planoId, @RequestBody PlanoEntrada body) {
        return dto(service.atualizar(id, planoId, entrada(body)));
    }

    @GetMapping("/{planoId}/evidencias")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<EvidenciaDTO> evidencias(@PathVariable UUID id, @PathVariable UUID planoId) {
        return service.evidencias(id, planoId).stream().map(PlanoAcaoBffController::dto).toList();
    }

    @PostMapping(value = "/{planoId}/evidencias", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(ComplianceRbac.EDIT)
    public EvidenciaDTO anexar(@PathVariable UUID id, @PathVariable UUID planoId,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Arquivo ausente ou vazio.");
        }
        try {
            return dto(service.anexarEvidencia(id, planoId, file.getOriginalFilename(), file.getBytes()));
        } catch (IOException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Falha ao ler o arquivo enviado.");
        }
    }

    private static PlanoAcaoDTO dto(Plano p) {
        return new PlanoAcaoDTO(p.id().toString(), p.titulo(), p.descricao(), LicencaBffMapper.str(p.responsavelId()),
                p.responsavelNome(), p.prazo(), LicencaBffMapper.enumOuNulo(PlanoAcaoPrioridade.class, p.prioridade()),
                LicencaBffMapper.enumOuNulo(PlanoAcaoStatus.class, p.status()), p.version());
    }

    private static EvidenciaDTO dto(Evidencia e) {
        return new EvidenciaDTO(e.id().toString(), e.planoId().toString(), e.nome(), e.contentType(),
                e.tamanhoBytes(), LicencaBffMapper.str(e.enviadoPor()), e.enviadoEm());
    }

    private static Entrada entrada(PlanoEntrada b) {
        if (b == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo obrigat\u00f3rio");
        }
        return new Entrada(b.title(), b.description(), LicencaBffController.uuid(b.responsibleId(), "responsibleId"),
                b.dueDate(), b.priority(), b.status(), b.version());
    }
}
