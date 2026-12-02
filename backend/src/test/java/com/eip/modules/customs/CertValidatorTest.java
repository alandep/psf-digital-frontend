package com.eip.modules.customs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Check;
import com.eip.modules.customs.domain.model.CertModel.Evaluation;
import com.eip.modules.customs.domain.model.CertModel.ReferenceData;
import com.eip.modules.customs.domain.model.CertStatus;
import com.eip.modules.customs.domain.model.CertTipo;
import com.eip.modules.customs.domain.model.CertValidator;
import com.eip.modules.customs.domain.model.DueException;

class CertValidatorTest {

    private static final LocalDate TODAY = LocalDate.of(2025, 6, 15);
    private static final ReferenceData ALL_OK = new ReferenceData(true, true, true, true, List.of());

    private static Cert cert(CertStatus status, LocalDate issue, LocalDate expiry, boolean linked) {
        UUID link = linked ? UUID.randomUUID() : null;
        return new Cert(UUID.randomUUID(), UUID.randomUUID(), "CERT-2025-00001", CertTipo.FITOSSANITARIO, status,
                UUID.randomUUID(), "Café", "09011110", "US", "Exportadora", UUID.randomUUID(), "Importer Inc",
                "MAPA", issue, expiry, link, null, "L1", null, null, null, null, null, null, null, 0L, null, null);
    }

