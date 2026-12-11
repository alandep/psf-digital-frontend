package com.eip.modules.export.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.export.application.ExportacaoPainelService.Contexto;
import com.eip.modules.export.application.ExportacaoPainelService.Pendencia;
import com.eip.modules.export.application.ExportacaoPainelService.Validacao;
import com.eip.modules.export.domain.port.out.ExportacaoPainelPort.Documentos;
import com.eip.modules.export.domain.port.out.ExportacaoPainelPort.Embarque;
import com.eip.modules.export.domain.port.out.ExportacaoPainelPort.Exigencia;
import com.eip.modules.export.domain.port.out.ExportacaoPainelPort.Item;
import com.eip.modules.export.domain.port.out.ExportacaoPainelPort.Linha;

/** Regras puras do painel de exportacoes: etapa, status Siscomex (DU-E), pendencias e certificados exigidos. */
class ExportacaoPainelServiceTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 6, 10);
    private static final UUID ID = UUID.randomUUID();
    private static final UUID CLI = UUID.randomUUID();
    private static final UUID PROD = UUID.randomUUID();
    private static final List<Exigencia> FITO = List.of(new Exigencia("*", "12", "FITOSSANITARIO", "MAPA"));

    private static Linha linha(String status, boolean embarcada, BigDecimal custo) {
        OffsetDateTime criada = HOJE.minusDays(3).atStartOfDay().atOffset(ZoneOffset.ofHours(-3));
        return new Linha(ID, "EXP-2026-0001", status, "China", "FOB", "USD", new BigDecimal("1000"), custo, embarcada,
                embarcada ? criada.plusDays(2) : null, criada, criada, CLI, "Shanghai Trading", "CN", "MANUAL", "{}");
    }

    private static Item soja() {
        return new Item(ID, PROD, "Soja", "Soja em graos", "1201.90.00", new BigDecimal("10"), new BigDecimal("100"), "MT");
    }

    private static Documentos docs(String dueStatus, String dueNumero, int invoices, int pls, int bls, List<String> certs) {
        return new Documentos(ID, dueStatus, dueNumero, invoices, pls, bls, certs, 0);
    }

    @Test
    void etapaSegueStatusEEmbarque() {
        assertThat(ExportacaoPainelService.etapa("RASCUNHO", false, null)).isEqualTo("Draft");
        assertThat(ExportacaoPainelService.etapa("CANCELADA", true, null)).isEqualTo("Cancelled");
        assertThat(ExportacaoPainelService.etapa("CONFIRMADA", false, null)).isEqualTo("Approved");
        assertThat(ExportacaoPainelService.etapa("CONFIRMADA", true, null)).isEqualTo("Shipped");
        Embarque entregue = new Embarque(ID, "ENTREGUE", null, null, null, null, null, null, null, null);
        assertThat(ExportacaoPainelService.etapa("CONFIRMADA", true, entregue)).isEqualTo("Completed");
    }

    @Test
    void siscomexRefleteStatusDaDue() {
        assertThat(ExportacaoPainelService.siscomex(null)).isEqualTo("Not Sent");
        assertThat(ExportacaoPainelService.siscomex("RASCUNHO")).isEqualTo("Not Sent");
        assertThat(ExportacaoPainelService.siscomex("EM_ANALISE")).isEqualTo("Processing");
        assertThat(ExportacaoPainelService.siscomex("AVERBADO")).isEqualTo("Approved");
        assertThat(ExportacaoPainelService.siscomex("REJEITADO")).isEqualTo("Rejected");
    }

    @Test
    void paisPorNomeOuIso() {
        assertThat(ExportacaoPainelService.iso2("CN")).isEqualTo("CN");
        assertThat(ExportacaoPainelService.iso2("China")).isEqualTo("CN");
        assertThat(ExportacaoPainelService.iso2("Alemanha")).isEqualTo("DE");
        assertThat(ExportacaoPainelService.iso2("")).isEmpty();
    }

    @Test
    void certificadoExigidoPorPrefixoNcm() {
        assertThat(ExportacaoPainelService.certificadosExigidos("China", List.of(soja()), FITO)).containsKey("FITOSSANITARIO");
        Item cafe = new Item(ID, PROD, "Cafe", "Cafe", "0901.11.10", BigDecimal.ONE, BigDecimal.ONE, "KG");
        assertThat(ExportacaoPainelService.certificadosExigidos("China", List.of(cafe), FITO)).isEmpty();
        List<Exigencia> soUe = List.of(new Exigencia("DE", "12", "ORIGEM", null));
        assertThat(ExportacaoPainelService.certificadosExigidos("China", List.of(soja()), soUe)).isEmpty();
        assertThat(ExportacaoPainelService.certificadosExigidos("Alemanha", List.of(soja()), soUe)).containsKey("ORIGEM");
    }

    @Test
    void rascunhoCompletoSemErros() {
        Contexto c = new Contexto(linha("RASCUNHO", false, BigDecimal.TEN), List.of(soja()), null,
                docs(null, null, 0, 0, 0, List.of()));
        Validacao v = ExportacaoPainelService.validar(c, FITO, HOJE);
        assertThat(v.valid()).isTrue();
        assertThat(v.warnings()).anyMatch(w -> w.contains("fitossanit"));
    }

    @Test
    void embarcadaSemDueEInvoiceTemPendenciasCriticas() {
        Contexto c = new Contexto(linha("CONFIRMADA", true, null), List.of(soja()), null, docs(null, null, 0, 0, 0, List.of()));
        Validacao v = ExportacaoPainelService.validar(c, FITO, HOJE);
        assertThat(v.valid()).isFalse();
        assertThat(v.pendencias()).extracting(Pendencia::codigo)
                .contains("SEM_DUE", "SEM_INVOICE", "SEM_BL", "CERT_FITOSSANITARIO", "SEM_CUSTO");
        assertThat(v.pendencias()).filteredOn(p -> p.codigo().equals("SEM_DUE")).first()
                .extracting(Pendencia::severidade).isEqualTo("critical");
        assertThat(v.risco()).isGreaterThan(50);
    }

    @Test
    void confirmadaComDocumentosOk() {
        Embarque e = new Embarque(ID, "PLANEJADO", HOJE.plusDays(5), HOJE.plusDays(30), HOJE.plusDays(30), null, "Santos", "Xangai",
                null, null);
        Contexto c = new Contexto(linha("CONFIRMADA", false, BigDecimal.TEN), List.of(soja()), e,
                docs("RECEBIDO", "26BR0000001", 1, 1, 0, List.of("FITOSSANITARIO")));
        Validacao v = ExportacaoPainelService.validar(c, FITO, HOJE);
        assertThat(v.valid()).isTrue();
        assertThat(v.warnings()).isEmpty();
        assertThat(v.completude()).isEqualTo(100);
    }

    @Test
    void itemSemNcmValidoEDueRejeitada() {
        Item semNcm = new Item(ID, PROD, "X", "Produto X", "1201", BigDecimal.ONE, BigDecimal.ONE, "KG");
        Contexto c = new Contexto(linha("CONFIRMADA", false, BigDecimal.TEN), List.of(semNcm), null,
                docs("REJEITADO", "26BR1", 1, 1, 0, List.of()));
        Validacao v = ExportacaoPainelService.validar(c, List.of(), HOJE);
        assertThat(v.pendencias()).extracting(Pendencia::codigo).contains("NCM_INVALIDO", "DUE_REJEITADA");
    }

    @Test
    void atrasoDeEtaEEtdVencido() {
        Embarque e = new Embarque(ID, "PLANEJADO", HOJE.minusDays(2), HOJE.plusDays(40), HOJE.plusDays(30), null, null, null, null,
                null);
        Contexto c = new Contexto(linha("CONFIRMADA", false, BigDecimal.TEN), List.of(soja()), e,
                docs(null, null, 1, 1, 0, List.of("FITOSSANITARIO")));
        Validacao v = ExportacaoPainelService.validar(c, FITO, HOJE);
        assertThat(v.pendencias()).extracting(Pendencia::codigo).contains("ETD_VENCIDO", "ETA_ATRASO", "SEM_DUE");
    }

    @Test
    void respostaLocalResumeEtapasEPendencias() {
        String r = ExportacaoPainelService.respostaLocal(List.of(
                Map.of("ref", "EXP-1", "etapa", "Draft", "pendencias", List.of()),
                Map.of("ref", "EXP-2", "etapa", "Approved", "pendencias", List.of("DU-E ainda n\u00e3o registrada."))));
        assertThat(r).contains("2 exporta").contains("1 rascunho").contains("EXP-2: DU-E");
        assertThat(ExportacaoPainelService.respostaLocal(List.of())).contains("N\u00e3o h\u00e1");
    }
}
