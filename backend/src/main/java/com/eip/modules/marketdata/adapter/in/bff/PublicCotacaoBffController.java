package com.eip.modules.marketdata.adapter.in.bff;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.marketdata.domain.port.in.ConsultarCotacaoUseCase;
import com.eip.modules.marketdata.domain.port.in.ConsultarCotacaoUseCase.CotacaoView;

/**
 * Cotacoes da home publica (sem login). Lista fixa de moedas, servida pelo mesmo cache do endpoint autenticado, para
 * nao expor a fonte externa a consultas arbitrarias de trafego anonimo.
 */
@RestController
@RequestMapping("/bff/public/mercado")
public class PublicCotacaoBffController {

    static final List<String> MOEDAS = List.of("USD", "EUR", "CNY");

    private final ConsultarCotacaoUseCase useCase;

    public PublicCotacaoBffController(ConsultarCotacaoUseCase useCase) {
        this.useCase = useCase;
    }

    @GetMapping("/cotacoes")
    public List<CotacaoView> cotacoes() {
        return useCase.cotacoes(MOEDAS);
    }
}
