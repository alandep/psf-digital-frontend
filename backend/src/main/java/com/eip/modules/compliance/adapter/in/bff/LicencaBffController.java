package com.eip.modules.compliance.adapter.in.bff;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.ExportacaoBloqueadaDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaDetalheDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaEntradaDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaKpisDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaPaginaDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.ValidacaoExportacaoDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.VerificacaoDTO;
import com.eip.modules.compliance.api.ExportacaoBloqueadaPort;
import com.eip.modules.compliance.application.LicencaApplicationService;
import com.eip.modules.compliance.application.LicencaApplicationService.Entrada;
import com.eip.modules.compliance.application.LicencaFiltroMotor.Filtro;
import com.eip.modules.compliance.application.LicencaRelatorioService;
import com.eip.modules.compliance.application.ValidacaoExportacaoService;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Risco;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;

import lombok.RequiredArgsConstructor;

/**
 * Tela Compliance &amp; Licencas (docs/licencas-contract.md, secao 3): lista paginada, KPIs, cadastro, edicao,
 * renovar/suspender/cancelar, validar licenca, validar exportacao e exportacoes bloqueadas. RBAC por
 * {@code compliance/licencas}; identificador de outro Tenant responde 404.
 */
@RestController
@RequestMapping("/bff/compliance/licencas")
@RequiredArgsConstructor
public class LicencaBffController {

    private final LicencaApplicationService service;
    private final ValidacaoExportacaoService validacaoExportacao;
    private final ExportacaoBloqueadaPort bloqueadas;
    private final LicencaRelatorioService relatorio;

    /** Corpo de renovar. */
    public record RenovarBody(LocalDate expiryDate) {
    }

    /** Corpo de suspender e cancelar. */
    public record MotivoBody(String reason) {
    }

    /** Corpo de validar exportacao. */
    public record ValidarExportacaoBody(UUID exportId) {
    }

    @GetMapping
    @PreAuthorize(ComplianceRbac.VIEW)
    public LicencaPaginaDTO listar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID orgaoId,
            @RequestParam(required = false) String pais,
            @RequestParam(required = false) String risco,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeFim,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return LicencaBffMapper.pagina(
                service.listar(filtro(q, tipo, status, orgaoId, pais, risco, validadeInicio, validadeFim), page, size));
    }

    @GetMapping("/kpis")
    @PreAuthorize(ComplianceRbac.VIEW)
    public LicencaKpisDTO kpis(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID orgaoId,
            @RequestParam(required = false) String pais,
            @RequestParam(required = false) String risco,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeFim) {
        return LicencaBffMapper.kpis(
                service.kpis(filtro(q, tipo, status, orgaoId, pais, risco, validadeInicio, validadeFim)));
    }

    @GetMapping("/exportacoes-bloqueadas")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<ExportacaoBloqueadaDTO> exportacoesBloqueadas() {
        return bloqueadas.listarBloqueadas().stream().map(LicencaBffMapper::bloqueada).toList();
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize(ComplianceRbac.EXPORT)
    public ResponseEntity<byte[]> relatorioPdf(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID orgaoId,
            @RequestParam(required = false) String pais,
            @RequestParam(required = false) String risco,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validadeFim) {
        byte[] pdf = relatorio.pdf(filtro(q, tipo, status, orgaoId, pais, risco, validadeInicio, validadeFim));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("licencas.pdf").build().toString())
                .contentType(MediaType.APPLICATION_PDF).body(pdf);
    }

    @GetMapping("/{id}")
    @PreAuthorize(ComplianceRbac.VIEW)
    public LicencaDetalheDTO detalhe(@PathVariable UUID id) {
        return LicencaBffMapper.detalhe(service.detalhe(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(ComplianceRbac.CREATE)
    public LicencaDetalheDTO criar(@RequestBody LicencaEntradaDTO body) {
        return LicencaBffMapper.detalhe(service.criar(entrada(body)));
    }

    @PutMapping("/{id}")
    @PreAuthorize(ComplianceRbac.EDIT)
    public LicencaDetalheDTO atualizar(@PathVariable UUID id, @RequestBody LicencaEntradaDTO body) {
        return LicencaBffMapper.detalhe(service.atualizar(id, entrada(body)));
    }

    @PostMapping("/{id}/renovar")
    @PreAuthorize(ComplianceRbac.EDIT)
    public LicencaDetalheDTO renovar(@PathVariable UUID id, @RequestBody RenovarBody body) {
        return LicencaBffMapper.detalhe(service.renovar(id, body == null ? null : body.expiryDate()));
    }

    @PostMapping("/{id}/suspender")
    @PreAuthorize(ComplianceRbac.EDIT)
    public LicencaDetalheDTO suspender(@PathVariable UUID id, @RequestBody MotivoBody body) {
        return LicencaBffMapper.detalhe(service.suspender(id, body == null ? null : body.reason()));
    }

    @PostMapping("/{id}/cancelar")
    @PreAuthorize(ComplianceRbac.EDIT)
    public LicencaDetalheDTO cancelar(@PathVariable UUID id, @RequestBody MotivoBody body) {
        return LicencaBffMapper.detalhe(service.cancelar(id, body == null ? null : body.reason()));
    }

    @PostMapping("/{id}/validar")
    @PreAuthorize(ComplianceRbac.VALIDATE)
    public List<VerificacaoDTO> validar(@PathVariable UUID id) {
        return LicencaBffMapper.verificacoes(service.validar(id).verificacoes());
    }

    @PostMapping("/validar-exportacao")
    @PreAuthorize(ComplianceRbac.VALIDATE)
    public ValidacaoExportacaoDTO validarExportacao(@RequestBody ValidarExportacaoBody body) {
        if (body == null || body.exportId() == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "exportId", "Campo obrigat\u00f3rio");
        }
        return LicencaBffMapper.validacao(validacaoExportacao.validar(body.exportId()));
    }

    // ------------------------------------------------------------------ utilitarios

    static Filtro filtro(String q, String tipo, String status, UUID orgaoId, String pais, String risco,
            LocalDate inicio, LocalDate fim) {
        return new Filtro(q, tipo, enumParam(StatusLicenca.class, status, "status"), orgaoId, pais,
                enumParam(Risco.class, risco, "risco"), inicio, fim);
    }

    private static <E extends Enum<E>> E enumParam(Class<E> tipo, String v, String campo) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(tipo, v.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", campo, "Valor inv\u00e1lido: " + v);
        }
    }

    private static Entrada entrada(LicencaEntradaDTO b) {
        if (b == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo obrigat\u00f3rio");
        }
        return new Entrada(b.officialNumber(), b.licenseType() == null ? null : b.licenseType().name(),
                uuid(b.companyId(), "companyId"), uuid(b.productId(), "productId"), b.destinationCountryCode(),
                uuid(b.regulatoryBodyId(), "regulatoryBodyId"), b.issueDate(), b.expiryDate(),
                uuid(b.responsibleId(), "responsibleId"), uuid(b.exportId(), "exportId"),
                uuid(b.contractId(), "contractId"), b.notes(), b.version());
    }

    static UUID uuid(String v, String campo) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(v.trim());
        } catch (IllegalArgumentException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", campo, "Identificador inv\u00e1lido");
        }
    }
}
