package com.eip.modules.lotes.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.eip.modules.lotes.application.RastreabilidadeService.Node;
import com.eip.modules.lotes.application.RastreabilidadeService.Quebra;

/** Regras deterministicas de lotes (status pelo estoque) e da rastreabilidade (score e quebras da cadeia). */
class RegrasLotesTest {

    private static final String[] TIPOS = {"SAFRA", "FAZENDA", "COLHEITA", "RECEBIMENTO", "ARMAZEM", "QUALIDADE", "CONTAINER", "PORTO",
            "NAVIO", "EXPORTACAO", "CLIENTE"};

    private static List<Node> cadeia(boolean... feitos) {
        List<Node> l = new ArrayList<>();
        OffsetDateTime d = OffsetDateTime.parse("2026-01-01T00:00:00-03:00");
        for (int i = 0; i < TIPOS.length; i++) {
            boolean f = i < feitos.length && feitos[i];
            l.add(new Node(TIPOS[i], TIPOS[i], TIPOS[i], null, f ? d.plusDays(i * 10L) : null, f ? "completed" : "pending"));
        }
        return l;
    }

    @Test
    void statusPorEstoque() {
        assertThat(LotesService.statusPorEstoque(new BigDecimal("100"), BigDecimal.ZERO, BigDecimal.ZERO)).isEqualTo("DISPONIVEL");
        assertThat(LotesService.statusPorEstoque(new BigDecimal("100"), new BigDecimal("100"), BigDecimal.ZERO)).isEqualTo("RESERVADO");
        assertThat(LotesService.statusPorEstoque(new BigDecimal("100"), BigDecimal.ZERO, new BigDecimal("100"))).isEqualTo("ESGOTADO");
        assertThat(LotesService.statusPorEstoque(new BigDecimal("100"), new BigDecimal("40"), new BigDecimal("60"))).isEqualTo("RESERVADO");
    }

    @Test
    void scoreProporcionalAsEtapasConcluidas() {
        assertThat(RastreabilidadeService.scoreRastreabilidade(cadeia())).isZero();
        assertThat(RastreabilidadeService.scoreRastreabilidade(cadeia(true, true, true, true, true, true, true, true, true, true, true)))
                .isEqualTo(100);
        assertThat(RastreabilidadeService.scoreRastreabilidade(cadeia(true, true, true, true, true))).isEqualTo(45);
    }

    @Test
    void quebraQuandoEtapaAnteriorFalta() {
        // SAFRA ok, FAZENDA ausente, COLHEITA ok, ARMAZEM ok (RECEBIMENTO ausente)
        List<Quebra> q = RastreabilidadeService.quebras(cadeia(true, false, true, false, true));
        assertThat(q).extracting(Quebra::toEvent).containsExactly("FAZENDA", "RECEBIMENTO");
        assertThat(RastreabilidadeService.quebras(cadeia(true, true, true))).isEmpty();
    }

    @Test
    void intervaloLongoEntreEtapas() {
        List<Node> l = cadeia(true, true);
        Node n = l.get(1);
        l.set(1, new Node(n.id(), n.type(), n.label(), null, l.get(0).date().plusDays(200), "completed"));
        assertThat(RastreabilidadeService.quebras(l)).singleElement().extracting(Quebra::severity).isEqualTo("LOW");
    }
}
