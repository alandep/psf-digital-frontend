package com.eip.modules.customs.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.customs.application.BlEnrichmentService.OcrSuggestionView;
import com.eip.modules.customs.application.BlEnrichmentService.Registry;
import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Header;
import com.eip.modules.customs.domain.model.BlStatus;
import com.eip.modules.customs.domain.model.BlType;

/** OCR do BL -> sugestoes (escalares e nomes do cadastro), aplicacao no cabecalho e prompt da IA. */
class BlEnrichmentTest {

    private static final Registry REG = new Registry(List.of("Global Imports Inc", "Exportadora São Paulo Ltda"),
            List.of("MSC Aurora"), List.of("Santos (BRSSZ)", "Hamburgo"));

    private static BillOfLading bl() {
        return new BillOfLading(UUID.randomUUID(), UUID.randomUUID(), "BL-2026-00001", BlType.OBL, BlStatus.DRAFT,
                null, null, null, null, null, null, null, null, null, null, null, null, // shipper..placeDelivery
                List.of(), null, BigDecimal.ZERO, BigDecimal.ZERO, null, null, null, // containers..shippedOnBoard
                null, null, null, null, null, null, null, // vinculos
                null, 0, null, null, null, null, 3);
    }

    private static List<String> campos(List<OcrSuggestionView> s) {
        return s.stream().map(OcrSuggestionView::campo).toList();
    }

    @Test
    void sugereCamposEscalaresDiretamente() {
        List<String> disc = new ArrayList<>();
        Map<String, Object> ex = Map.of("blNumber", "MSCU123", "type", "swb", "voyage", "123E", "containers",
                List.of("csqu 3054383", "MSKU-9070323"), "grossWeightKg", 40800, "measurementM3", 66,
                "freightTerms", "prepaid", "issueDate", "2026-11-20", "shippedOnBoard", "2026-11-19",
                "description", "Café");
        List<OcrSuggestionView> s = BlEnrichmentService.suggest(bl(), ex, REG, 80, disc);
        assertThat(campos(s)).containsExactlyInAnyOrder("blNumber", "type", "voyage", "containers", "description",
                "grossWeight", "measurement", "freightTerms", "issueDate", "shippedOnBoard");
        assertThat(s).filteredOn(x -> x.campo().equals("containers")).extracting(OcrSuggestionView::valorSugerido)
                .containsExactly("CSQU3054383, MSKU9070323");
        assertThat(s).filteredOn(x -> x.campo().equals("type")).extracting(OcrSuggestionView::valorSugerido)
                .containsExactly("SWB");
        assertThat(disc).isEmpty();
    }

    @Test
    void nomeQueCasaComCadastroViraSugestaoCanonicaENaoCasaViraDiscrepancia() {
        List<String> disc = new ArrayList<>();
        Map<String, Object> ex = Map.of("consignee", "GLOBAL IMPORTS, INC.", "shipper", "Exportadora Sao Paulo Ltda",
                "vessel", "Navio Fantasma", "portLoading", "santos", "portDischarge", "Rotterdam");
        List<OcrSuggestionView> s = BlEnrichmentService.suggest(bl(), ex, REG, 90, disc);
        assertThat(campos(s)).containsExactlyInAnyOrder("consignee", "shipper", "portLoading");
        assertThat(s).filteredOn(x -> x.campo().equals("consignee")).extracting(OcrSuggestionView::valorSugerido)
                .containsExactly("Global Imports Inc");
        assertThat(s).filteredOn(x -> x.campo().equals("shipper")).extracting(OcrSuggestionView::valorSugerido)
                .containsExactly("Exportadora São Paulo Ltda");
        assertThat(s).filteredOn(x -> x.campo().equals("portLoading")).extracting(OcrSuggestionView::valorSugerido)
                .containsExactly("Santos (BRSSZ)");
        assertThat(disc).hasSize(2).allMatch(d -> d.contains("não encontrado no cadastro"));
    }

    @Test
    void aplicarSugestoesAtualizaCabecalhoEResolveIds() {
        UUID customer = UUID.randomUUID();
        UUID vessel = UUID.randomUUID();
        Header h = BlEnrichmentService.header(bl(),
                Map.of("blNumber", "MSCU9", "consignee", "Global Imports Inc", "vessel", "MSC Aurora", "containers",
                        "CSQU3054383, MSKU9070323", "grossWeight", "40800", "issueDate", "2026-11-20", "type",
                        "TBL", "freightTerms", "collect"),
                n -> n.equals("Global Imports Inc") ? customer : null, n -> vessel);
        assertThat(h.number()).isEqualTo("MSCU9");
        assertThat(h.consigneeId()).isEqualTo(customer);
        assertThat(h.consignee()).isEqualTo("Global Imports Inc");
        assertThat(h.vesselId()).isEqualTo(vessel);
        assertThat(h.containers()).containsExactly("CSQU3054383", "MSKU9070323");
        assertThat(h.grossWeight()).isEqualByComparingTo("40800");
        assertThat(h.issueDate()).isEqualTo(LocalDate.of(2026, 11, 20));
        assertThat(h.type()).isEqualTo(BlType.TBL);
        assertThat(h.freightTerms()).isEqualTo("COLLECT");
        assertThat(h.measurement()).isEqualByComparingTo("0");
    }

    @Test
    void promptProibeInventarDados() {
        assertThat(BlEnrichmentService.prompt("{}")).contains("NUNCA invente").contains("SOMENTE com um objeto JSON");
    }
}
