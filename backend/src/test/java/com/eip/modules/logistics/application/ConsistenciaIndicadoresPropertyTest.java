package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Entrada;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.PortoApplicationService.PortoAvaliado;
import com.eip.modules.logistics.application.TransportadoraApplicationService.TransportadoraAvaliada;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarquePortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.EntregaLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.TransportadoraLinha;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/**
 * Consistencia entre as telas: a contagem de embarques ativos por porto (KPIs de Portos) e o total
 * de entregas por transportadora (Transportadoras) coincidem com o resumo da lista de embarques
 * calculado pelo Motor_Indicadores (IndicadoresListaEmbarquesService).
 */
class ConsistenciaIndicadoresPropertyTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 1);
    private final MotorIndicadoresService motor = new MotorIndicadoresService();
    private final IndicadoresListaEmbarquesService lista = new IndicadoresListaEmbarquesService(motor);

    private static ShipmentStatus status(Random r) {
        ShipmentStatus[] v = ShipmentStatus.values();
        return v[r.nextInt(v.length)];
    }

    private static LocalDate data(Random r) {
        return r.nextInt(4) == 0 ? null : LocalDate.of(2025, 5, 1).plusDays(r.nextInt(40));
    }

    private static Entrada entrada(UUID id, ShipmentStatus s, LocalDate eta, LocalDate ata) {
        return new Entrada(id, id.toString(), s, eta, ata, null, null, 0, null, null, null);
    }

    private static UUID pick(Random r, List<UUID> ids) {
        int i = r.nextInt(ids.size() + 1);
        return i == ids.size() ? null : ids.get(i);
    }

    /**
     * Feature: logistica-embarques-portos-transportadoras-producao, Property 12
     * <p>Validates: Requirements 7.12 (consistencia entre telas)
     */
    @Property(tries = 200)
    void embarquesAtivosPorPortoIguaisAoResumoDaLista(@ForAll long seed) {
        Random r = new Random(seed);
        List<UUID> portoIds = new ArrayList<>();
        List<PortoLinha> portos = new ArrayList<>();
        int nPortos = 1 + r.nextInt(4);
        for (int i = 0; i < nPortos; i++) {
            UUID id = new UUID(0, i + 1);
            portoIds.add(id);
            portos.add(new PortoLinha(id, "ref" + i, "Porto " + i, "BR" + i, "BR", null, null, null,
                    "MARITIMO", null, null, "OPERACIONAL", null, null, null, null, null, 1 + r.nextInt(20),
                    0, 0, null));
        }
        List<EmbarquePortoLinha> embarques = new ArrayList<>();
        int nEmb = r.nextInt(31);
        for (int i = 0; i < nEmb; i++) {
            embarques.add(new EmbarquePortoLinha(new UUID(1, i), pick(r, portoIds), pick(r, portoIds),
                    pick(r, portoIds), status(r), data(r), data(r)));
        }

        List<PortoAvaliado> avaliados = PortoApplicationService.avaliar(portos, embarques, motor, HOJE);

        for (PortoAvaliado a : avaliados) {
            UUID p = a.linha().id();
            long kpiAtivos = PortoApplicationService.kpis(List.of(a), motor).embarquesAtivos();
            List<Avaliado> filtrados = embarques.stream()
                    .filter(e -> p.equals(e.portoOrigemId()) || p.equals(e.portoDestinoId())
                            || p.equals(e.transshipmentPortId()))
                    .map(e -> lista.avaliar(entrada(e.id(), e.status(), e.eta(), e.ata()), HOJE))
                    .toList();
            assertThat(kpiAtivos).isEqualTo(lista.resumir(filtrados).embarquesAtivos());
            assertThat(a.embarquesAtivos()).hasSize((int) kpiAtivos);
        }
    }

    /**
     * Feature: logistica-embarques-portos-transportadoras-producao, Property 12
     * <p>Validates: Requirements 7.12 (consistencia entre telas)
     */
    @Property(tries = 200)
    void totalEntregasPorTransportadoraIgualAEmbarquesEntregues(@ForAll long seed) {
        Random r = new Random(seed);
        List<UUID> tIds = new ArrayList<>();
        List<TransportadoraLinha> transportadoras = new ArrayList<>();
        int nT = 1 + r.nextInt(4);
        for (int i = 0; i < nT; i++) {
            UUID id = new UUID(2, i + 1);
            tIds.add(id);
            transportadoras.add(new TransportadoraLinha(id, "Transp " + i, null, null, "RODOVIARIO", "BR",
                    "SP", null, "ATIVA"));
        }
        record Emb(UUID id, UUID transportadoraId, ShipmentStatus status, LocalDate eta, LocalDate ata) {
        }
        List<Emb> universo = new ArrayList<>();
        int nEmb = r.nextInt(41);
        for (int i = 0; i < nEmb; i++) {
            universo.add(new Emb(new UUID(3, i), pick(r, tIds), status(r), data(r), data(r)));
        }
        // o adaptador de persistencia devolve somente os embarques ENTREGUE de cada transportadora
        List<EntregaLinha> entregas = universo.stream()
                .filter(e -> e.status() == ShipmentStatus.ENTREGUE && e.transportadoraId() != null)
                .map(e -> new EntregaLinha(e.id(), e.transportadoraId(), e.eta(), e.ata(),
                        BigDecimal.TEN, "MT", BigDecimal.valueOf(100), "BRL"))
                .toList();

        List<TransportadoraAvaliada> avaliadas =
                TransportadoraApplicationService.avaliar(transportadoras, entregas, motor);

        for (TransportadoraAvaliada a : avaliadas) {
            UUID t = a.linha().id();
            List<Avaliado> doTransportador = universo.stream()
                    .filter(e -> t.equals(e.transportadoraId()))
                    .map(e -> lista.avaliar(entrada(e.id(), e.status(), e.eta(), e.ata()), HOJE))
                    .toList();
            int entregues = lista.resumir(doTransportador).porStatusEmbarque()
                    .get(ShipmentStatus.ENTREGUE.name());
            assertThat(a.totalEntregas()).isEqualTo(entregues);
        }
    }
}
