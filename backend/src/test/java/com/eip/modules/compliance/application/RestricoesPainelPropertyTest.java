package com.eip.modules.compliance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort.Restricao;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 20: invariante de soma por status
 * efetivo e Dado_Real nunca inventado (parte do painel de restricoes: vigencia e ordenacao).
 *
 * <p>**Validates: Requirements 9.2, 9.3**
 */
class RestricoesPainelPropertyTest {

    private static final LocalDate BASE = LocalDate.of(2025, 1, 1);
    private static final List<String> SEVERIDADES = List.of("BAIXA", "MEDIA", "ALTA", "CRITICA");

    @Provide
    Arbitrary<Restricao> restricao() {
        Arbitrary<LocalDate> inicio = Arbitraries.integers().between(0, 200).map(BASE::plusDays);
        Arbitrary<Integer> duracao = Arbitraries.integers().between(-1, 120);
        return Combinators.combine(inicio, duracao, Arbitraries.of(SEVERIDADES)).as((i, d, s) -> new Restricao(
                UUID.randomUUID(), "US", "Estados Unidos", null, null, "EMBARGO", s, "d", i,
                d < 0 ? null : i.plusDays(d), "EIP", null, 0));
    }

    @Provide
    Arbitrary<LocalDate> hoje() {
        return Arbitraries.integers().between(0, 320).map(BASE::plusDays);
    }

    @Property(tries = 200)
    void painelContemExatamenteAsVigentesEmOrdem(@ForAll("lista") List<Restricao> todas,
            @ForAll("hoje") LocalDate hoje) {
        List<Restricao> painel = RestricoesPainel.vigentes(todas, hoje);
        long esperadas = todas.stream()
                .filter(r -> !r.inicio().isAfter(hoje) && (r.fim() == null || !hoje.isAfter(r.fim()))).count();
        assertThat(painel).hasSize((int) esperadas);
        assertThat(painel).allMatch(r -> RestricoesPainel.vigente(r, hoje));
        for (int i = 1; i < painel.size(); i++) {
            Restricao a = painel.get(i - 1);
            Restricao b = painel.get(i);
            int pa = RestricoesPainel.pesoSeveridade(a.severidade());
            int pb = RestricoesPainel.pesoSeveridade(b.severidade());
            assertThat(pa).isGreaterThanOrEqualTo(pb);
            if (pa == pb) {
                assertThat(a.inicio()).isAfterOrEqualTo(b.inicio());
            }
        }
    }

    @Property(tries = 100)
    void limitesDaVigenciaSaoIncluidos(@ForAll("restricao") Restricao r) {
        assertThat(RestricoesPainel.vigente(r, r.inicio())).isTrue();
        assertThat(RestricoesPainel.vigente(r, r.inicio().minusDays(1))).isFalse();
        if (r.fim() != null) {
            assertThat(RestricoesPainel.vigente(r, r.fim())).isTrue();
            assertThat(RestricoesPainel.vigente(r, r.fim().plusDays(1))).isFalse();
        }
    }

    @Provide
    Arbitrary<List<Restricao>> lista() {
        return restricao().list().ofMaxSize(30);
    }
}
