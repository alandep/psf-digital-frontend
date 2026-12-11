package com.eip.modules.bi.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.bi.domain.port.out.RelatoriosOperacionaisPort.Embarque;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RelatorioLogisticoRegrasTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 30);

    private static Embarque emb(LocalDate etd, LocalDate eta, LocalDate etaOriginal, LocalDate ata, String status) {
        return new Embarque(UUID.randomUUID(), "EMB-1", "MSC X", "Santos", "Rotterdam", "NL", 2, etd, eta, etaOriginal, ata, status,
                "MSC", new BigDecimal("1000"), "USD");
    }

    @Test
    void pontualQuandoAtaAteEtaOriginal() {
        var i = RelatorioLogisticoService.item(emb(LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 25), LocalDate.of(2025, 5, 22),
                LocalDate.of(2025, 5, 22), "ENTREGUE"), HOJE);
        assertThat(i.transitDias()).isEqualTo(21);
        assertThat(i.pontual()).isTrue();
        assertThat(i.atrasoDias()).isNull();
        assertThat(i.atrasado()).isFalse();
    }

    @Test
    void atrasoMedidoContraEtaOriginal() {
        var i = RelatorioLogisticoService.item(emb(LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 28), LocalDate.of(2025, 5, 20),
                LocalDate.of(2025, 5, 27), "ENTREGUE"), HOJE);
        assertThat(i.pontual()).isFalse();
        assertThat(i.atrasoDias()).isEqualTo(7);
        assertThat(i.atrasado()).isTrue();
    }

    @Test
    void emTransitoUsaHojeEMarcaAtrasadoQuandoPrevisaoVenceu() {
        var i = RelatorioLogisticoService.item(emb(LocalDate.of(2025, 6, 1), LocalDate.of(2025, 6, 25), null, null, "EM_TRANSITO"),
                HOJE);
        assertThat(i.transitDias()).isEqualTo(29);
        assertThat(i.pontual()).isNull();
        assertThat(i.atrasado()).isTrue();
    }

    @Test
    void planejadoNaoContaComoAtrasado() {
        var i = RelatorioLogisticoService.item(emb(null, LocalDate.of(2025, 6, 1), null, null, "PLANEJADO"), HOJE);
        assertThat(i.transitDias()).isNull();
        assertThat(i.atrasado()).isFalse();
    }
}
