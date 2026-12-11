package com.eip.modules.esg;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.esg.domain.CalculoEsg;
import com.eip.modules.esg.domain.EsgPort.Operacao;

class CalculoEsgTest {

    @Test
    void pegadaUsaPackingListEFatorDoNcmEDistanciaDaRegiao() {
        Operacao o = new Operacao(UUID.randomUUID(), "EXP-1", "Cliente", "CN", "China", "Soja", "12019000", null, "MARITIMO",
                "Santos", "Xangai", new BigDecimal("1000000"), null, null, null, null, null, true, true, true, true, Instant.now());
        var p = CalculoEsg.pegada(o);
        assertThat(p.fonteMassa()).isEqualTo("PACKING_LIST");
        assertThat(p.producaoKg()).isEqualTo(900_000.0);
        // 1000 t x 20.000 km x 0,016
        assertThat(p.transporteKg()).isEqualTo(320_000.0);
        assertThat(p.fatorGenerico()).isFalse();
    }

    @Test
    void semMassaNaoInventaPegada() {
        Operacao o = new Operacao(UUID.randomUUID(), "EXP-2", null, "DE", "Alemanha", "X", null, null, null, null, null, null,
                null, new BigDecimal("10"), "CX", null, null, false, false, false, false, Instant.now());
        var p = CalculoEsg.pegada(o);
        assertThat(p.totalKg()).isNull();
        assertThat(p.fatorGenerico()).isTrue();
    }

    @Test
    void converteUnidadesDeMassa() {
        assertThat(CalculoEsg.kg(new BigDecimal("2"), "t")).isEqualTo(2000.0);
        assertThat(CalculoEsg.kg(new BigDecimal("10"), "SC")).isEqualTo(600.0);
        assertThat(CalculoEsg.kg(new BigDecimal("5"), "UN")).isNull();
    }

    @Test
    void scoreERating() {
        Operacao o = new Operacao(UUID.randomUUID(), "EXP-3", null, "US", "EUA", "Minerio", "26011100", null, "MARITIMO", null,
                null, new BigDecimal("1000"), null, null, null, null, null, true, true, true, true, Instant.now());
        var p = CalculoEsg.pegada(o);
        int s = CalculoEsg.score(4, 2, p);
        assertThat(s).isEqualTo(100);
        assertThat(CalculoEsg.rating(s)).isEqualTo("A");
        assertThat(CalculoEsg.rating(49)).isEqualTo("D");
        assertThat(CalculoEsg.rastreabilidade(2)).isEqualTo("PARCIAL");
        assertThat(CalculoEsg.regiao("SA")).isEqualTo("ORIENTE_MEDIO");
        assertThat(CalculoEsg.regiao("NG")).isEqualTo("AFRICA");
    }
}
