package com.eip.modules.customs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Evaluation;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueModel.Validation;
import com.eip.modules.customs.domain.model.DueStatus;
import com.eip.modules.customs.domain.model.DueValidator;

class DueDomainTest {

    private static Due due(String cnpj, String importer, BigDecimal total) {
        return new Due(UUID.randomUUID(), UUID.randomUUID(), null, "BR202600000001", null, DueStatus.RASCUNHO,
                "Exportadora Ltda", cnpj, importer, "Alemanha", "Santos", "Hamburgo", "FOB", "MARITIMO", "C-1",
                "INV-1", "USD", total, 0, 100, 0, null, null, null, OffsetDateTime.now(), OffsetDateTime.now(), 0);
    }

    private static Item item(String ncm, String qty, String net, String gross) {
        return new Item(UUID.randomUUID(), "Café", ncm, new BigDecimal(qty), "KG", new BigDecimal("10"),
                new BigDecimal(qty).multiply(BigDecimal.TEN), new BigDecimal(net), new BigDecimal(gross), List.of());
    }

    private static Document doc(String type, String status) {
        return new Document(UUID.randomUUID(), null, type, "N1", null, status, null, OffsetDateTime.now());
    }

    private static Validation find(Evaluation e, String id) {
        return e.validations().stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("DU-E completa e consistente tem score 100 e completude 100")
    void fullyValid() {
        Evaluation e = DueValidator.evaluate(due("11222333000181", "Importer GmbH", new BigDecimal("100")),
                List.of(item("09011110", "10", "9", "10")), List.of(),
                List.of(doc("COMMERCIAL_INVOICE", "VALID"), doc("PACKING_LIST", "VALID")));
        assertEquals(100, e.score());
        assertEquals(0, e.rejectionProbability());
        assertEquals(100, e.completionPercentage());
        assertTrue(e.validations().stream().allMatch(v -> v.status().equals("pass")));
    }

    @Test
    @DisplayName("Rascunho vazio reprova as validacoes criticas e tem score baixo")
    void emptyDraft() {
        Evaluation e = DueValidator.evaluate(due(null, null, BigDecimal.ZERO), List.of(), List.of(), List.of());
        assertEquals("fail", find(e, "exportador").status());
        assertEquals("CRITICAL", find(e, "itens").severity());
        assertEquals("fail", find(e, "itens").status());
        assertEquals("warning", find(e, "packing-list").status());
        assertTrue(e.score() < 50);
        assertEquals(100 - e.score(), e.rejectionProbability());
    }

    @Test
    @DisplayName("Pesos, NCM, total, incoterm e documento vencido sao verificados")
    void detailedChecks() {
        Due d = new Due(UUID.randomUUID(), UUID.randomUUID(), null, "R", null, DueStatus.RASCUNHO, "X", "11222333000181",
                "Y", "BR", "Santos", "P", "ABC", "M", "C", "I", "USD", new BigDecimal("999"), 0, 100, 0, null, null,
                null, OffsetDateTime.now(), OffsetDateTime.now(), 0);
        Attribute a = new Attribute(UUID.randomUUID(), "09011110", "Origem", "", true, false, 0, "USUARIO");
        Evaluation e = DueValidator.evaluate(d, List.of(item("123", "10", "11", "10")), List.of(a),
                List.of(doc("COMMERCIAL_INVOICE", "EXPIRED")));
        assertEquals("fail", find(e, "incoterm").status());
        assertEquals("fail", find(e, "ncm").status());
        assertEquals("fail", find(e, "pesos").status());
        assertEquals("fail", find(e, "total").status());
        assertEquals("fail", find(e, "documento-vencido").status());
        assertEquals("fail", find(e, "atributos").status());
    }

    @Test
    @DisplayName("Score usa pesos CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1")
    void weights() {
        assertEquals(4, DueValidator.weight("CRITICAL"));
        assertEquals(3, DueValidator.weight("HIGH"));
        assertEquals(2, DueValidator.weight("MEDIUM"));
        assertEquals(1, DueValidator.weight("LOW"));
        // Apenas packing list ausente (MEDIUM=2): total de pesos 4+3+3+2+2+4+4+3+3+2+3+2+3+3 = 41 -> 39/41
        Evaluation e = DueValidator.evaluate(due("11222333000181", "I", new BigDecimal("100")),
                List.of(item("09011110", "10", "9", "10")), List.of(), List.of(doc("COMMERCIAL_INVOICE", "VALID")));
        assertEquals((int) Math.round(100.0 * 39 / 41), e.score());
    }

    @Test
    @DisplayName("CNPJ valida digitos verificadores")
    void cnpj() {
        assertTrue(DueValidator.isValidCnpj("11.222.333/0001-81"));
        assertFalse(DueValidator.isValidCnpj("11.222.333/0001-82"));
        assertFalse(DueValidator.isValidCnpj("00000000000000"));
        assertFalse(DueValidator.isValidCnpj(null));
    }

    @Test
    @DisplayName("Transicoes manuais: RASCUNHO<->VALIDACAO->PRONTO_ENVIO->ENVIADO; demais so via Siscomex")
    void transitions() {
        assertTrue(DueStatus.RASCUNHO.canMoveTo(DueStatus.VALIDACAO));
        assertTrue(DueStatus.VALIDACAO.canMoveTo(DueStatus.RASCUNHO));
        assertTrue(DueStatus.VALIDACAO.canMoveTo(DueStatus.PRONTO_ENVIO));
        assertTrue(DueStatus.PRONTO_ENVIO.canMoveTo(DueStatus.ENVIADO));
        assertFalse(DueStatus.RASCUNHO.canMoveTo(DueStatus.PRONTO_ENVIO));
        assertFalse(DueStatus.PRONTO_ENVIO.canMoveTo(DueStatus.RASCUNHO));
        assertFalse(DueStatus.ENVIADO.canMoveTo(DueStatus.LIBERADO));
        assertFalse(DueStatus.REJEITADO.canMoveTo(DueStatus.RASCUNHO));
        assertTrue(DueStatus.RASCUNHO.editable());
        assertFalse(DueStatus.ENVIADO.editable());
        assertEquals(DueStatus.EM_ANALISE, DueStatus.parse("EM_ANÁLISE").orElseThrow());
        assertEquals(DueStatus.CONCLUIDO, DueStatus.parse("concluído").orElseThrow());
        assertTrue(DueStatus.parse("xyz").isEmpty());
    }
}
