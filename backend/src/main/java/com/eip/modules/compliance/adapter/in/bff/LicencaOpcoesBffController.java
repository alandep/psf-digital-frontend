package com.eip.modules.compliance.adapter.in.bff;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.OpcaoDTO;
import com.eip.modules.compliance.application.LicencaApplicationService;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.TipoOpcao;

import lombok.RequiredArgsConstructor;

/**
 * Combos da tela de licencas. O caminho literal {@code /opcoes/...} tem precedencia sobre
 * {@code /{id}} do {@link LicencaBffController}. Paises e orgaos ficam em {@code /bff/referencias}.
 * Nao existe modulo de contratos: {@code contratos} lista as exportacoes do Tenant, como em embarques.
 */
@RestController
@RequestMapping("/bff/compliance/licencas/opcoes")
@RequiredArgsConstructor
public class LicencaOpcoesBffController {

    private final LicencaApplicationService service;

    @GetMapping("/empresas")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<OpcaoDTO> empresas() {
        return listar(TipoOpcao.EMPRESA);
    }

    @GetMapping("/produtos")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<OpcaoDTO> produtos() {
        return listar(TipoOpcao.PRODUTO);
    }

    @GetMapping("/responsaveis")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<OpcaoDTO> responsaveis() {
        return listar(TipoOpcao.RESPONSAVEL);
    }

    @GetMapping("/exportacoes")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<OpcaoDTO> exportacoes() {
        return listar(TipoOpcao.EXPORTACAO);
    }

    @GetMapping("/contratos")
    @PreAuthorize(ComplianceRbac.VIEW)
    public List<OpcaoDTO> contratos() {
        return listar(TipoOpcao.EXPORTACAO);
    }

    private List<OpcaoDTO> listar(TipoOpcao tipo) {
        return service.opcoes(tipo).stream().map(o -> new OpcaoDTO(o.id(), o.nome())).toList();
    }
}
