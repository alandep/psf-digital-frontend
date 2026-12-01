package com.eip.modules.customs.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.application.DueViews.InsightView;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Header;
import com.eip.modules.customs.domain.model.DueModel.Insight;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueStatus;

class DueEnrichmentTest {

    private static Due due(String invoice, String currency, BigDecimal total) {
        return new Due(UUID.randomUUID(), UUID.randomUUID(), null, "BR202600000001", null, DueStatus.RASCUNHO,
                "Exportadora Ltda", "11222333000181", "Importer GmbH", "Alemanha", "Santos", "Hamburgo", "FOB",
                "MARITIMO", "C-1", invoice, currency, total, 0, 100, 0, null, null, null, OffsetDateTime.now(),
                OffsetDateTime.now(), 0);
    }

    private static Item item(String name, String ncm, String qty, String price) {
        return new Item(UUID.randomUUID(), name, ncm, new BigDecimal(qty), "KG", new BigDecimal(price),
                new BigDecimal(qty).multiply(new BigDecimal(price)), BigDecimal.ZERO, BigDecimal.ZERO, List.of());
    }

    // ------------------------------------------------------------ OCR -> sugestoes

    @Test
    @DisplayName("OCR de invoice sugere só campos divergentes e preserva NCM de itens conhecidos")
    void invoiceSuggestions() {
        Due d = due("INV-1", "USD", new BigDecimal("100"));
        Map<String, Object> ex = Map.of("invoiceNumber", "INV-2", "currency", "usd", "incoterm", "FOB",
                "totalAmount", new BigDecimal("250.50"),
                "lines", List.of(Map.of("sku", "Café", "quantity", 10, "unitPrice", 25.05)));
        var out = DueOcrSupport.suggest(d, List.of(item("Café", "09011110", "5", "10")), "COMMERCIAL_INVOICE", ex, 90);
        var campos = out.stream().map(DueOcrSupport.Sugestao::campo).toList();
        assertTrue(campos.containsAll(List.of("invoiceNumber", "totalValue", "itens")));
        assertFalse(campos.contains("currency"), "moeda igual (case-insensitive) não gera sugestão");
        assertFalse(campos.contains("incoterm"));
        var itens = out.stream().filter(s -> s.campo().equals("itens")).findFirst().orElseThrow();
        @SuppressWarnings("unchecked")
        var first = ((List<Map<String, Object>>) itens.valorSugerido()).get(0);
        assertEquals("09011110", first.get("ncm"));
        assertEquals(90, itens.confianca());
    }

    @Test
    @DisplayName("OCR de packing list preenche pesos nos itens existentes")
    void packingListWeights() {
        Map<String, Object> ex = Map.of("reference", "PL-1", "lines",
                List.of(Map.of("sku", "Café", "quantity", 5, "netWeightKg", 90, "grossWeightKg", 100)));
        var out = DueOcrSupport.suggest(due("INV-1", "USD", BigDecimal.TEN), List.of(item("Café", "09011110", "5", "10")),
                "PACKING_LIST", ex, 80);
        assertEquals(1, out.size());
        List<Item> items = DueOcrSupport.toItems(out.get(0).valorSugerido());
        assertEquals(0, new BigDecimal("90").compareTo(items.get(0).netWeightKg()));
        assertEquals("09011110", items.get(0).ncm());
    }

    @Test
    @DisplayName("Aplicar campo escalar valida moeda e valor")
    void applyScalar() {
        Header h = new Header("E", "1", "I", "BR", null, null, "FOB", null, null, "X", "USD", BigDecimal.ONE);
        assertEquals("EUR", DueOcrSupport.applyScalar(h, "currency", "eur").currency());
        assertEquals(0, new BigDecimal("9.9").compareTo(DueOcrSupport.applyScalar(h, "totalValue", "9.9").totalValue()));
        assertThrows(DueException.class, () -> DueOcrSupport.applyScalar(h, "currency", "DOLAR"));
        assertThrows(DueException.class, () -> DueOcrSupport.applyScalar(h, "desconhecido", "x"));
    }

    // ------------------------------------------------------------ JSON da IA

    @Test
    @DisplayName("Parse do insight remove cercas, limita listas e descarta itens fora do esquema")
    void parseInsightFenced() {
        StringBuilder sb = new StringBuilder("```json\n{\"bottlenecks\":[");
        for (int i = 0; i < 12; i++) {
            sb.append(i > 0 ? "," : "").append("\"g").append(i).append('"');
        }
        sb.append("],\"suggestions\":[{\"field\":\"ncm\",\"suggestion\":\"Revisar\",\"confidence\":150,\"impact\":\"x\"},"
                + "{\"suggestion\":\"sem campo\"},\"lixo\"],\"rejectionAdjustment\":40,"
                + "\"executiveSummary\":\"Resumo\"}\n```");
        var p = DueAiSupport.parseInsight(sb.toString());
        assertEquals(8, p.bottlenecks().size());
        assertEquals(1, p.suggestions().size());
        assertEquals(100, p.suggestions().get(0).confidence());
        assertEquals("MEDIUM", p.suggestions().get(0).impact());
        assertEquals("IA", p.suggestions().get(0).source());
        assertEquals(15, p.adjustment());
        assertEquals(DueAiSupport.rejection(80, 15), 35);
    }

