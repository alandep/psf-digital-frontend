package com.eip.modules.compliance.adapter.in.bff;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.ExigenciaPaisDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.ExigenciaPaisMapper;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.RestricaoDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.TimelineEventoDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.VerificacaoDTO;
import com.eip.modules.compliance.application.LicencaApplicationService;
import com.eip.modules.compliance.application.LicencaApplicationService.Detalhe;
import com.eip.modules.compliance.application.RestricoesService;

import lombok.RequiredArgsConstructor;

/**
 * Abas do detalhe da licenca: Validacoes, Exigencias, Restricoes e Timeline (requisitos 12.1 a 12.12). Somente
 * leitura; os dados vem do que esta persistido. Sem exigencia cadastrada a aba devolve lista vazia (Sem_Dados).
 */
@RestController
@RequestMapping("/bff/compliance/licencas/{id}")
@RequiredArgsConstructor
public class LicencaDetalheBffController {

    private final LicencaApplicationService service;
    private final RestricoesService restricoes;

    @GetMapping("/validacoes")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<VerificacaoDTO> validacoes(@PathVariable UUID id) {
        return LicencaBffMapper.verificacoes(service.detalhe(id).verificacoes());
    }

    @GetMapping("/exigencias")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<ExigenciaPaisDTO> exigencias(@PathVariable UUID id) {
        return ExigenciaPaisMapper.paraDto(service.exigencias(id));
    }

    @GetMapping("/restricoes")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<RestricaoDTO> restricoes(@PathVariable UUID id) {
        Detalhe d = service.detalhe(id);
        var l = d.item().linha();
        return restricoes.doPaisEProduto(l.paisDestino(), l.productId()).stream()
                .map(LicencaBffMapper::restricao).toList();
    }

    @GetMapping("/timeline")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<TimelineEventoDTO> timeline(@PathVariable UUID id, @RequestParam(required = false) Integer page) {
        Map<UUID, String> nomes = service.nomesUsuarios();
        return service.timeline(id, page).stream().map(e -> LicencaBffMapper.evento(e, nomes)).toList();
    }
}
