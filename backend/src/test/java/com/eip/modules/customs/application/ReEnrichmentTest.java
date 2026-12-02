package com.eip.modules.customs.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.eip.modules.customs.application.ReImportParser.ParsedRe;
import com.eip.modules.customs.application.ReImportParser.Result;
import com.eip.modules.customs.domain.model.ReModel.Divergence;
import com.eip.modules.customs.domain.model.ReModel.Evaluation;
import com.eip.modules.customs.domain.model.ReStatus;

/** Importacao (CSV/JSON/OCR), prontidao para conversao e parse da IA do RE. */
class ReEnrichmentTest {

    private static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void csvComBomEPontoEVirgulaAgrupaItensPorNumero() {
        String csv = "\uFEFF" + ReImportParser.CSV_HEADER + "\n"
                + "RE1;2024-03-15;Exp;11.222.333/0001-81;Cli;DE;FOB;Santos;MARITIMO;Venda;USD;Soja;12019000;10;TON;4200;10000;10100;L1\n"
                + "RE1;2024-03-15;Exp;11.222.333/0001-81;Cli;DE;FOB;Santos;MARITIMO;Venda;USD;Milho;10059010;5;TON;900;5000;5050;L2\n"
                + "RE2;2024-04-01;Exp;11.222.333/0001-81;Cli2;CN;CFR;Paranagua;MARITIMO;Venda;USD;Cafe;09011110;1;TON;3000;1000;1010;L3\n";
        Result r = ReImportParser.parseCsv(utf8(csv));
        assertThat(r.errors()).isEmpty();
        assertThat(r.res()).hasSize(2);
        ParsedRe first = r.res().stream().filter(p -> "RE1".equals(p.header().reNumber())).findFirst().orElseThrow();
        assertThat(first.items()).hasSize(2);
    }

    @Test
    void csvComVirgulaEAspasFunciona() {
        String header = ReImportParser.CSV_HEADER.replace(';', ',');
        String csv = header + "\n"
                + "RE9,2024-03-15,\"Exportadora, Ltda\",11.222.333/0001-81,Cli,DE,FOB,Santos,MARITIMO,Venda,USD,Soja,12019000,10,TON,4200,10000,10100,L1\n";
        Result r = ReImportParser.parseCsv(utf8(csv));
        assertThat(r.errors()).isEmpty();
        assertThat(r.res().get(0).header().exporterName()).isEqualTo("Exportadora, Ltda");
    }

    @Test
    void csvComNumeroInvalidoGeraErroDaLinha() {
        String csv = ReImportParser.CSV_HEADER + "\n"
                + "RE1;2024-03-15;Exp;11.222.333/0001-81;Cli;DE;FOB;Santos;MARITIMO;Venda;USD;Soja;12019000;abc;TON;4200;10000;10100;L1\n";
        Result r = ReImportParser.parseCsv(utf8(csv));
        assertThat(r.errors()).isNotEmpty();
        assertThat(r.errors().get(0).linha()).isEqualTo(2);
    }

    @Test
    void ocrComCamposAusentesMantemNulosESomaItens() {
        ParsedRe p = ReImportParser.fromOcr(Map.of("reNumber", "RE7", "lines", List.of(
                Map.of("productName", "Soja", "ncm", "12019000", "quantity", 10, "value", 100),
                Map.of("productName", "Milho", "ncm", "10059010", "quantity", 5, "value", 50))));
        assertThat(p.header().reNumber()).isEqualTo("RE7");
        assertThat(p.header().clientName()).isNull();
        assertThat(p.header().totalValue()).isEqualByComparingTo(new BigDecimal("150"));
        assertThat(p.items()).hasSize(2);
    }

    @Test
    void prontidaoSegueRegrasDeterministicas() {
        Divergence high = new Divergence("cnpj", "x", "y", "HIGH", "corrigir", 100);
        Divergence low = new Divergence("razao", "x", "y", "LOW", "ok", 100);
        assertThat(ReEnrichmentService.readiness(new Evaluation(List.of(high), 95, 50, ReStatus.DIVERGENTE)))
                .isEqualTo("NOT_READY");
        assertThat(ReEnrichmentService.readiness(new Evaluation(List.of(low), 85, 90, ReStatus.VALIDADO)))
                .isEqualTo("READY");
        assertThat(ReEnrichmentService.readiness(new Evaluation(List.of(), 60, 100, ReStatus.VALIDADO)))
                .isEqualTo("NEEDS_REVIEW");
    }

    @Test
    void respostaDaIaComCercasEhAceitaEInvalidaFalha() {
        String raw = "```json\n{\"bottlenecks\":[],\"suggestions\":[{\"field\":\"NCM\",\"suggestion\":\"Revisar\","
                + "\"reason\":\"r\",\"source\":\"dados do RE\",\"confidence\":140}],\"executiveSummary\":\"ok\"}\n```";
        DueAiSupport.Parsed p = DueAiSupport.parseInsight(raw);
        assertThat(p.suggestions()).hasSize(1);
        assertThat(p.suggestions().get(0).confidence()).isEqualTo(100);
        assertThatThrownBy(() -> DueAiSupport.parseInsight("não é json")).isInstanceOf(RuntimeException.class);
    }

    @Test
    void promptProibeInventarDados() {
        assertThat(ReEnrichmentService.prompt("{}")).contains("NUNCA invente").contains("SOMENTE com um objeto JSON");
    }
}