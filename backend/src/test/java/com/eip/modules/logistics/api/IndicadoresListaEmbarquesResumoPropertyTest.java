package com.eip.modules.logistics.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Entrada;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Resumo;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Feature: logistica-embarques-portos-transportadoras-producao, Property 2. */
class IndicadoresListaEmbarquesResumoPropertyTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 10);
    private final IndicadoresListaEmbarquesService service =
            new IndicadoresListaEmbarquesService(new MotorIndicadoresService());

    /**
     * Feature: logistica-embarques-portos-transportadoras-producao, Property 2: Invariante de soma
     * do resumo de embarques. O filtro e modelado como um subconjunto do conjunto de embarques.
     *
     * <p><b>Validates: Requirements 3.5, 3.6</b>
     */
    @Property(tries = 200)
    void somasPorStatusFechamNoTotal(
            @ForAll("embarques") List<Entrada> todos, @ForAll("mascara") List<Boolean> mascara) {
        List<Avaliado> filtrados = new java.util.ArrayList<>();
        for (int i = 0; i < todos.size(); i++) {
            if (mascara.get(i % mascara.size())) {
                filtrados.add(service.avaliar(todos.get(i), HOJE));
            }
        }
        Resumo r = service.resumir(filtrados);

        assertThat(r.total()).isEqualTo(filtrados.size());
        assertThat(r.porStatusEmbarque().values().stream().mapToInt(Integer::intValue).sum())
                .isEqualTo(r.total());
        assertThat(r.porStatusTracking().values().stream().mapToInt(Integer::intValue).sum())
                .isEqualTo(r.total());
        int finalizados = r.porStatusEmbarque().get(ShipmentStatus.ENTREGUE.name())
                + r.porStatusEmbarque().get(ShipmentStatus.CANCELADO.name());
        assertThat(r.embarquesAtivos()).isEqualTo(r.total() - finalizados);
    }

    @Provide
    Arbitrary<List<Boolean>> mascara() {
        return Arbitraries.of(true, false).list().ofMinSize(1).ofMaxSize(30);
    }

    @Provide
    Arbitrary<List<Entrada>> embarques() {
        return entrada().list().ofMaxSize(30);
    }

    private Arbitrary<Entrada> entrada() {
        Arbitrary<ShipmentStatus> status = Arbitraries.of(ShipmentStatus.class);
        Arbitrary<LocalDate> eta = Arbitraries.integers().between(-60, 60)
                .map(d -> HOJE.plusDays(d)).injectNull(0.1);
        Arbitrary<LocalDate> ata = Arbitraries.integers().between(-60, 60)
                .map(d -> HOJE.plusDays(d)).injectNull(0.5);
        Arbitrary<BigDecimal> qtd = Arbitraries.bigDecimals().between(BigDecimal.ZERO, new BigDecimal("1000"))
                .ofScale(2).injectNull(0.1);
        Arbitrary<String> unidade = Arbitraries.of("MT", "KG", "", " ").injectNull(0.1);
        Arbitrary<Integer> docs = Arbitraries.integers().between(0, 8);
        Arbitrary<Double> taxa = Arbitraries.doubles().between(0.0, 1.0).injectNull(0.3);
        return status.flatMap(s ->
                eta.flatMap(e -> ata.flatMap(a -> qtd.flatMap(q -> unidade.flatMap(u ->
                docs.flatMap(d -> taxa.flatMap(t1 -> taxa.map(t2 ->
                        new Entrada(UUID.randomUUID(), "EMB", s, e, a, q, u, d, null, t1, t2)))))))));
    }
}
