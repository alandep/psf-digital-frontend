package com.eip.modules.round5;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Test;

import com.eip.modules.bi.application.Rodada5BiTestAccess;
import com.eip.modules.bi.domain.CatalogoExplorer.Agregacao;
import com.eip.modules.bi.domain.CatalogoExplorer.Consulta;
import com.eip.modules.bi.domain.port.out.RelatorioExportacoesPort.Linha;
import com.eip.modules.conhecimento.application.ConhecimentoTestAccess;
import com.eip.modules.conhecimento.domain.ConhecimentoPort.Artigo;
import com.eip.modules.marketplace.application.MarketplaceTestAccess;
import com.eip.modules.marketplace.domain.CatalogoConectores;
import com.eip.modules.marketplace.domain.MarketplacePort.StatusIntegracao;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.reporting.ArquivoTabela;

/** Regras puras da rodada 5: Data Explorer, Relatorio de Exportacoes, Marketplace, Conhecimento e planilha xlsx. */
class Rodada5RegrasTest {

    @Test
    void planejadorLocalDoDataExplorer() {
        Consulta c = Rodada5BiTestAccess.local("Top 10 destinos por valor exportado");
        assertThat(c.dataset()).isEqualTo("EXPORTACOES");
        assertThat(c.dimensao()).isEqualTo("PAIS_DESTINO");
        assertThat(c.agregacao()).isEqualTo(Agregacao.SOMA);
        assertThat(c.limite()).isEqualTo(10);
        Consulta e = Rodada5BiTestAccess.local("quantidade de embarques por armador");
        assertThat(e.dataset()).isEqualTo("EMBARQUES");
        assertThat(e.dimensao()).isEqualTo("ARMADOR");
        assertThat(e.agregacao()).isEqualTo(Agregacao.CONTAGEM);
        Consulta f = Rodada5BiTestAccess.local("recebimentos por moeda");
        assertThat(f.filtroValor()).isEqualTo("RECEBIMENTO");
    }

    @Test
    void validacaoRejeitaConsultaForaDoCatalogo() {
        assertThatThrownBy(() -> Rodada5BiTestAccess.validar(new Consulta("EXPORTACOES", "DROP", Agregacao.SOMA, "VALOR", null, null,
                null, null, 10))).isInstanceOf(CamposInvalidosException.class);
        Consulta ok = Rodada5BiTestAccess.validar(new Consulta("EXPORTACOES", "CLIENTE", Agregacao.CONTAGEM, "VALOR", null, null,
                null, null, 999));
        assertThat(ok.campo()).isNull();
        assertThat(ok.limite()).isEqualTo(200);
    }

    private static Linha linha(String statusExp, String statusEmb, boolean embarcada, String valor, String custo, String qtd, String un) {
        return new Linha(UUID.randomUUID(), "EXP-1", null, "Cliente", "CN", "China", null, "Soja", qtd == null ? null : new BigDecimal(qtd),
                un, valor == null ? null : new BigDecimal(valor), custo == null ? null : new BigDecimal(custo), "USD", "FOB", "Santos",
                null, statusExp, statusEmb, embarcada, null, Instant.now());
    }

    @Test
    void statusMargemEVolumeDoRelatorio() {
        var i = Rodada5BiTestAccess.item(linha("CONFIRMADA", "EM_TRANSITO", true, "1000", "800", "50000", "kg"));
        assertThat(i.status()).isEqualTo("EM_TRANSITO");
        assertThat(i.margemPct()).isEqualByComparingTo("20.0");
        assertThat(i.toneladas()).isEqualByComparingTo("50");
        assertThat(Rodada5BiTestAccess.item(linha("RASCUNHO", null, false, null, null, "10", "UN")).status()).isEqualTo("RASCUNHO");
        assertThat(Rodada5BiTestAccess.item(linha("CONFIRMADA", null, false, "10", null, "10", "UN")).toneladas()).isNull();
        assertThat(Rodada5BiTestAccess.item(linha("CONFIRMADA", null, true, "10", null, null, null)).status()).isEqualTo("EMBARCADO");
    }

    @Test
    void estadoDosConectores() {
        var sis = CatalogoConectores.porCodigo("SISCOMEX").orElseThrow();
        assertThat(MarketplaceTestAccess.estado(sis, Map.of())).isEqualTo("CONFIGURAR");
        assertThat(MarketplaceTestAccess.estado(sis, Map.of("SISCOMEX", new StatusIntegracao("SISCOMEX", true, "CONNECTED", null, null))))
                .isEqualTo("ATIVO");
        assertThat(MarketplaceTestAccess.estado(sis, Map.of("SISCOMEX",
                new StatusIntegracao("SISCOMEX", true, "INVALID_CREDENTIALS", null, "x")))).isEqualTo("ERRO");
        var mapa = CatalogoConectores.porCodigo("MAPA").orElseThrow();
        assertThat(MarketplaceTestAccess.estado(mapa, Map.of("SISCOMEX", new StatusIntegracao("SISCOMEX", true, "CONNECTED", null, null))))
                .isEqualTo("ATIVO");
        assertThat(MarketplaceTestAccess.estado(CatalogoConectores.porCodigo("SAP_B1").orElseThrow(), Map.of())).isEqualTo("EM_BREVE");
        assertThat(MarketplaceTestAccess.estado(CatalogoConectores.porCodigo("GCP_VERTEX_AI").orElseThrow(), Map.of())).isEqualTo("ATIVO");
        Set<String> codigos = new HashSet<>();
        CatalogoConectores.CONECTORES.forEach(c -> assertThat(codigos.add(c.codigo())).isTrue());
    }

    @Test
    void relevanciaDaBusca() {
        Artigo a = new Artigo(UUID.randomUUID(), true, "FAQ", "Perguntas frequentes sobre DU-E", "Declara\u00e7\u00e3o \u00danica",
                "Registro da DU-E no Portal \u00danico", "BASICO", "x", "DU-E,Siscomex", null, null, "MANUAL", 0, Instant.now());
        List<String> termos = ConhecimentoTestAccess.termos("Quando registrar a DU-E?");
        assertThat(termos).contains("du-e", "quando", "registrar");
        assertThat(ConhecimentoTestAccess.relevancia(a, termos)).isGreaterThan(5);
        assertThat(ConhecimentoTestAccess.relevancia(a, ConhecimentoTestAccess.termos("hedge cambial"))).isZero();
    }

    @Test
    void planilhaXlsxValida() throws Exception {
        byte[] b = ArquivoTabela.xlsx("t", "Aba", List.of("A", "B"), List.of(List.of("x<&>", "12.5"))).getBody();
        Set<String> nomes = new HashSet<>();
        String sheet = null;
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(b))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                nomes.add(e.getName());
                if (e.getName().equals("xl/worksheets/sheet1.xml")) {
                    sheet = new String(z.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
        }
        assertThat(nomes).contains("[Content_Types].xml", "xl/workbook.xml", "xl/styles.xml");
        assertThat(sheet).contains("x&lt;&amp;&gt;").contains("<v>12.5</v>");
    }
}
