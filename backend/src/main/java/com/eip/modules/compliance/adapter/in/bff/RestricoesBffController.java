package com.eip.modules.compliance.adapter.in.bff;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.RestricaoDTO;
import com.eip.modules.compliance.application.RestricoesService;
import com.eip.modules.compliance.application.RestricoesService.Entrada;
import com.eip.modules.compliance.domain.model.ComplianceException;

import lombok.RequiredArgsConstructor;

/** Painel "Restricoes e Embargos Ativos": lista de vigentes, cadastro e encerramento (requisitos 9.2 a 9.8). */
@RestController
@RequestMapping("/bff/compliance/restricoes")
@RequiredArgsConstructor
public class RestricoesBffController {

    private final RestricoesService service;

    /** Corpo de cadastro (campos do {@link RestricaoDTO}). */
    public record RestricaoEntrada(String countryCode, String productId, String type, String severity,
            String description, LocalDate startDate, LocalDate endDate, String source, String sourceUrl) {
    }

    @GetMapping
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<RestricaoDTO> vigentes() {
        return service.vigentes().stream().map(LicencaBffMapper::restricao).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(ComplianceRbac.EDIT)
    public RestricaoDTO criar(@RequestBody RestricaoEntrada b) {
        if (b == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "body", "Corpo obrigat\u00f3rio");
        }
        return LicencaBffMapper.restricao(service.criar(new Entrada(b.countryCode(),
                LicencaBffController.uuid(b.productId(), "productId"), b.type(), b.severity(), b.description(),
                b.startDate(), b.endDate(), b.source(), b.sourceUrl())));
    }

    @PostMapping("/{id}/encerrar")
    @PreAuthorize(ComplianceRbac.EDIT)
    public RestricaoDTO encerrar(@PathVariable UUID id) {
        return LicencaBffMapper.restricao(service.encerrar(id));
    }
}
