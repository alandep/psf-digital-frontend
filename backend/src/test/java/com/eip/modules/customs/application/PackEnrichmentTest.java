package com.eip.modules.customs.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.customs.application.PackEnrichmentService.OcrSuggestionView;
import com.eip.modules.customs.domain.model.PackModel.Header;
import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.model.PackStatus;

/** OCR da packing list -> sugestoes, aplicacao em cabecalho/itens e prompt da IA. */
class PackEnrichmentTest {

    private static final BigDecimal Z = BigDecimal.ZERO;

    private static PackingList pl(String gross, String net) {
        return new PackingList(UUID.randomUUID(), UUID.randomUUID(), "PL-2026-0001", PackStatus.RASCUNHO, null, null,
                "Exp", "11222333000181", UUID.randomUUID(), "Buyer", "DE", "Santos", "Hamburgo", null, null,
                LocalDate.now(), null, 1, new BigDecimal(gross), new BigDecimal(net), Z, Z, Z, Z, 0, null, null,
                null, null, 0);
    }

    private static Item item(String qty, String net, String gross) {
        return new Item(UUID.randomUUID(), UUID.randomUUID(), "Café", "Green coffee", "09011110",
                new BigDecimal(qty), "KG", new BigDecimal(net), new BigDecimal(gross), "SACO", 10, "10x10x10", "M",
                Z);
    }

    @Test
    void sugereNumeroEItensQuandoNumeroDeLinhasConfere() {
        List<String> disc = new ArrayList<>();
        List<OcrSuggestionView> s = PackEnrichmentService.suggest(pl("100", "90"),
                List.of(item("10", "90", "100")),
                Map.of("reference", "PL-2024-0001", "totalGrossWeightKg", 1020, "totalNetWeightKg", 1000, "lines",
                        List.of(Map.of("sku", "CAFE", "quantity", 1000, "grossWeightKg", 1020, "netWeightKg", 1000))),
                90, disc);
        assertThat(s).extracting(OcrSuggestionView::campo).containsExactly("packingListNumber", "item[0].quantity",
                "item[0].netWeight", "item[0].grossWeight");
        assertThat(disc).anyMatch(d -> d.startsWith("Peso bruto total")).anyMatch(d -> d.startsWith("Peso líquido total"));
    }

    @Test
    void linhasEmQuantidadeDiferenteViramDiscrepancia() {
        List<String> disc = new ArrayList<>();
        List<OcrSuggestionView> s = PackEnrichmentService.suggest(pl("0", "0"),
                List.of(item("1", "1", "1"), item("2", "2", "2")),
                Map.of("lines", List.of(Map.of("quantity", 1, "grossWeightKg", 1, "netWeightKg", 1))), 80, disc);
        assertThat(s).isEmpty();
        assertThat(disc).hasSize(1);
    }

    @Test
    void aplicarSugestoesAtualizaCabecalhoEItens() {
        Header h = PackEnrichmentService.header(pl("0", "0"), Map.of("packingListNumber", "PL-9"));
        assertThat(h.number()).isEqualTo("PL-9");
        assertThat(h.buyerName()).isEqualTo("Buyer");
        List<Item> out = PackEnrichmentService.items(List.of(item("10", "9", "10")),
                Map.of("item[0].quantity", "1000", "item[0].grossWeight", "1020"));
        assertThat(out.get(0).quantity()).isEqualByComparingTo("1000");
        assertThat(out.get(0).grossWeightKg()).isEqualByComparingTo("1020");
        assertThat(out.get(0).netWeightKg()).isEqualByComparingTo("9");
        assertThat(PackEnrichmentService.items(List.of(item("10", "9", "10")), Map.of("packingListNumber", "X")))
                .isNull();
    }

    @Test
    void promptProibeInventarDados() {
        assertThat(PackEnrichmentService.prompt("{}")).contains("NUNCA invente").contains("SOMENTE com um objeto JSON");
    }
}
