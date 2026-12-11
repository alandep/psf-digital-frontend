package com.eip.modules.superadmin.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.superadmin.domain.port.out.SaasLeadsPort.Lead;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SaasLeadsRegrasTest {

    private static final OffsetDateTime T = OffsetDateTime.parse("2026-11-01T10:00:00-03:00");

    private static Lead lead(String origem, String canal, String status, OffsetDateTime trial, OffsetDateTime cliente) {
        return new Lead(UUID.randomUUID(), "N", null, "n@x.com", null, null, canal, origem, null, null, status, null, null, null, trial,
                cliente, T, T);
    }

    @Test
    void statusPromovePelaAssinaturaENaoRebaixa() {
        assertThat(SaasLeadsService.statusDerivado("NEW", "TRIALING", T, null)).isEqualTo("TRIAL");
        assertThat(SaasLeadsService.statusDerivado("QUALIFIED", "ACTIVE", T, T)).isEqualTo("CUSTOMER");
        assertThat(SaasLeadsService.statusDerivado("CUSTOMER", "CANCELED", T, T)).isEqualTo("LOST");
        // Trial que nunca pagou nao vira Perdido automaticamente; status manual Perdido e preservado.
        assertThat(SaasLeadsService.statusDerivado("TRIAL", "CANCELED", T, null)).isEqualTo("TRIAL");
        assertThat(SaasLeadsService.statusDerivado("LOST", "TRIALING", T, null)).isEqualTo("LOST");
        assertThat(SaasLeadsService.statusDerivado("CONTACTED", null, null, null)).isEqualTo("CONTACTED");
    }

    @Test
    void origemENormalizadaERotulada() {
        assertThat(SaasLeadsService.origem(null)).isEqualTo("DIRECT");
        assertThat(SaasLeadsService.origem("Indicação")).isEqualTo("REFERRAL");
        assertThat(SaasLeadsService.origem("camaru 2026")).isEqualTo("CAMARU_2026");
        assertThat(SaasLeadsService.rotuloOrigem("LINKEDIN")).isEqualTo("LinkedIn");
        assertThat(SaasLeadsService.rotuloOrigem("CAMARU_2026")).isEqualTo("Camaru 2026");
    }

    @Test
    void conversaoPorOrigemUsaClientesSobreLeads() {
        var l = List.of(lead("GOOGLE", "HOME", "CUSTOMER", T, T), lead("GOOGLE", "HOME", "TRIAL", T, null),
                lead("GOOGLE", "DEMO", "NEW", null, null), lead("GOOGLE", "DEMO", "LOST", null, null),
                lead("REFERRAL", "REFERRAL", "CUSTOMER", T, T));
        var g = SaasLeadsService.agrupar(l, false);
        assertThat(g.get(0).chave()).isEqualTo("GOOGLE");
        assertThat(g.get(0).leads()).isEqualTo(4);
        assertThat(g.get(0).trials()).isEqualTo(2);
        assertThat(g.get(0).clientes()).isEqualTo(1);
        assertThat(g.get(0).conversaoPct()).isEqualTo(25.0);
        assertThat(g.get(1).rotulo()).isEqualTo("Indica\u00e7\u00e3o");
        assertThat(SaasLeadsService.agrupar(l, true).stream().map(c -> c.chave()).toList()).containsExactly("HOME", "DEMO", "REFERRAL");
        assertThat(SaasLeadsService.analiseLocal(g)).contains("Google");
    }
}
