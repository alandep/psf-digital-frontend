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

import com.eip.modules.customs.application.PackCsv;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.model.PackStatus;

class PackCsvTest {

    @Test
    @DisplayName("CSV tem BOM, separador ; e numeros pt-BR")
    void bomSeparatorAndNumbers() {
        PackingList p = list("PL-2026-0001", "ACME; Inc");
        String csv = new String(PackCsv.render(List.of(p)), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFFNúmero;Status;"));
        String[] lines = csv.split("\r\n");
        assertEquals(2, lines.length);
        assertTrue(lines[1].startsWith("PL-2026-0001;Rascunho;"));
        assertTrue(lines[1].contains("\"ACME; Inc\""));
        assertTrue(lines[1].contains("1.234,500"));
        assertTrue(lines[1].contains(";01/02/2026"));
    }

    @Test
    @DisplayName("campos iniciados por = + - @ sao neutralizados")
    void escapesFormulas() {
        assertEquals("'=1+1", PackCsv.text("=1+1"));
        assertEquals("'+55", PackCsv.text("+55"));
        assertEquals("'-1", PackCsv.text("-1"));
        assertEquals("'@cmd", PackCsv.text("@cmd"));
        assertEquals("normal", PackCsv.text("normal"));
        assertEquals("", PackCsv.text(null));
        assertEquals("\"a\"\"b\"", PackCsv.text("a\"b"));
    }

    private static PackingList list(String number, String buyer) {
        return new PackingList(UUID.randomUUID(), UUID.randomUUID(), number, PackStatus.RASCUNHO, null, null, "Exp",
                "123", null, buyer, "US", "BRSSZ", "USNYC", null, null, LocalDate.of(2026, 2, 1), null, 10,
                new BigDecimal("1234.5"), new BigDecimal("1000"), BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, 50, null, null, null, null, 0);
    }
}
