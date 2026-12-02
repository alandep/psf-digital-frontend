package com.eip.modules.customs.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.customs.application.CertEnrichmentService.OcrSuggestionView;
import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Header;
import com.eip.modules.customs.domain.model.CertStatus;
import com.eip.modules.customs.domain.model.CertTipo;
import com.eip.modules.customs.domain.model.DueException;

/** OCR -> sugestoes, aplicacao de sugestoes e parse da IA dos certificados. */
class CertEnrichmentTest {

    private static Cert cert() {
        return new Cert(UUID.randomUUID(), UUID.randomUUID(), "CERT-2026-00001", CertTipo.ORIGEM, CertStatus.SOLICITADO,
                UUID.randomUUID(), "Soja", "12019000", "US", "Exportadora", UUID.randomUUID(), "Importer Inc",
                "MAPA", null, null, null, null, null, null, null, null, null, null, null, null, 3L, null, null);
    }

    @Test
    void ocrGeraSugestoesSoParaCamposAplicaveisEApontaDivergencias() {
        List<String> disc = new ArrayList<>();
        List<OcrSuggestionView> s = CertEnrichmentService.suggest(cert(), Map.of("certificateNumber", "FITO-1",
                "certificateType", "FITOSSANITARIO", "issueDate", "2026-11-20", "expiryDate", "2027-05-20",
                "destinationCountry", "cn", "productName", "Milho", "ncm", "10059010", "issuingAuthority", "MAPA"),
                90, disc);
        assertThat(s).extracting(OcrSuggestionView::campo)
                .containsExactly("certificateNumber", "tipo", "issueDate", "expiryDate", "destinationCountry");
        assertThat(s).allMatch(x -> x.confianca() == 90);
        assertThat(disc).anyMatch(d -> d.startsWith("Produto")).anyMatch(d -> d.startsWith("NCM"));
    }

    @Test
    void tipoDesconhecidoViraDiscrepanciaSemSugestao() {
        List<String> disc = new ArrayList<>();
        List<OcrSuggestionView> s = CertEnrichmentService.suggest(cert(), Map.of("certificateType", "XPTO"), 80, disc);
        assertThat(s).isEmpty();
        assertThat(disc).hasSize(1);
    }

    @Test
    void aplicarSugestoesPreservaVinculosECadastros() {
        Cert c = cert();
        Header h = CertEnrichmentService.apply(c, Map.of("certificateNumber", "FITO-1", "tipo", "FITOSSANITARIO",
                "expiryDate", "2027-05-20"));
        assertThat(h.certificateNumber()).isEqualTo("FITO-1");
        assertThat(h.tipo()).isEqualTo(CertTipo.FITOSSANITARIO);
        assertThat(h.expiryDate()).isEqualTo(LocalDate.of(2027, 5, 20));
        assertThat(h.productId()).isEqualTo(c.productId());
        assertThat(h.importerId()).isEqualTo(c.importerId());
        assertThat(h.destinationCountry()).isEqualTo("US");
    }

    @Test
    void parseDaIaLimitaConfiancaEExigeCampos() {
        var p = CertEnrichmentService.parse("```json\n{\"suggestions\":[{\"action\":\"Anexar o arquivo\","
                + "\"reason\":\"sem arquivo\",\"norm\":\"\",\"confidence\":150,\"impact\":\"x\"}],"
                + "\"executiveSummary\":\"ok\"}\n```", true);
        assertThat(p.suggestions()).hasSize(1);
        assertThat(p.suggestions().get(0).confidence()).isEqualTo(100);
        assertThat(p.suggestions().get(0).impact()).isEqualTo("MEDIUM");
        assertThatThrownBy(() -> CertEnrichmentService.parse("{}", true)).isInstanceOf(DueException.class);
        assertThatThrownBy(() -> CertEnrichmentService.parse("texto", true)).isInstanceOf(DueException.class);
    }

    @Test
    void promptRestringeNormasAEntrada() {
        assertThat(CertEnrichmentService.prompt("{}")).contains("NUNCA invente").contains("\"fonte\"");
    }
}