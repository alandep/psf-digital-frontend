package com.eip.modules.logistics.application;

import java.time.OffsetDateTime;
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
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Alerta;
import com.eip.modules.logistics.application.EmbarqueIaService.Painel;
import com.eip.modules.logistics.application.EmbarqueIaService.Previsao;
import com.eip.platform.error.DomainException;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Resumo executivo por IA do embarque (docs/embarques-contract.md secao 8.7). So reescreve os
 * indicadores ja calculados. Falha da IA (indisponivel, franquia esgotada) nunca vira erro: o
 * aviso vai em {@code aiNotice} e score, alertas e indicadores seguem no resultado. O uso e
 * medido (ledger) pelo AnalyzeUseCase dentro do {@link LogisticsAiService}. Sem transacao propria:
 * o painel e lido em transacao curta e o cache de insights abre a sua.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueIaResumoService {

    private static final Logger LOG = LoggerFactory.getLogger(EmbarqueIaResumoService.class);

    static final String MSG_IA_INDISPONIVEL = "IA indispon\u00edvel no momento. Os indicadores calculados continuam dispon\u00edveis.";
    static final String CODIGO_FRANQUIA = "AI_QUOTA_EXCEEDED";

    private final EmbarqueIaService indicadores;
    private final LogisticsAiService ai;

    /** Resumo (ou aviso) com os indicadores deterministicos. */
    public record Resultado(
            String summary,
            List<String> suggestions,
            String model,
            OffsetDateTime generatedAt,
            Boolean cached,
            String aiNotice,
            Painel painel) {
    }

    public Resultado resumir(UUID id) {
        Painel painel = indicadores.painel(id);
        UUID org = OrganizationContextHolder.current().organizationId().value();
        try {
            Insight in = ai.generate(org, LogisticsInsightKind.EMBARQUE, id, mapa(painel));
            return new Resultado(in.summary(), in.suggestions(), in.model(), in.generatedAt(), in.cached(), null,
                    painel);
        } catch (RuntimeException ex) {
            String aviso = aviso(ex);
            LOG.warn("Resumo de IA do embarque {} indisponivel: {}", id, ex.toString());
            return new Resultado(null, List.of(), null, null, null, aviso, painel);
        }
    }

    static String aviso(RuntimeException ex) {
        if (ex instanceof DomainException de && CODIGO_FRANQUIA.equals(de.getCode())
                && de.getMessage() != null && !de.getMessage().isBlank()) {
            return de.getMessage();
        }
        return MSG_IA_INDISPONIVEL;
    }

    /** Somente valores ja calculados, sem nulos (a IA nao pode inventar o que nao consta). */
    static Map<String, Object> mapa(Painel p) {
        Previsao v = p.previsao();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("delayRiskScore", v.delayRiskScore());
        m.put("delayDays", p.delayDays());
        m.put("trackingStatus", p.trackingStatus());
        m.put("alertas", p.alertas().stream().map(Alerta::tipo).toList());
        m.put("tamanhoAmostra", v.tamanhoAmostra());
        m.put("semDados", v.semDados());
        put(m, "motivo", v.motivo());
        put(m, "sugestaoRota", v.sugestaoRota());
        put(m, "portoSugerido", v.portoSugerido());
        put(m, "etaPredito", v.etaPredito() == null ? null : v.etaPredito().toString());
        put(m, "economiaEstimadaBrl", v.economiaEstimada() == null ? null : v.economiaEstimada().toPlainString());
        put(m, "melhorTransportadora", v.melhorTransportadora());
        return m;
    }

    private static void put(Map<String, Object> m, String chave, Object valor) {
        if (valor != null) {
            m.put(chave, valor);
        }
    }
}
