package com.eip.modules.compliance.adapter.in.bff;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.SincronizacaoResumoDTO;
import com.eip.modules.compliance.application.LicencaSincronizacaoService;
import com.eip.modules.compliance.application.LicencaSincronizacaoService.Resumo;

import lombok.RequiredArgsConstructor;

/** "Sincronizar" licencas: consulta somente leitura aos orgaos (requisitos 17.x). */
@RestController
@RequestMapping("/bff/compliance/licencas")
@RequiredArgsConstructor
public class LicencaSincronizacaoBffController {

    private final LicencaSincronizacaoService service;

    @PostMapping("/sincronizar")
    @PreAuthorize(ComplianceRbac.EDIT)
    public SincronizacaoResumoDTO sincronizar() {
        Resumo r = service.sincronizar();
        return new SincronizacaoResumoDTO(r.consultadas(), r.atualizadas(), r.semIntegracao(), r.comFalha(),
                r.naoConfigurado());
    }
}
