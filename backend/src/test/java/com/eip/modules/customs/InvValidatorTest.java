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

import com.eip.modules.customs.domain.model.InvModel.Check;
import com.eip.modules.customs.domain.model.InvModel.Evaluation;
import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvModel.ReferenceData;
import com.eip.modules.customs.domain.model.InvModel.Totals;
import com.eip.modules.customs.domain.model.InvStatus;
import com.eip.modules.customs.domain.model.InvValidator;

class InvValidatorTest {

    private static final String CNPJ = "11.222.333/0001-81";

    private static BigDecimal bd(String s) {
        return new BigDecimal(s);
    }

    private static Item item(String qty, String price, String net, String gross, String ncm) {
        return new Item(null, UUID.randomUUID(), "Café", "Green coffee beans", null, ncm, bd(qty), "KG", bd(net),
                bd(gross), bd(price), BigDecimal.ZERO, "BR", null);
    }

    private static Invoice invoice(String incoterm, String freight, String insurance, String total) {
        return full("Exportadora SA", UUID.randomUUID(), "1 Main St", "US", "Santos", "New York", incoterm,
                "CARTA_CREDITO", "A_VISTA", "USD", bd("5.2"), bd(freight), bd(insurance), bd(total),
                UUID.randomUUID());
    }

    private static Invoice full(String exporter, UUID buyerId, String address, String country, String origin,
            String dest, String incoterm, String payment, String sale, String currency, BigDecimal rate,
            BigDecimal freight, BigDecimal insurance, BigDecimal total, UUID exportId) {
        return new Invoice(UUID.randomUUID(), UUID.randomUUID(), "INV-2026-00001", InvStatus.RASCUNHO, exporter, CNPJ,
                buyerId, "Buyer Inc", address, country, origin, dest, incoterm, payment, sale, currency, rate,
                rate == null ? null : LocalDate.now(), rate == null ? null : "MANUAL", LocalDate.now(), BD0(),
                freight, insurance, BD0(), BD0(), total, BD0(), BD0(), BD0(), null, exportId, null, null, 0, null,
                null, null, null, null, null, 0, null, null);
    }

    private static BigDecimal BD0() {
        return BigDecimal.ZERO;
    }

