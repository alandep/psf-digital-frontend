package com.eip.modules.contratos.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

/** Transicoes de status de contrato e preenchimento de variaveis {{var}} do template. */
class RegrasContratosTest {

    @Test
    void transicoesPermitidas() {
        assertThat(ContratosService.transicaoValida("DRAFT", "ACTIVE")).isTrue();
        assertThat(ContratosService.transicaoValida("DRAFT", "CANCELLED")).isTrue();
        assertThat(ContratosService.transicaoValida("ACTIVE", "CLOSED")).isTrue();
        assertThat(ContratosService.transicaoValida("ACTIVE", "DRAFT")).isFalse();
        assertThat(ContratosService.transicaoValida("CLOSED", "ACTIVE")).isFalse();
        assertThat(ContratosService.transicaoValida("CANCELLED", "CANCELLED")).isTrue();
    }

    @Test
    void statusDaTelaParaBanco() {
        assertThat(ContratosService.statusDb("Active")).isEqualTo("ACTIVE");
        assertThat(ContratosService.statusDb("Draft")).isEqualTo("DRAFT");
    }

    @Test
    void preencheVariaveisEMarcaAusentes() {
        String t = ContratosService.preencherVariaveis("Contrato {{contract_number}} com {{importer_name}} via {{port_origin}}",
                Map.of("contract_number", "CT-2026-0001", "importer_name", "Shanghai Trading", "port_origin", ""));
        assertThat(t).isEqualTo("Contrato CT-2026-0001 com Shanghai Trading via [port_origin]");
        assertThat(ContratosService.preencherVariaveis(null, Map.of())).isNull();
        assertThat(ContratosService.preencherVariaveis("Valor $ {{total_value}}", Map.of("total_value", "1$0"))).isEqualTo("Valor $ 1$0");
    }
}
