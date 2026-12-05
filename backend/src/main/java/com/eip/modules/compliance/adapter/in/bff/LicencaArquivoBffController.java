package com.eip.modules.compliance.adapter.in.bff;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaDetalheDTO;
import com.eip.modules.compliance.ai.ComplianceAiService.Insight;
import com.eip.modules.compliance.application.LicencaArquivoService;
import com.eip.modules.compliance.application.LicencaArquivoService.Download;
import com.eip.modules.compliance.application.LicencaArquivoService.OcrView;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.port.out.LicencaDocumentoPort.Documento;

import lombok.RequiredArgsConstructor;

/** Anexos, OCR e resumo de IA da licenca (docs/licencas-contract.md, requisitos 12.10 e 22.x). */
@RestController
@RequestMapping("/bff/compliance/licencas/{id}")
@RequiredArgsConstructor
public class LicencaArquivoBffController {

    private final LicencaArquivoService service;

    /** Anexo (metadados); {@code ocrStatus} = NAO_EXECUTADO, CONCLUIDO, FALHA ou SEM_FRANQUIA. */
    public record DocumentoDTO(String id, String licenseId, String fileName, String contentType, long sizeBytes,
            String ocrStatus, String uploadedBy, Instant uploadedAt) {
    }

    public record DownloadDTO(String url, Instant expiresAt) {
    }

    public record SugestaoDTO(String field, String currentValue, String suggestedValue, double confidence) {
    }

    public record OcrDTO(String documentId, String ocrStatus, int score, boolean needsReview,
            List<String> discrepancies, List<SugestaoDTO> suggestions) {
    }

    /** Campos aceitos pelo usuario (nomes de {@code LicencaEntradaDTO}). */
    public record AplicarBody(List<String> fields) {
    }

    public record IaDTO(String summary, List<String> suggestions, String model, Instant generatedAt, boolean cached,
            int discarded) {
    }

    @GetMapping("/documentos")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<DocumentoDTO> listar(@PathVariable UUID id) {
        return service.listar(id).stream().map(LicencaArquivoBffController::dto).toList();
    }

    @PostMapping(value = "/documentos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(ComplianceRbac.EDIT)
    public DocumentoDTO anexar(@PathVariable UUID id,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Arquivo ausente ou vazio.");
        }
        try {
            return dto(service.anexar(id, file.getOriginalFilename(), file.getBytes()));
        } catch (IOException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "file", "Falha ao ler o arquivo enviado.");
        }
    }

    @GetMapping("/documentos/{docId}/download")
    @PreAuthorize(ComplianceRbac.VIEW)
    public DownloadDTO download(@PathVariable UUID id, @PathVariable UUID docId) {
        Download d = service.download(id, docId);
        return new DownloadDTO(d.url(), d.expiresAt() == null ? null : d.expiresAt().toInstant());
    }

    @PostMapping("/documentos/{docId}/ocr")
    @PreAuthorize(ComplianceRbac.EDIT)
    public OcrDTO ocr(@PathVariable UUID id, @PathVariable UUID docId) {
        OcrView v = service.extrair(id, docId);
        return new OcrDTO(v.documentoId().toString(), v.ocrStatus(), v.score(), v.needsReview(), v.discrepancias(),
                v.sugestoes().stream()
                        .map(s -> new SugestaoDTO(s.campo(), s.valorAtual(), s.valorSugerido(), s.confianca()))
                        .toList());
    }

    @PostMapping("/documentos/{docId}/aplicar-sugestao")
    @PreAuthorize(ComplianceRbac.EDIT)
    public LicencaDetalheDTO aplicar(@PathVariable UUID id, @PathVariable UUID docId,
            @RequestBody AplicarBody body) {
        return LicencaBffMapper.detalhe(service.aplicarSugestao(id, docId, body == null ? null : body.fields()));
    }

    @GetMapping("/ia")
    @PreAuthorize(ComplianceRbac.VIEW)
    public IaDTO ia(@PathVariable UUID id) {
        Insight i = service.resumoIa(id);
        return new IaDTO(i.summary(), i.suggestions(), i.model(),
                i.generatedAt() == null ? null : i.generatedAt().toInstant(), i.cached(), i.discarded());
    }

    private static DocumentoDTO dto(Documento d) {
        return new DocumentoDTO(d.id().toString(), d.licencaId().toString(), d.nome(), d.contentType(),
                d.tamanhoBytes(), d.ocrStatus(), LicencaBffMapper.str(d.enviadoPor()), d.enviadoEm());
    }
}
