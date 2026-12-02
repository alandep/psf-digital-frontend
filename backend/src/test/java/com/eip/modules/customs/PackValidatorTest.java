package com.eip.modules.customs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.PackModel.Check;
import com.eip.modules.customs.domain.model.PackModel.Evaluation;
import com.eip.modules.customs.domain.model.PackModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.PackModel.InvoiceLine;
import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.model.PackModel.Totals;
import com.eip.modules.customs.domain.model.PackStatus;
import com.eip.modules.customs.domain.model.PackValidator;

class PackValidatorTest {

    private static BigDecimal d(String v) {
        return new BigDecimal(v);
    }

    private static Item item(String ncm, String qty, String net, String gross, int count) {
        return new Item(UUID.randomUUID(), null, "Prod", null, ncm, d(qty), "KG", d(net), d(gross), "SACARIA", count,
                "100x50x40", "MK", PackValidator.volume("100x50x40", count));
    }

    private static PackingList pl(PackStatus status, UUID embarque) {
        return new PackingList(UUID.randomUUID(), UUID.randomUUID(), "PL-2026-0001", status, UUID.randomUUID(), "INV-1",
                "Exp", "12345678000199", UUID.randomUUID(), "Buyer", "US", "BRSSZ", "USNYC", embarque, null,
                LocalDate.of(2026, 1, 10), null, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 0, null, null, null, null, 0);
    }

    private static InvoiceFacts facts(String gross, String net) {
        return new InvoiceFacts(UUID.randomUUID(), "INV-1", d(gross), d(net),
                List.of(new InvoiceLine("12345678", d("100"))));
    }

