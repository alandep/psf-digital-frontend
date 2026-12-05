package com.eip.modules.reference.adapter.in.bff;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase;
import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase.ItemView;
import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase.PortoView;
import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase.RefOptionView;

import lombok.RequiredArgsConstructor;

/**
 * Cadastros de referência para combos. Sem {@code @PreAuthorize}: a cadeia de
 * segurança do BFF já exige autenticação em {@code /bff/**}.
 */
@RestController
@RequestMapping("/bff/referencias")
@RequiredArgsConstructor
public class ReferenciaBffController {

    private final ConsultarReferenciasUseCase useCase;

    @GetMapping("/portos")
    public List<PortoView> portos(@RequestParam(required = false) String tipo,
                                  @RequestParam(required = false) String pais,
                                  @RequestParam(required = false) String q) {
        return useCase.portos(tipo, pais, q);
    }

    @GetMapping("/incoterms")
    public List<ItemView> incoterms() {
        return useCase.incoterms();
    }

    @GetMapping("/modais")
    public List<ItemView> modais() {
        return useCase.modais();
    }

    @GetMapping("/unidades")
    public List<ItemView> unidades() {
        return useCase.unidades();
    }

    @GetMapping("/orgaos-reguladores")
    public List<RefOptionView> orgaosReguladores() {
        return useCase.orgaosReguladores();
    }

    @GetMapping("/moedas")
    public List<ItemView> moedas() {
        return useCase.moedas();
    }
}
