package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsAiService.Insight;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Alerta;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Desempenho;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Detalhe;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * "IA &amp; Insights" tab of the carrier (docs/transportadoras-contract.md, sections 4 and 5). Score and
 * alerts are the deterministic ones of {@link TransportadoraApplicationService#detalhe}; the AI only
 * writes text about them. An AI failure is reported in {@code unavailableReason} and never removes
 * score or alerts. The AI call runs outside any transaction.
 */
@Service
public class TransportadoraInsightsService {

    private static final Logger LOG = LoggerFactory.getLogger(TransportadoraInsightsService.class);
    private static final String SEM_DADOS = "Sem dados";

    private final TransportadoraApplicationService transportadoras;
    private final LogisticsAiService ai;

    public TransportadoraInsightsService(TransportadoraApplicationService transportadoras, LogisticsAiService ai) {
        this.transportadoras = transportadoras;
        this.ai = ai;
    }

    /** AI text block; with no AI, {@code resumo} is null, {@code sugestoes} is empty and {@code motivo} says why. */
    public record TextoIa(String resumo, List<String> sugestoes, String modelo, Instant geradoEm, boolean cache,
            String motivoIndisponivel) {
    }

    /** Deterministic score and alerts plus the optional AI text. */
    public record Insights(Indicador<Integer> score, List<Alerta> alertas, TextoIa ia) {
    }

    /** Last cached AI text, or {@code ia = null}; 404 when the carrier is not in the Tenant. */
    public Insights ultimo(UUID id) {
        Detalhe d = transportadoras.detalhe(id);
        UUID org = OrganizationContextHolder.current().organizationId().value();
        TextoIa ia = ai.latest(org, LogisticsInsightKind.TRANSPORTADORA, id).map(i -> texto(i)).orElse(null);
        return new Insights(d.score(), d.alertas(), ia);
    }

    /** Generates (or reads from the hash cache) the AI text; an AI failure is captured. */
    public Insights gerar(UUID id) {
        Detalhe d = transportadoras.detalhe(id);
        UUID org = OrganizationContextHolder.current().organizationId().value();
        TextoIa ia;
        try {
            ia = texto(ai.generate(org, LogisticsInsightKind.TRANSPORTADORA, id, indicadores(d)));
        } catch (RuntimeException e) {
            LOG.warn("Insights da transportadora {} sem IA: {}", id, e.toString());
            ia = new TextoIa(null, List.of(), null, null, false, AiFalha.motivo(e));
        }
        return new Insights(d.score(), d.alertas(), ia);
    }

    private static TextoIa texto(Insight i) {
        return new TextoIa(i.summary(), i.suggestions(), i.model(),
                i.generatedAt() == null ? null : i.generatedAt().toInstant(), i.cached(), null);
    }

    /** Only already calculated indicators go to the AI. */
    static Map<String, Object> indicadores(Detalhe d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("transportadora", d.cadastro().razaoSocial());
        m.put("status", d.cadastro().status());
        m.put("modalPrincipal", d.cadastro().modalPrincipal());
        m.put("score", valor(d.score()));
        Desempenho p = d.desempenho();
        m.put("sla", valor(p.sla()));
        m.put("pontualidade", valor(p.pontualidade()));
        m.put("tempoMedioEntregaDias", valor(p.tempoMedioEntregaDias()));
        m.put("custoPorTonelada", valor(p.custoPorTonelada()));
        m.put("totalEntregas", p.totalEntregas());
        List<Map<String, Object>> alertas = new ArrayList<>();
        for (Alerta a : d.alertas()) {
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("severidade", a.severidade());
            l.put("codigo", a.codigo());
            l.put("mensagem", a.mensagem());
            alertas.add(l);
        }
        m.put("alertas", alertas);
        return m;
    }

    private static Object valor(Indicador<? extends Number> i) {
        Number v = i.valor();
        return i.semDados() || v == null ? SEM_DADOS : (v instanceof BigDecimal b ? b : v);
    }
}
