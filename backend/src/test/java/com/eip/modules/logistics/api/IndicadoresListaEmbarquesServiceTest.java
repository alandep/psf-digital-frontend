package com.eip.modules.logistics.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Alerta;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Entrada;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Resumo;
import com.eip.modules.logistics.domain.model.ShipmentStatus;

class IndicadoresListaEmbarquesServiceTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 10);
    private final IndicadoresListaEmbarquesService service =
            new IndicadoresListaEmbarquesService(new MotorIndicadoresService());

    private static Entrada entrada(ShipmentStatus status, LocalDate eta, LocalDate ata, int docs,
            LocalDate cert, String unit, String qty) {
        return new Entrada(UUID.randomUUID(), "EMB-1", status, eta, ata,
                qty == null ? null : new BigDecimal(qty), unit, docs, cert, null, null);
    }

    @Test
    void resumoFechaNoTotalESomaPorUnidade() {
        List<Avaliado> itens = List.of(
                service.avaliar(entrada(ShipmentStatus.EM_TRANSITO, HOJE.minusDays(3), null, 5, null, "MT", "10"), HOJE),
                service.avaliar(entrada(ShipmentStatus.ENTREGUE, HOJE.minusDays(9), HOJE.minusDays(9), 5, null, "MT", "5.5"), HOJE),
                service.avaliar(entrada(ShipmentStatus.CANCELADO, HOJE.plusDays(30), null, 5, null, "KG", "2"), HOJE));
        Resumo r = service.resumir(itens);
        assertThat(r.total()).isEqualTo(3);
        assertThat(r.porStatusEmbarque().values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(3);
        assertThat(r.porStatusTracking().values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(3);
        assertThat(r.porStatusTracking().get("Delayed")).isEqualTo(1);
        assertThat(r.embarquesAtivos()).isEqualTo(1);
        assertThat(r.somaQuantidadePorUnidade().get("MT")).isEqualByComparingTo("15.5");
        assertThat(r.somaQuantidadePorUnidade().get("KG")).isEqualByComparingTo("2");
    }

    @Test
    void alertasCobremEtaAtrasoDocumentosECertificado() {
        List<Avaliado> itens = List.of(
                service.avaliar(entrada(ShipmentStatus.EM_TRANSITO, HOJE.minusDays(2), null, 3,
                        HOJE.minusDays(1), "MT", "1"), HOJE));
        List<String> tipos = service.gerarAlertas(itens, HOJE).stream().map(Alerta::tipo).toList();
        assertThat(tipos).containsExactlyInAnyOrder(
                IndicadoresListaEmbarquesService.ALERTA_ETA_VENCIDA,
                IndicadoresListaEmbarquesService.ALERTA_ATRASO,
                IndicadoresListaEmbarquesService.ALERTA_DOCUMENTOS_PENDENTES,
                IndicadoresListaEmbarquesService.ALERTA_CERTIFICADO_VENCIDO);
    }

    @Test
    void embarqueEntregueOuSemPendenciaNaoGeraAlerta() {
        List<Avaliado> itens = List.of(
                service.avaliar(entrada(ShipmentStatus.ENTREGUE, HOJE.minusDays(5), HOJE.minusDays(1), 0, null, "MT", "1"), HOJE),
                service.avaliar(entrada(ShipmentStatus.PLANEJADO, HOJE.plusDays(20), null, 5, HOJE, "MT", "1"), HOJE));
        assertThat(service.gerarAlertas(itens, HOJE)).isEmpty();
    }
}
