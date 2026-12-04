package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.application.EmbarqueApplicationService.Comando;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;

class EmbarqueDatasTrackingTest {

    private static final LocalDate ETD = LocalDate.of(2025, 3, 10);

    private static List<FieldIssue> validar(LocalDate etd, LocalDate eta, LocalDate ata, String url) {
        Comando c = new Comando(null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, etd, eta, ata, url, null, null, null, null, null, null);
        List<FieldIssue> erros = new ArrayList<>();
        new EmbarqueApplicationService(null, null, null, null).validarDatasETracking(c, erros);
        return erros;
    }

    private static List<String> campos(List<FieldIssue> erros) {
        return erros.stream().map(FieldIssue::field).toList();
    }

    @Test
    void etaAnteriorAoEtdGeraErroNoCampoEta() {
        assertThat(campos(validar(ETD, ETD.minusDays(1), null, null))).containsExactly("eta");
    }

    @Test
    void ataAnteriorAoEtdGeraErroNoCampoAta() {
        assertThat(campos(validar(ETD, null, ETD.minusDays(1), null))).containsExactly("ata");
    }

    @Test
    void datasIguaisOuPosterioresEAusentesSaoValidas() {
        assertThat(validar(ETD, ETD, ETD, null)).isEmpty();
        assertThat(validar(ETD, ETD.plusDays(20), ETD.plusDays(22), null)).isEmpty();
        assertThat(validar(null, ETD, ETD, null)).isEmpty();
        assertThat(validar(ETD, null, null, "  ")).isEmpty();
    }

    @Test
    void trackingUrlExigeHttpsValida() {
        assertThat(validar(null, null, null, "https://track.example.com/abc?x=1")).isEmpty();
        for (String ruim : List.of("http://track.example.com", "ftp://track.example.com", "track.example.com",
                "https://", "https://exemplo com/x", "not a url")) {
            assertThat(campos(validar(null, null, null, ruim))).as(ruim).containsExactly("trackingUrl");
        }
    }
}
