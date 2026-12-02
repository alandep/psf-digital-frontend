package com.eip.modules.customs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.domain.model.ReModel.Document;
import com.eip.modules.customs.domain.model.ReModel.Evaluation;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.eip.modules.customs.domain.model.ReModel.LegalEntityRef;
import com.eip.modules.customs.domain.model.ReModel.Re;
import com.eip.modules.customs.domain.model.ReModel.ReferenceData;
import com.eip.modules.customs.domain.model.ReStatus;
import com.eip.modules.customs.domain.model.ReValidator;

class ReValidatorTest {

    private static final String CNPJ = "11.222.333/0001-81";

    private static Re re(String cnpj, String incoterm, BigDecimal total) {
        return new Re(UUID.randomUUID(), UUID.randomUUID(), "RE1", ReStatus.PENDENTE, "Cafe SA", cnpj, "ACME",
                "China", null, incoterm, "Santos", "MARITIMO", "Venda", "USD", total, "MANUAL", null, null, null,
                null, null, null, null, null, null, null, 0);
    }

    private static Item item(String ncm, String net, String gross) {
        return new Item(UUID.randomUUID(), "Cafe", ncm, new BigDecimal("10"), "TON", new BigDecimal("1000"),
                new BigDecimal(net), new BigDecimal(gross), null);
    }

    private static ReferenceData ref(boolean client, boolean country, boolean port) {
        return new ReferenceData(List.of(new LegalEntityRef("11222333000181", "Cafe SA")), client, country, port,
                false, Set.of());
    }

    @Test
    @DisplayName("RE completo e consistente: VALIDADO, scores 100, sem divergencias")
    void cleanRe() {
        Evaluation ev = ReValidator.evaluate(re(CNPJ, "FOB", new BigDecimal("1000")),
                List.of(item("09011110", "9000", "9500")), List.of(), ref(true, true, true));
        assertEquals(ReStatus.VALIDADO, ev.status());
        assertTrue(ev.divergences().isEmpty());
        assertEquals(100, ev.migrationScore());
        assertEquals(100, ev.consistencyScore());
    }

    @Test
    @DisplayName("CNPJ de outra empresa, Incoterm invalido e NCM curto geram divergencias HIGH")
    void highDivergences() {
        Evaluation ev = ReValidator.evaluate(re("11.444.777/0001-61", "XYZ", new BigDecimal("1000")),
                List.of(item("0901", "9000", "9500")), List.of(), ref(true, true, true));
        assertEquals(ReStatus.DIVERGENTE, ev.status());
        assertTrue(ev.divergences().stream().anyMatch(d -> d.field().equals("exporterCnpj") && d.severity().equals("HIGH")));
        assertTrue(ev.divergences().stream().anyMatch(d -> d.field().equals("incoterm")));
        assertTrue(ev.divergences().stream().anyMatch(d -> d.field().equals("itens[1].ncm")));
        assertTrue(ev.divergences().stream().allMatch(d -> d.aiConfidence() == 100));
        assertEquals(100 - 3 * 25, ev.consistencyScore());
        assertTrue(ev.migrationScore() < 100);
    }

    @Test
    @DisplayName("Cliente fora do CRM, documento vencido e soma divergente sao MEDIUM e mantem VALIDADO")
    void mediumKeepsValidated() {
        Document expired = new Document(UUID.randomUUID(), "CERTIFICADO_ORIGEM", "123", "EXPIRED", null);
        Evaluation ev = ReValidator.evaluate(re(CNPJ, "FOB", new BigDecimal("5000")),
                List.of(item("09011110", "9000", "9500")), List.of(expired), ref(false, true, true));
        assertEquals(ReStatus.VALIDADO, ev.status());
        assertEquals(3, ev.divergences().size());
        assertEquals(70, ev.consistencyScore());
    }

    @Test
    @DisplayName("Peso liquido maior que o bruto e RE sem itens sao HIGH")
    void weightsAndNoItems() {
        Evaluation heavy = ReValidator.evaluate(re(CNPJ, "FOB", new BigDecimal("1000")),
                List.of(item("09011110", "9600", "9500")), List.of(), ref(true, true, true));
        assertEquals(ReStatus.DIVERGENTE, heavy.status());
        Evaluation none = ReValidator.evaluate(re(CNPJ, "FOB", new BigDecimal("1000")), List.of(), List.of(),
                ref(true, true, true));
        assertEquals(ReStatus.DIVERGENTE, none.status());
    }

    @Test
    @DisplayName("Digitos verificadores do CNPJ")
    void cnpj() {
        assertTrue(ReValidator.validCnpj("11222333000181"));
        assertFalse(ReValidator.validCnpj("11222333000182"));
        assertFalse(ReValidator.validCnpj("11111111111111"));
    }
}
