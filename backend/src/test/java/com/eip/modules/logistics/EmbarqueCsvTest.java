package com.eip.modules.logistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.application.EmbarqueCsv;
import com.eip.modules.logistics.application.EmbarqueQueryService.ItemLista;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;

class EmbarqueCsvTest {

    @Test
    @DisplayName("CSV tem BOM, separador ;, numeros pt-BR e neutraliza formulas")
    void csv() {
        EmbarqueLinha l = new EmbarqueLinha(UUID.randomUUID(), "EMB-0001", null, null, "=SUM(A1)", null,
                "ACME; Inc", null, "Soja", new BigDecimal("1234.5"), "TON", null, "MARITIMO", null, "+Aurora", null,
                null, "-Maersk", null, null, null, null, "@Santos", null, "Rotterdam", null, null,
                LocalDate.of(2026, 2, 1), null, null, null, ShipmentStatus.EM_TRANSITO, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, 0L);
        Avaliado a = new Avaliado(null, 3, 40, TrackingStatus.RISK, 5);
        ContainerLinha c = new ContainerLinha(UUID.randomUUID(), l.id(), "CSQU3054383", null, null, null, null, null,
                null);
        String csv = new String(EmbarqueCsv.render(List.of(new ItemLista(l, a, List.of(c)))), StandardCharsets.UTF_8);

        assertTrue(csv.startsWith("\uFEFFNúmero;Status;Tracking;"));
        String[] lines = csv.split("\r\n");
        assertEquals(2, lines.length);
        assertTrue(lines[1].startsWith("EMB-0001;EM_TRANSITO;Risk;'=SUM(A1);\"ACME; Inc\";Soja;1.234,500;TON;"));
        assertTrue(lines[1].contains(";'+Aurora;'-Maersk;'@Santos;Rotterdam;01/02/2026;"));
        assertTrue(lines[1].endsWith(";3;40;CSQU3054383"));
    }

    @Test
    @DisplayName("text neutraliza = + - @ e aplica aspas")
    void text() {
        assertEquals("'=1", EmbarqueCsv.text("=1"));
        assertEquals("'+1", EmbarqueCsv.text("+1"));
        assertEquals("'-1", EmbarqueCsv.text("-1"));
        assertEquals("'@x", EmbarqueCsv.text("@x"));
        assertEquals("\"a\"\"b\"", EmbarqueCsv.text("a\"b"));
        assertEquals("", EmbarqueCsv.text(null));
    }
}
