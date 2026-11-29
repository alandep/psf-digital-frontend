package com.eip.modules.integration.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.PtaxBoletim;
import com.eip.modules.integration.domain.model.PtaxMoeda;
import com.eip.modules.integration.domain.port.out.BacenPort;

class PtaxServiceTest {

    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");
    // Terca-feira 24/11/2026, meio-dia em Sao Paulo.
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-24T15:00:00Z"), SP);

    private static PtaxBoletim b(String dateTime, String tipo, String compra, String venda) {
        return new PtaxBoletim(LocalDateTime.parse(dateTime), tipo, new BigDecimal(compra), new BigDecimal(venda),
                new BigDecimal("1.00000"), new BigDecimal("1.00000"));
    }

    private static final class Stub implements BacenPort {
        final List<PtaxBoletim> data = new ArrayList<>();
        final AtomicInteger calls = new AtomicInteger();
        LocalDate lastFrom;
        LocalDate lastTo;

        @Override
        public List<PtaxMoeda> moedas() {
            calls.incrementAndGet();
            return List.of(new PtaxMoeda("USD", "Dólar", "A"));
        }

        @Override
        public List<PtaxBoletim> boletins(String moeda, LocalDate inicio, LocalDate fim) {
            calls.incrementAndGet();
            lastFrom = inicio;
            lastTo = fim;
            return data.stream().filter(x -> !x.dataHoraCotacao().toLocalDate().isBefore(inicio)
                    && !x.dataHoraCotacao().toLocalDate().isAfter(fim)).toList();
        }
    }

    @Test
    void fallsBackToLastPublishedDayAndReportsBothDates() {
        Stub stub = new Stub();
        // 24/11 (hoje) sem publicacao; ultima publicada foi 20/11 (sexta).
        stub.data.add(b("2026-11-20T10:05:00", "Abertura", "5.10000", "5.10500"));
        stub.data.add(b("2026-11-20T13:05:00", "Fechamento PTAX", "5.20000", "5.20800"));
        PtaxService s = new PtaxService(stub, CLOCK);

        var c = s.cotacao("usd", LocalDate.parse("2026-11-24"));

        assertThat(c.moeda()).isEqualTo("USD");
        assertThat(c.dataSolicitada()).isEqualTo(LocalDate.parse("2026-11-24"));
        assertThat(c.dataCotacao()).isEqualTo(LocalDate.parse("2026-11-20"));
        assertThat(c.cotacaoCompra()).isEqualByComparingTo("5.20000");
        assertThat(c.cotacaoVenda()).isEqualByComparingTo("5.20800");
        assertThat(c.tipoBoletim()).isEqualTo("Fechamento PTAX");
        assertThat(c.boletins()).hasSize(2);
        assertThat(stub.lastFrom).isEqualTo(LocalDate.parse("2026-11-17")); // 7 dias de recuo
    }

    @Test
    void returnsRequestedDayWhenPublished() {
        Stub stub = new Stub();
        stub.data.add(b("2026-11-23T13:05:00", "Fechamento PTAX", "5.00000", "5.00500"));
        stub.data.add(b("2026-11-24T10:05:00", "Abertura", "5.30000", "5.30500"));
        var c = new PtaxService(stub, CLOCK).cotacao("USD", null);
        assertThat(c.dataSolicitada()).isEqualTo(LocalDate.parse("2026-11-24"));
        assertThat(c.dataCotacao()).isEqualTo(LocalDate.parse("2026-11-24"));
        assertThat(c.cotacaoCompra()).isEqualByComparingTo("5.30000");
    }

    @Test
    void neverInventsAValueWhenNothingWasPublishedInTheLookbackWindow() {
        Stub stub = new Stub();
        stub.data.add(b("2026-11-10T13:05:00", "Fechamento PTAX", "5.00000", "5.00500")); // fora dos 7 dias
        assertThatThrownBy(() -> new PtaxService(stub, CLOCK).cotacao("USD", LocalDate.parse("2026-11-24")))
                .isInstanceOf(IntegrationException.class)
                .satisfies(e -> {
                    assertThat(((IntegrationException) e).code()).isEqualTo("PTAX_NOT_AVAILABLE");
                    assertThat(((IntegrationException) e).httpStatus()).isEqualTo(404);
                });
    }

    @Test
    void validatesCurrencyAndFutureDate() {
        PtaxService s = new PtaxService(new Stub(), CLOCK);
        assertThatThrownBy(() -> s.cotacao("US'D", null)).isInstanceOf(IntegrationException.class);
        assertThatThrownBy(() -> s.cotacao("USD", LocalDate.parse("2026-11-25")))
                .isInstanceOf(IntegrationException.class);
    }

    @Test
    void historyIsLimitedTo31DaysAndReturnsOneItemPerPublishedDay() {
        Stub stub = new Stub();
        stub.data.add(b("2026-11-18T10:05:00", "Abertura", "5.00000", "5.00100"));
        stub.data.add(b("2026-11-18T13:05:00", "Fechamento PTAX", "5.01000", "5.01100"));
        stub.data.add(b("2026-11-19T13:05:00", "Fechamento PTAX", "5.02000", "5.02100"));
        PtaxService s = new PtaxService(stub, CLOCK);

        var list = s.historico("USD", LocalDate.parse("2026-11-18"), LocalDate.parse("2026-11-24"));
        assertThat(list).hasSize(2);
        assertThat(list.get(0).dataCotacao()).isEqualTo(LocalDate.parse("2026-11-18"));
        assertThat(list.get(0).cotacaoCompra()).isEqualByComparingTo("5.01000");

        // 31 dias inclusive: ok. 32: rejeitado.
        assertThat(s.historico("USD", LocalDate.parse("2026-10-24"), LocalDate.parse("2026-11-23"))).hasSize(2);
        assertThatThrownBy(() -> s.historico("USD", LocalDate.parse("2026-10-23"), LocalDate.parse("2026-11-23")))
                .isInstanceOf(IntegrationException.class).hasMessageContaining("31");
        assertThatThrownBy(() -> s.historico("USD", LocalDate.parse("2026-11-20"), LocalDate.parse("2026-11-19")))
                .isInstanceOf(IntegrationException.class);
    }

    @Test
    void cachesWithinTtl() {
        Stub stub = new Stub();
        stub.data.add(b("2026-11-24T13:05:00", "Fechamento PTAX", "5.0", "5.1"));
        PtaxService s = new PtaxService(stub, CLOCK);
        s.cotacao("USD", null);
        s.cotacao("USD", null);
        s.moedas();
        s.moedas();
        assertThat(stub.calls.get()).isEqualTo(2);
    }

    @Test
    void ignoresBulletinsWithMissingValues() {
        Stub stub = new Stub();
        stub.data.add(new PtaxBoletim(LocalDateTime.parse("2026-11-24T10:00:00"), "Abertura", null, null, null, null));
        assertThatThrownBy(() -> new PtaxService(stub, CLOCK).cotacao("USD", null))
                .isInstanceOf(IntegrationException.class);
    }
}