    @Test
    @DisplayName("JSON inválido da IA vira erro claro, sem conteúdo fictício")
    void parseInsightInvalid() {
        assertThrows(DueException.class, () -> DueAiSupport.parseInsight("isto não é json"));
        assertThrows(DueException.class, () -> DueAiSupport.parseInsight("[1,2]"));
        assertThrows(DueException.class, () -> DueAiSupport.parseInsight("{\"outro\":1}"));
    }

    // ------------------------------------------------------------ cache por hash

    @Test
    @DisplayName("Insight com mesmo hash é reaproveitado (cached=true); hash diferente não é")
    void cacheByHash() {
        var parsed = DueAiSupport.parseInsight("{\"bottlenecks\":[\"a\"],\"rejectionAdjustment\":-5,"
                + "\"executiveSummary\":\"ok\"}");
        var payload = DueEnrichmentService.payload(70, parsed);
        assertEquals(25, payload.rejectionProbability());
        String json = DueAiSupport.MAPPER.valueToTree(payload).toString();
        String hash = DueAiSupport.sha256("entrada");
        Insight saved = new Insight(json, hash, "gemini", OffsetDateTime.now());
        Optional<InsightView> hit = DueEnrichmentService.reuse(Optional.of(saved), hash);
        assertTrue(hit.isPresent());
        assertTrue(hit.get().cached());
        assertEquals(25, hit.get().rejectionProbability());
        assertEquals(-5, DueAiSupport.adjustmentOf(json));
        assertTrue(DueEnrichmentService.reuse(Optional.of(saved), DueAiSupport.sha256("outra")).isEmpty());
        assertTrue(DueEnrichmentService.reuse(Optional.empty(), hash).isEmpty());
    }

    // ------------------------------------------------------------ atributos

    @Test
    @DisplayName("Parse de atributos aceita só NCMs dos itens; merge não sobrescreve valor do usuário")
    void attributesMerge() {
        var suggested = DueAiSupport.parseAttributes("```json\n[{\"ncm\":\"0901.11.10\",\"name\":\"Origem\","
                + "\"value\":\"Brasil\",\"required\":true,\"confidence\":80},"
                + "{\"ncm\":\"99999999\",\"name\":\"X\"},{\"ncm\":\"09011110\",\"name\":\"Torra\",\"value\":\"\"}]\n```",
                Set.of("09011110"));
        assertEquals(2, suggested.size());
        Attribute user = new Attribute(UUID.randomUUID(), "09011110", "origem", "Minas", false, false, 0, "USUARIO");
        Attribute oldAi = new Attribute(UUID.randomUUID(), "09011110", "Torra", "média", false, true, 40, "IA");
        var merged = DueAiSupport.mergeAttributes(List.of(user, oldAi), suggested);
        assertEquals(2, merged.size());
        assertEquals("Minas", merged.get(0).value());
        assertEquals("USUARIO", merged.get(0).source());
        assertEquals("média", merged.get(1).value(), "valor vazio sugerido não apaga o existente");
        assertEquals("IA", merged.get(1).source());
        assertThrows(DueException.class, () -> DueAiSupport.parseAttributes("não json", Set.of("09011110")));
    }

    // ------------------------------------------------------------ Siscomex + upload

    @Test
    @DisplayName("Situação oficial do Siscomex é mapeada para status do EIP")
    void siscomexStatus() {
        var m = DueAiSupport.MAPPER;
        assertEquals(Optional.of(DueStatus.AVERBADO),
                DueSiscomexSupport.status("{\"situacaoDue\":\"Averbada\"}", m));
        assertEquals(Optional.of(DueStatus.LIBERADO),
                DueSiscomexSupport.status("{\"dados\":{\"situacao\":{\"descricao\":\"Desembaraçada\"}}}", m));
        assertEquals(Optional.of(DueStatus.EM_ANALISE),
                DueSiscomexSupport.status("{\"situacao\":\"Em análise fiscal\"}", m));
        assertEquals(Optional.of(DueStatus.REJEITADO), DueSiscomexSupport.map("Cancelada"));
        assertEquals(Optional.of(DueStatus.RECEBIDO), DueSiscomexSupport.map("Registrada"));
        assertTrue(DueSiscomexSupport.status("{\"situacao\":\"Desconhecida\"}", m).isEmpty());
        assertTrue(DueSiscomexSupport.status("não json", m).isEmpty());
    }

    @Test
    @DisplayName("MIME é detectado pelo conteúdo, não pelo cabeçalho")
    void mimeByMagicBytes() {
        assertEquals("application/pdf", DueEnrichmentService.detectMime("%PDF-1.7 ...".getBytes()));
        assertEquals("image/png", DueEnrichmentService.detectMime(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10}));
        assertEquals("image/jpeg", DueEnrichmentService.detectMime(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0}));
        assertNull(DueEnrichmentService.detectMime("MZ executavel".getBytes()));
    }
}
