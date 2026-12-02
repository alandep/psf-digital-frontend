package com.eip.modules.reference.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase.PortoView;

class ReferenciaServiceTest {

    @Test
    void listasEstaticasSeguemOContrato() {
        assertThat(ReferenciaService.INCOTERMS).hasSize(11);
        assertThat(ReferenciaService.MODAIS).extracting("codigo").containsExactly(
                "MARITIMO", "AEREO", "RODOVIARIO", "FERROVIARIO", "FLUVIAL", "POSTAL", "MULTIMODAL");
        assertThat(ReferenciaService.UNIDADES).extracting("codigo")
                .containsExactly("TON", "KG", "SC60", "UN", "L", "M3", "CX", "FD");
        assertThat(ReferenciaService.MOEDAS).extracting("codigo")
                .containsExactly("USD", "EUR", "BRL", "CNY", "GBP", "JPY");
    }

    @Test
    void filtraPorPaisBuscaSemAcentoDedupEOrdenaPorNome() {
        List<PortoView> all = List.of(
                new PortoView("BRSSZ", "Santos", "BR", "MARITIMO", "REFERENCIA"),
                new PortoView("BRITJ", "Itajaí", "BR", "MARITIMO", "REFERENCIA"),
                new PortoView("brssz", "Santos (empresa)", "BR", null, "EMPRESA"),
                new PortoView("CNSHA", "Xangai", "CN", "MARITIMO", "REFERENCIA"));

        assertThat(ReferenciaService.filtrar(all, "br", null)).extracting("codigo")
                .containsExactly("BRITJ", "BRSSZ");
        assertThat(ReferenciaService.filtrar(all, null, "itajai")).extracting("codigo")
                .containsExactly("BRITJ");
        assertThat(ReferenciaService.filtrar(all, null, "sha")).extracting("codigo")
                .containsExactly("CNSHA");
    }
}