    private static Check find(Evaluation ev, String name) {
        return ev.checks().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("totais somam volumes, pesos e volume m3")
    void totals() {
        Totals t = PackValidator.totals(List.of(item("12345678", "100", "90", "100", 2),
                item("12345678", "50", "45", "50", 1)));
        assertEquals(3, t.packages());
        assertEquals(0, d("150").compareTo(t.grossWeight()));
        assertEquals(0, d("135").compareTo(t.netWeight()));
        assertEquals(0, d("0.600").compareTo(t.volume()));
    }

    @Test
    @DisplayName("volume interpreta dimensoes e retorna zero quando invalido")
    void volume() {
        assertEquals(0, d("0.400").compareTo(PackValidator.volume("100x50x40", 2)));
        assertEquals(0, BigDecimal.ZERO.compareTo(PackValidator.volume("abc", 2)));
        assertEquals(0, BigDecimal.ZERO.compareTo(PackValidator.volume("100x50x40", 0)));
    }

    @Test
    @DisplayName("discrepancia: 2 casas, zero sem peso da invoice")
    void discrepancy() {
        assertEquals(d("1.00"), PackValidator.discrepancy(d("101"), d("100")));
        assertEquals(d("3.50"), PackValidator.discrepancy(d("96.5"), d("100")));
        assertEquals(d("0.00"), PackValidator.discrepancy(d("10"), BigDecimal.ZERO));
    }

    @Test
    @DisplayName("discrepancia <=1% pass, <=3% warning, >3% fail")
    void weightThresholds() {
        List<Item> items = List.of(item("12345678", "100", "90", "100", 1));
        PackingList p = pl(PackStatus.RASCUNHO, null);
        assertEquals("pass", find(PackValidator.evaluate(p, items, facts("100", "90")), "Peso bruto x invoice").status());
        assertEquals("pass", find(PackValidator.evaluate(p, items, facts("101", "90")), "Peso bruto x invoice").status());
        Check warn = find(PackValidator.evaluate(p, items, facts("103", "90")), "Peso bruto x invoice");
        assertEquals("warning", warn.status());
        assertEquals("MEDIUM", warn.severity());
        Check fail = find(PackValidator.evaluate(p, items, facts("110", "90")), "Peso bruto x invoice");
        assertEquals("fail", fail.status());
        assertEquals("HIGH", fail.severity());
    }

    @Test
    @DisplayName("sem invoice e sem itens ha falha critica e score baixo")
    void criticalFailures() {
        Evaluation ev = PackValidator.evaluate(pl(PackStatus.RASCUNHO, null), List.of(), null);
        assertTrue(ev.criticalFail());
        assertEquals("fail", find(ev, "Invoice vinculada").status());
        assertEquals("fail", find(ev, "Itens").status());
    }

    @Test
    @DisplayName("packing list consistente tem score 100 e sem falha critica")
    void allPass() {
        List<Item> items = List.of(item("12345678", "100", "90", "100", 2));
        Evaluation ev = PackValidator.evaluate(pl(PackStatus.RASCUNHO, null), items, facts("100", "90"));
        assertFalse(ev.criticalFail());
        assertEquals(100, ev.score());
    }

    @Test
    @DisplayName("validacoes de NCM, pesos e quantidade")
    void itemValidations() {
        List<Item> items = List.of(item("123", "0", "120", "100", 1));
        Evaluation ev = PackValidator.evaluate(pl(PackStatus.RASCUNHO, null), items, facts("100", "90"));
        assertEquals("fail", find(ev, "NCM").status());
        assertEquals("fail", find(ev, "Pesos por item").status());
        assertEquals("fail", find(ev, "Quantidade").status());
    }

    @Test
    @DisplayName("embarque exigido a partir de APROVADO")
    void embarqueRequired() {
        List<Item> items = List.of(item("12345678", "100", "90", "100", 1));
        assertEquals("fail", find(PackValidator.evaluate(pl(PackStatus.APROVADO, null), items, facts("100", "90")),
                "Embarque").status());
        assertEquals("pass", find(PackValidator.evaluate(pl(PackStatus.APROVADO, UUID.randomUUID()), items,
                facts("100", "90")), "Embarque").status());
        assertEquals("pass", find(PackValidator.evaluate(pl(PackStatus.RASCUNHO, null), items, facts("100", "90")),
                "Embarque").status());
    }

    @Test
    @DisplayName("transicoes de status seguem o fluxo e edicao reabre validacao")
    void transitions() {
        assertTrue(PackStatus.canTransition(PackStatus.RASCUNHO, PackStatus.PENDENTE_VALIDACAO));
        assertTrue(PackStatus.canTransition(PackStatus.PENDENTE_VALIDACAO, PackStatus.VALIDADO));
        assertTrue(PackStatus.canTransition(PackStatus.VALIDADO, PackStatus.APROVADO));
        assertTrue(PackStatus.canTransition(PackStatus.APROVADO, PackStatus.VINCULADO_EMBARQUE));
        assertTrue(PackStatus.canTransition(PackStatus.VINCULADO_EMBARQUE, PackStatus.FINALIZADO));
        assertFalse(PackStatus.canTransition(PackStatus.RASCUNHO, PackStatus.APROVADO));
        assertFalse(PackStatus.canTransition(PackStatus.FINALIZADO, PackStatus.RASCUNHO));
        assertEquals(PackStatus.PENDENTE_VALIDACAO, PackStatus.VALIDADO.afterEdit());
        assertEquals(PackStatus.PENDENTE_VALIDACAO, PackStatus.APROVADO.afterEdit());
        assertEquals(PackStatus.RASCUNHO, PackStatus.RASCUNHO.afterEdit());
        assertFalse(PackStatus.VINCULADO_EMBARQUE.editable());
        assertFalse(PackStatus.FINALIZADO.editable());
        assertTrue(PackStatus.APROVADO.editable());
        assertThrows(DueException.class, () -> PackStatus.parse("XPTO"));
    }

    @Test
    @DisplayName("completude conta campos obrigatorios preenchidos")
    void completeness() {
        assertEquals(100, PackValidator.completeness(pl(PackStatus.RASCUNHO, null),
                List.of(item("12345678", "100", "90", "100", 1))));
        assertEquals(80, PackValidator.completeness(pl(PackStatus.RASCUNHO, null), List.of()));
    }
}