    private static Check check(Evaluation ev, String name) {
        return ev.checks().stream().filter(c -> c.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("certificado completo e valido tem score 100 e risco LOW")
    void perfect() {
        Evaluation ev = CertValidator.evaluate(
                cert(CertStatus.VALIDO, TODAY.minusDays(10), TODAY.plusDays(200), true), ALL_OK, TODAY);
        assertEquals(100, ev.score());
        assertEquals("LOW", ev.risk());
    }

    @Test
    @DisplayName("vencido reprova a checagem CRITICAL e o risco e HIGH")
    void expired() {
        Cert c = cert(CertStatus.VALIDO, TODAY.minusDays(400), TODAY.minusDays(1), true);
        Evaluation ev = CertValidator.evaluate(c, ALL_OK, TODAY);
        assertEquals("fail", check(ev, "Certificado não vencido").status());
        assertEquals("HIGH", ev.risk());
        assertEquals(CertStatus.VENCIDO, c.effectiveStatus(TODAY));
    }

    @Test
    @DisplayName("emissao posterior a validade reprova checagem CRITICAL")
    void issueAfterExpiry() {
        Evaluation ev = CertValidator.evaluate(
                cert(CertStatus.PENDENTE, TODAY.plusDays(5), TODAY.plusDays(1), true), ALL_OK, TODAY);
        assertEquals("fail", check(ev, "Datas de emissão e validade").status());
        assertEquals("HIGH", ev.risk());
    }

    @Test
    @DisplayName("vence em 30 dias gera warning e nao reprova")
    void expiringSoon() {
        Evaluation ev = CertValidator.evaluate(
                cert(CertStatus.VALIDO, TODAY.minusDays(100), TODAY.plusDays(30), true), ALL_OK, TODAY);
        assertEquals("warning", check(ev, "Vencimento próximo").status());
        assertEquals("LOW", ev.risk());
        assertTrue(ev.score() < 100);
    }

    @Test
    @DisplayName("falha HIGH (exigencia obrigatoria faltando) da risco MEDIUM")
    void missingMandatory() {
        ReferenceData ref = new ReferenceData(true, true, true, true, List.of("Sanitário (CSI)"));
        Evaluation ev = CertValidator.evaluate(
                cert(CertStatus.VALIDO, TODAY.minusDays(10), TODAY.plusDays(200), true), ref, TODAY);
        assertEquals("fail", check(ev, "Exigências obrigatórias").status());
        assertEquals("MEDIUM", ev.risk());
    }

    @Test
    @DisplayName("sem vinculo: exigencias viram warning e vinculo reprova LOW")
    void unlinked() {
        Evaluation ev = CertValidator.evaluate(
                cert(CertStatus.VALIDO, TODAY.minusDays(10), TODAY.plusDays(200), false), ALL_OK, TODAY);
        assertEquals("warning", check(ev, "Exigências obrigatórias").status());
        assertEquals("fail", check(ev, "Vínculo com a operação").status());
    }

    @Test
    @DisplayName("EMITIDO sem arquivo anexado reprova HIGH")
    void missingFile() {
        ReferenceData ref = new ReferenceData(true, true, true, false, List.of());
        Evaluation ev = CertValidator.evaluate(
                cert(CertStatus.EMITIDO, TODAY.minusDays(1), TODAY.plusDays(100), true), ref, TODAY);
        assertEquals("fail", check(ev, "Arquivo anexado").status());
        assertEquals("MEDIUM", ev.risk());
    }

    @Test
    @DisplayName("risco: score abaixo de 70 e MEDIUM; sem falhas graves e LOW")
    void riskRules() {
        assertEquals("HIGH", CertValidator.risk(100, true, false));
        assertEquals("MEDIUM", CertValidator.risk(100, false, true));
        assertEquals("MEDIUM", CertValidator.risk(69, false, false));
        assertEquals("LOW", CertValidator.risk(70, false, false));
    }

    @Test
    @DisplayName("VENCIDO so se calcula para EMITIDO/VALIDO/VINCULADO")
    void computedExpiry() {
        LocalDate past = TODAY.minusDays(1);
        assertEquals(CertStatus.VENCIDO, CertStatus.effective(CertStatus.EMITIDO, past, TODAY));
        assertEquals(CertStatus.VENCIDO, CertStatus.effective(CertStatus.VINCULADO, past, TODAY));
        assertEquals(CertStatus.PENDENTE, CertStatus.effective(CertStatus.PENDENTE, past, TODAY));
        assertEquals(CertStatus.ARQUIVADO, CertStatus.effective(CertStatus.ARQUIVADO, past, TODAY));
        assertEquals(CertStatus.VALIDO, CertStatus.effective(CertStatus.VALIDO, TODAY, TODAY));
    }

    @Test
    @DisplayName("transicoes: fluxo linear, ARQUIVADO de qualquer status, VENCIDO nunca")
    void transitions() {
        assertTrue(CertStatus.canTransition(CertStatus.SOLICITADO, CertStatus.PENDENTE));
        assertTrue(CertStatus.canTransition(CertStatus.PENDENTE, CertStatus.EMITIDO));
        assertTrue(CertStatus.canTransition(CertStatus.EMITIDO, CertStatus.VALIDO));
        assertTrue(CertStatus.canTransition(CertStatus.VALIDO, CertStatus.VINCULADO));
        assertTrue(CertStatus.canTransition(CertStatus.SOLICITADO, CertStatus.ARQUIVADO));
        assertFalse(CertStatus.canTransition(CertStatus.SOLICITADO, CertStatus.EMITIDO));
        assertFalse(CertStatus.canTransition(CertStatus.VALIDO, CertStatus.PENDENTE));
        assertFalse(CertStatus.canTransition(CertStatus.ARQUIVADO, CertStatus.PENDENTE));
        assertFalse(CertStatus.canTransition(CertStatus.VALIDO, CertStatus.VENCIDO));
    }

    @Test
    @DisplayName("renovacao: vencido ou vencendo em 30 dias; nao para validade distante ou pendente")
    void renewal() {
        assertTrue(CertValidator.renewable(cert(CertStatus.VALIDO, TODAY.minusDays(300), TODAY.minusDays(2), true), TODAY));
        assertTrue(CertValidator.renewable(cert(CertStatus.VALIDO, TODAY.minusDays(300), TODAY.plusDays(30), true), TODAY));
        assertFalse(CertValidator.renewable(cert(CertStatus.VALIDO, TODAY.minusDays(30), TODAY.plusDays(31), true), TODAY));
        assertFalse(CertValidator.renewable(cert(CertStatus.PENDENTE, null, TODAY.plusDays(5), true), TODAY));
    }

    @Test
    @DisplayName("orgao emissor compativel com o tipo; Outro sempre aceito")
    void authority() {
        assertTrue(CertTipo.FITOSSANITARIO.compatibleWith("MAPA"));
        assertTrue(CertTipo.HALAL.compatibleWith("Outro"));
        assertFalse(CertTipo.HALAL.compatibleWith("MAPA"));
        assertFalse(CertTipo.ORIGEM.compatibleWith(null));
        assertThrows(DueException.class, () -> CertTipo.parse("INEXISTENTE"));
    }
}
