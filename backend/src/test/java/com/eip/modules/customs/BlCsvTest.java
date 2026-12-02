package com.eip.modules.customs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.application.BlCsv;
import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlStatus;
import com.eip.modules.customs.domain.model.BlType;

class BlCsvTest {

    @Test
    @DisplayName("CSV tem BOM, separador ;, numeros pt-BR e neutraliza formulas")
    void csv() {
        BillOfLading b = new BillOfLading(UUID.randomUUID(), UUID.randomUUID(), "BL-2026-00001", BlType.OBL,
                BlStatus.ISSUED, "=SUM(A1)", null, "ACME; Inc", null, null, null, "Aurora", "1", null, "Santos",
                "NYC", null, List.of("CSQU3054383"), "Soja", new BigDecimal("1234.5"), BigDecimal.TEN, "PREPAID",
                LocalDate.of(2026, 2, 1), null, null, null, null, null, null, null, null, null, 80, null, null, null,
                null, 0);
        String csv = new String(BlCsv.render(List.of(b)), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFFNúmero;Tipo;Status;"));
        String[] lines = csv.split("\r\n");
        assertEquals(2, lines.length);
        assertTrue(lines[1].startsWith("BL-2026-00001;Original Bill of Lading;Emitido;'=SUM(A1);\"ACME; Inc\";"));
        assertTrue(lines[1].contains("1.234,500"));
        assertTrue(lines[1].contains(";01/02/2026;"));
    }
}