    private static Check check(Evaluation ev, String name) {
        return ev.checks().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    private static final ReferenceData OK = new ReferenceData(true, true);

    @Test
    @DisplayName("totais: subtotal + frete + seguro + outras - desconto, pesos e quantidade somados")
    void totals() {
        List<Item> items = List.of(item("10", "2.50", "9", "10", "09011110"), item("5", "4", "4", "5", "09011110"));
        Totals t = InvValidator.totals(items, bd("10"), bd("2"), bd("3"), bd("5"));
        assertEquals(bd("45.00"), t.subtotal());
        assertEquals(bd("55.00"), t.totalValue());
        assertEquals(bd("13.000"), t.netWeight());
        assertEquals(bd("15.000"), t.grossWeight());
        assertEquals(bd("15.000"), t.quantity());
    }

    @Test
    @DisplayName("total nunca fica negativo")
    void totalNeverNegative() {
        Totals t = InvValidator.totals(List.of(item("1", "10", "1", "1", "09011110")), null, null, null, bd("500"));
        assertEquals(0, t.totalValue().signum());
    }

    @Test
    @DisplayName("CNPJ valido e invalido")
    void cnpj() {
        assertTrue(InvValidator.validCnpj(CNPJ));
        assertFalse(InvValidator.validCnpj("11.222.333/0001-82"));
        assertFalse(InvValidator.validCnpj("00000000000000"));
        assertFalse(InvValidator.validCnpj(null));
    }

    @Test
    @DisplayName("invoice completa tem score 100 e sem falha critica")
    void fullInvoicePasses() {
        Invoice inv = invoice("FOB", "0", "0", "25");
        Evaluation ev = InvValidator.evaluate(inv, List.of(item("10", "2.50", "9", "10", "09011110")), OK);
        assertEquals(100, ev.score());
        assertEquals(0, ev.rejectionProbability());
        assertFalse(ev.criticalFail());
        assertEquals(100, ev.completion());
    }

    @Test
    @DisplayName("CIF exige frete e seguro; CFR exige frete; FOB com frete gera warning")
    void incotermCoherence() {
        List<Item> items = List.of(item("1", "10", "1", "1", "09011110"));
        String name = "Incoterm × frete/seguro";
        assertEquals("fail", check(InvValidator.evaluate(invoice("CIF", "5", "0", "10"), items, OK), name).status());
        assertEquals("pass", check(InvValidator.evaluate(invoice("CIF", "5", "1", "10"), items, OK), name).status());
        assertEquals("fail", check(InvValidator.evaluate(invoice("CFR", "0", "1", "10"), items, OK), name).status());
        assertEquals("pass", check(InvValidator.evaluate(invoice("CPT", "3", "0", "10"), items, OK), name).status());
        assertEquals("warning", check(InvValidator.evaluate(invoice("FOB", "3", "0", "10"), items, OK), name).status());
        assertEquals("pass", check(InvValidator.evaluate(invoice("DAP", "0", "0", "10"), items, OK), name).status());
    }

    @Test
    @DisplayName("sem itens, NCM curta e peso liquido > bruto geram falhas")
    void itemFailures() {
        Invoice inv = invoice("FOB", "0", "0", "0");
        Evaluation none = InvValidator.evaluate(inv, List.of(), OK);
        assertEquals("fail", check(none, "Itens").status());
        assertEquals("fail", check(none, "Valor total").status());
        assertTrue(none.criticalFail());

        Evaluation bad = InvValidator.evaluate(invoice("FOB", "0", "0", "10"),
                List.of(item("1", "10", "5", "1", "0901")), OK);
        assertEquals("fail", check(bad, "NCM dos itens").status());
        assertEquals("fail", check(bad, "Pesos dos itens").status());
        assertTrue(bad.criticalFail());
        assertTrue(bad.score() < 100);
    }

    @Test
    @DisplayName("moeda estrangeira sem taxa gera warning e nao conta como aprovada")
    void missingRateWarns() {
        Invoice inv = full("E", null, null, null, null, null, "FOB", null, null, "EUR", null, BD0(), BD0(), BD0(),
                null);
        Evaluation ev = InvValidator.evaluate(inv, List.of(), new ReferenceData(false, false));
        assertEquals("warning", check(ev, "Taxa de câmbio").status());
        assertEquals("fail", check(ev, "Comprador (CRM)").status());
    }

    @Test
    @DisplayName("transicoes de status e edicao")
    void transitions() {
        assertTrue(InvStatus.canTransition(InvStatus.RASCUNHO, InvStatus.VALIDADA));
        assertTrue(InvStatus.canTransition(InvStatus.GERADA, InvStatus.VALIDADA));
        assertTrue(InvStatus.canTransition(InvStatus.EDITADA, InvStatus.VALIDADA));
        assertTrue(InvStatus.canTransition(InvStatus.VALIDADA, InvStatus.APROVADA));
        assertTrue(InvStatus.canTransition(InvStatus.APROVADA, InvStatus.ENVIADA));
        assertTrue(InvStatus.canTransition(InvStatus.ENVIADA, InvStatus.UTILIZADA));
        assertTrue(InvStatus.canTransition(InvStatus.UTILIZADA, InvStatus.ARQUIVADA));
        assertFalse(InvStatus.canTransition(InvStatus.RASCUNHO, InvStatus.APROVADA));
        assertFalse(InvStatus.canTransition(InvStatus.APROVADA, InvStatus.VALIDADA));
        assertFalse(InvStatus.canTransition(InvStatus.ARQUIVADA, InvStatus.RASCUNHO));
        assertEquals(InvStatus.EDITADA, InvStatus.VALIDADA.afterEdit());
        assertEquals(InvStatus.EDITADA, InvStatus.APROVADA.afterEdit());
        assertEquals(InvStatus.RASCUNHO, InvStatus.RASCUNHO.afterEdit());
        assertFalse(InvStatus.ENVIADA.editable());
        assertFalse(InvStatus.UTILIZADA.editable());
        assertFalse(InvStatus.ARQUIVADA.editable());
        assertTrue(InvStatus.EDITADA.editable());
    }
}
