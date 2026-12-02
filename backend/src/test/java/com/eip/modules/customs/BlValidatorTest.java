package com.eip.modules.customs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Check;
import com.eip.modules.customs.domain.model.BlModel.Evaluation;
import com.eip.modules.customs.domain.model.BlModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.BlStatus;
import com.eip.modules.customs.domain.model.BlType;
import com.eip.modules.customs.domain.model.BlValidator;

class BlValidatorTest {

    private static final String VALID = "CSQU3054383";

    private static BillOfLading bl(BlType type, BlStatus status, List<String> containers, String gross) {
        return new BillOfLading(UUID.randomUUID(), UUID.randomUUID(), "BL-1", type, status, "Shipper SA",
                null, "ACME Inc", null, null, null, "MSC Aurora", "123E", null, "Santos", "New York", null,
                containers, "Soybeans", new BigDecimal(gross), new BigDecimal("10"), "PREPAID",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 2, 28), UUID.randomUUID(), null, UUID.randomUUID(),
                "INV-1", UUID.randomUUID(), null, null, null, 0, null, null, null, null, 0);
    }

    private static InvoiceFacts invoice(String packing) {
        return new InvoiceFacts(UUID.randomUUID(), "INV-1", null, "ACME Inc", "Santos", "New York", null, null,
                packing == null ? null : new BigDecimal(packing));
    }

    private static Check check(Evaluation ev, String name) {
        return ev.checks().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("ISO 6346: digito verificador valido e invalido")
    void iso6346() {
        assertTrue(BlValidator.isValidContainer(VALID));
        assertTrue(BlValidator.isValidContainer("csqu 305438-3"));
        assertFalse(BlValidator.isValidContainer("CSQU3054384"));
        assertFalse(BlValidator.isValidContainer("CSQU305438"));
        assertFalse(BlValidator.isValidContainer("1234ABC5678"));
        assertFalse(BlValidator.isValidContainer(null));
    }

    @Test
    @DisplayName("containers duplicados falham")
    void duplicates() {
        Evaluation ev = BlValidator.evaluate(bl(BlType.OBL, BlStatus.DRAFT, List.of(VALID, "csqu3054383"), "100"),
                null, p -> true);
        assertEquals("fail", check(ev, "Containers").status());
        Evaluation ok = BlValidator.evaluate(bl(BlType.OBL, BlStatus.DRAFT, List.of(VALID), "100"), null, p -> true);
        assertEquals("pass", check(ok, "Containers").status());
    }

    @Test
    @DisplayName("SWB surrendered e incoerente")
    void swbSurrendered() {
        Evaluation ev = BlValidator.evaluate(bl(BlType.SWB, BlStatus.SURRENDERED, List.of(VALID), "100"), null,
                p -> true);
        assertEquals("fail", check(ev, "Tipo × status").status());
        assertEquals("pass", check(BlValidator.evaluate(bl(BlType.OBL, BlStatus.SURRENDERED, List.of(VALID), "100"),
                null, p -> true), "Tipo × status").status());
    }

    @Test
    @DisplayName("conferencia de peso: <=1% pass, <=3% warning, >3% fail")
    void weightCrossCheck() {
        String name = "Peso × packing list";
        assertEquals("pass", status("1009", "1000", name));
        assertEquals("warning", status("1025", "1000", name));
        assertEquals("fail", status("1100", "1000", name));
        assertEquals("warning", status("1000", null, name));
        assertEquals(new BigDecimal("2.50"), BlValidator.discrepancy(new BigDecimal("1025"), new BigDecimal("1000")));
    }

    private static String status(String blWeight, String packing, String name) {
        return check(BlValidator.evaluate(bl(BlType.OBL, BlStatus.DRAFT, List.of(VALID), blWeight), invoice(packing),
                p -> true), name).status();
    }

    @Test
    @DisplayName("porto inexistente reprova e score 100 quando tudo aprovado")
    void portsAndScore() {
        BillOfLading full = bl(BlType.OBL, BlStatus.DRAFT, List.of(VALID), "1000");
        Evaluation ev = BlValidator.evaluate(full, invoice("1000"), p -> true);
        assertEquals(100, ev.score());
        assertFalse(ev.criticalFail());
        Evaluation bad = BlValidator.evaluate(full, invoice("1000"), p -> !p.equals("Santos"));
        assertEquals("fail", check(bad, "Porto de embarque").status());
        assertTrue(bad.score() < 100);
    }

    @Test
    @DisplayName("emitir exige numero, shipper, consignee, navio, portos e emissao")
    void issueRequirements() {
        assertTrue(BlValidator.missingForIssue(bl(BlType.OBL, BlStatus.DRAFT, List.of(), "0")).isEmpty());
        BillOfLading b = new BillOfLading(UUID.randomUUID(), UUID.randomUUID(), "", BlType.OBL, BlStatus.DRAFT, null,
                null, null, null, null, null, null, null, null, null, null, null, List.of(), null, BigDecimal.ZERO,
                BigDecimal.ZERO, null, null, null, null, null, null, null, null, null, null, null, 0, null, null, null,
                null, 0);
        assertEquals(7, BlValidator.missingForIssue(b).size());
        assertTrue(BlValidator.evaluate(b, null, p -> false).criticalFail());
    }

    @Test
    @DisplayName("transicoes do fluxo")
    void transitions() {
        assertTrue(BlStatus.canTransition(BlStatus.DRAFT, BlStatus.ISSUED, BlType.OBL));
        assertFalse(BlStatus.canTransition(BlStatus.DRAFT, BlStatus.RELEASED, BlType.OBL));
        assertTrue(BlStatus.canTransition(BlStatus.ISSUED, BlStatus.SURRENDERED, BlType.TBL));
        assertFalse(BlStatus.canTransition(BlStatus.ISSUED, BlStatus.SURRENDERED, BlType.SWB));
        assertTrue(BlStatus.canTransition(BlStatus.ISSUED, BlStatus.RELEASED, BlType.SWB));
        assertTrue(BlStatus.canTransition(BlStatus.SURRENDERED, BlStatus.RELEASED, BlType.OBL));
        assertFalse(BlStatus.canTransition(BlStatus.RELEASED, BlStatus.ISSUED, BlType.OBL));
        assertTrue(BlStatus.ISSUED.editable());
        assertFalse(BlStatus.SURRENDERED.editable());
        assertFalse(BlStatus.RELEASED.editable());
    }
}
