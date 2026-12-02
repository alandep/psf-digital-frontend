package com.eip.modules.customs.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.customs.application.InvEnrichmentService.OcrSuggestionView;
import com.eip.modules.customs.domain.model.InvModel.Header;
import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvStatus;

/** OCR da invoice -> sugestoes, aplicacao em cabecalho/itens e prompt da IA. */
class InvEnrichmentTest {

    private static final BigDecimal Z = BigDecimal.ZERO;

    private static Invoice inv(BigDecimal total) {
        return new Invoice(UUID.randomUUID(), UUID.randomUUID(), "INV-2026-00001", InvStatus.RASCUNHO, "Exp",
                "11222333000181", UUID.randomUUID(), "Buyer", "Addr", "DE", "Santos", "Hamburgo", "FOB",
                "CARTA_CREDITO", "A_VISTA", "USD", null, null, null, LocalDate.now(), total, Z, Z, Z, Z, total, Z, Z,
                Z, null, null, null, null, 0, null, null, null, null, null, null, 0, null, null);
    }

    private static Item item(String qty, String price) {
        return new Item(UUID.randomUUID(), UUID.randomUUID(), "Café", "Green coffee", null, "09011110",
                new BigDecimal(qty), "KG", Z, Z, new BigDecimal(price), Z, "BR", null);
    }

    @Test
    void sugereCabecalhoEItensQuandoNumeroDeLinhasConfere() {
        List<String> disc = new ArrayList<>();
        List<OcrSuggestionView> s = InvEnrichmentService.suggest(inv(new BigDecimal("100")), List.of(item("10", "10")),
                Map.of("invoiceNumber", "INV-2024-0001", "currency", "eur", "incoterm", "FOB", "totalAmount", 4500,
                        "lines", List.of(Map.of("sku", "CAFE", "quantity", 1000, "unitPrice", 4.5))), 90, disc);
        assertThat(s).extracting(OcrSuggestionView::campo)
                .containsExactly("invoiceNumber", "currency", "item[0].quantity", "item[0].unitPrice");
        assertThat(disc).anyMatch(d -> d.startsWith("Total do documento"));
    }

    @Test
    void linhasEmQuantidadeDiferenteViramDiscrepancia() {
        List<String> disc = new ArrayList<>();
        List<OcrSuggestionView> s = InvEnrichmentService.suggest(inv(Z), List.of(item("1", "1"), item("2", "2")),
                Map.of("lines", List.of(Map.of("quantity", 1, "unitPrice", 1))), 80, disc);
        assertThat(s).isEmpty();
        assertThat(disc).hasSize(1);
    }

    @Test
    void aplicarSugestoesAtualizaCabecalhoEItensComTotal() {
        Header h = InvEnrichmentService.header(inv(Z), Map.of("currency", "EUR", "incoterm", "CIF"));
        assertThat(h.currency()).isEqualTo("EUR");
        assertThat(h.incoterm()).isEqualTo("CIF");
        assertThat(h.invoiceNumber()).isEqualTo("INV-2026-00001");
        List<Item> out = InvEnrichmentService.items(List.of(item("10", "2")), Map.of("item[0].quantity", "1000"));
        assertThat(out.get(0).quantity()).isEqualByComparingTo("1000");
        assertThat(out.get(0).totalValue()).isEqualByComparingTo("2000.00");
        assertThat(InvEnrichmentService.items(List.of(item("10", "2")), Map.of("currency", "EUR"))).isNull();
    }

    @Test
    void promptProibeInventarDados() {
        assertThat(InvEnrichmentService.prompt("{}")).contains("NUNCA invente").contains("SOMENTE com um objeto JSON");
    }
}