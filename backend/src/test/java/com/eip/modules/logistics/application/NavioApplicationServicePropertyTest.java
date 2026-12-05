package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.api.MotorIndicadoresService.KpisNavios;
import com.eip.modules.logistics.application.NavioApplicationService.Filtro;
import com.eip.modules.logistics.application.NavioApplicationService.NavioAvaliado;
import com.eip.modules.logistics.domain.model.NavioStatus;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.NavioPort.NavioLinha;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Properties 2 e 16 (parte de Navios).
 * Instancias geradas por semente (valores simples e deterministicos por semente), sem banco.
 */
class NavioApplicationServicePropertyTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 1);
    private static final String[] PAISES = {"BR", "CN", "NL", "SG"};

    private final MotorIndicadoresService motor = new MotorIndicadoresService();
    private final IndicadoresListaEmbarquesService lista = new IndicadoresListaEmbarquesService(motor);
    private final NavioApplicationService service = new NavioApplicationService(null, null, motor);

    private static LocalDate data(Random r) {
        return r.nextInt(4) == 0 ? null : LocalDate.of(2025, 5, 1).plusDays(r.nextInt(60));
    }

    private static NavioLinha navio(Random r, int i) {
        NavioTipo tipo = NavioTipo.values()[r.nextInt(NavioTipo.values().length)];
        return new NavioLinha(UUID.nameUUIDFromBytes(("n" + i + r.nextLong()).getBytes()), "Navio " + i,
                String.format("%07d", i), PAISES[r.nextInt(PAISES.length)], null, null, tipo, BigDecimal.TEN,
                UnidadeCapacidade.TEU, null, null, null, null, null, null, null, null, null, null, 0L, null);
    }

    private static EmbarqueLinha embarque(Random r, UUID navioId, int i) {
        ShipmentStatus status = ShipmentStatus.values()[r.nextInt(ShipmentStatus.values().length)];
        return new EmbarqueLinha(UUID.nameUUIDFromBytes(("e" + i + r.nextLong()).getBytes()), "EMB-" + i, null, null,
                null, null, null, null, null, null, null, null, null, navioId, null, null, null, null, null, null,
                null, null, "Santos", null, "Roterdã", null, null, data(r), data(r), data(r), null, status, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, 0L);
    }

    private List<NavioAvaliado> cenario(long seed) {
        Random r = new Random(seed);
        List<NavioAvaliado> out = new ArrayList<>();
        int navios = r.nextInt(12);
        for (int i = 0; i < navios; i++) {
            NavioLinha n = navio(r, i);
            List<EmbarqueLinha> emb = new ArrayList<>();
            int qtd = r.nextInt(4);
            for (int j = 0; j < qtd; j++) {
                emb.add(embarque(r, n.id(), j));
            }
            out.add(service.avaliar(n, emb, Map.of(), HOJE));
        }
        return out;
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 2: Invariante de soma dos KPIs
    // de navios
    // **Validates: Requirements 1.8**
    @Property(tries = 200)
    void kpisSomamTotalParaQualquerFiltro(@ForAll long seed, @ForAll @IntRange(min = 0, max = 3) int tipo,
            @ForAll @IntRange(min = 0, max = 3) int status, @ForAll @IntRange(min = 0, max = 4) int bandeira) {
        List<NavioAvaliado> todos = cenario(seed);
        Filtro f = new Filtro(null,
                tipo == 0 ? null : NavioTipo.values()[tipo],
                status == 0 ? null : NavioStatus.values()[status - 1],
                bandeira == 0 ? null : PAISES[bandeira - 1]);
        List<NavioAvaliado> filtrados = NavioApplicationService.filtrarEOrdenar(todos, f);
        KpisNavios k = service.kpis(filtrados, HOJE);
        assertThat(k.emTransito() + k.noPorto() + k.semViagem()).isEqualTo(k.totalRastreados());
        assertThat(k.totalRastreados()).isEqualTo(filtrados.size());
        assertThat(k.comAlertaAtraso()).isEqualTo(filtrados.stream().filter(NavioAvaliado::atrasado).count());
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 16 (parte): consistencia de
    // valores entre Navios e Embarques
    // **Validates: Requirements 3.9, 27.2**
    @Property(tries = 200)
    void diasDeAtrasoDoNavioIgualAosDaListaDeEmbarques(@ForAll long seed) {
        Random r = new Random(seed);
        NavioLinha n = navio(r, 1);
        List<EmbarqueLinha> emb = new ArrayList<>();
        for (int j = 0; j < 1 + r.nextInt(4); j++) {
            emb.add(embarque(r, n.id(), j));
        }
        NavioAvaliado a = service.avaliar(n, emb, Map.of(), HOJE);
        assertThat(a.embarquesVinculados()).isEqualTo(emb.size());
        if (a.viagemAtual() == null) {
            assertThat(a.diasAtraso()).isZero();
            assertThat(a.atrasado()).isFalse();
            return;
        }
        EmbarqueLinha viagem = emb.stream().filter(e -> e.id().toString().equals(a.viagemAtual().id()))
                .findFirst().orElseThrow();
        Avaliado naLista = lista.avaliar(EmbarqueQueryService.entrada(viagem, Map.of(), Map.of()), HOJE);
        assertThat(a.diasAtraso()).isEqualTo(naLista.diasAtraso());
        assertThat(a.atrasado()).isEqualTo(naLista.diasAtraso() > 0);
        assertThat(a.viagemAtual().shipmentNumber()).isEqualTo(viagem.shipmentNumber());
        assertThat(a.eta()).isEqualTo(viagem.eta());
        assertThat(a.viagemAtual().status()).isEqualTo(viagem.status());
        assertThat(a.viagemAtual().ata()).isEqualTo(viagem.ata());
    }
}
