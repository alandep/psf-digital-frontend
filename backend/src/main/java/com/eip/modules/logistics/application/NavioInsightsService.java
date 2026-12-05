package com.eip.modules.logistics.application;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsAiService.Insight;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.application.NavioApplicationService.Detalhe;
import com.eip.modules.logistics.application.NavioApplicationService.NavioAvaliado;
import com.eip.modules.logistics.domain.port.out.NavioPort.NavioLinha;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Resumo de IA do navio (Requisito 3.13). A IA so redige texto a partir de indicadores ja calculados pelo
 * Motor_Indicadores; falha ou franquia esgotada nunca derruba a tela (o motivo volta em {@code aviso}).
 */
@Service
public class NavioInsightsService {

    private static final Logger LOG = LoggerFactory.getLogger(NavioInsightsService.class);
    private static final String SEM_DADOS = "Sem dados";

    private final NavioApplicationService navios;
    private final LogisticsAiService ai;

    public NavioInsightsService(NavioApplicationService navios, LogisticsAiService ai) {
        this.navios = navios;
        this.ai = ai;
    }

    /** Texto de IA; sem IA, {@code texto} e nulo e {@code aviso} explica o motivo. */
    public record Resultado(String texto, String modelo, String geradoEm, Boolean cache, String aviso) {
    }

    /** Ultimo texto salvo (sem chamar a IA); 404 quando o navio nao e do Tenant. */
    public Resultado ultimo(UUID id) {
        navios.detalhe(id);
        return ai.latest(org(), LogisticsInsightKind.NAVIO, id).map(NavioInsightsService::texto)
                .orElse(new Resultado(null, null, null, null, null));
    }

    /** Gera (ou le do cache por hash) o texto de IA. */
    public Resultado gerar(UUID id) {
        Detalhe d = navios.detalhe(id);
        try {
            return texto(ai.generate(org(), LogisticsInsightKind.NAVIO, id, indicadores(d)));
        } catch (RuntimeException e) {
            LOG.warn("Resumo de IA do navio {} indisponivel: {}", id, e.toString());
            return new Resultado(null, null, null, false, AiFalha.motivo(e));
        }
    }

    /** Opcional: ultimo texto salvo para embutir no detalhe. */
    public Optional<Resultado> salvo(UUID id) {
        return ai.latest(org(), LogisticsInsightKind.NAVIO, id).map(NavioInsightsService::texto);
    }

    private static Resultado texto(Insight i) {
        return new Resultado(i.summary(), i.model(), i.generatedAt() == null ? null : i.generatedAt().toString(),
                i.cached(), null);
    }

    /** Somente indicadores ja calculados vao para a IA. */
    static Map<String, Object> indicadores(Detalhe d) {
        NavioAvaliado a = d.avaliado();
        NavioLinha n = a.navio();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("navio", n.name());
        m.put("tipo", n.tipo() == null ? SEM_DADOS : n.tipo().name());
        m.put("bandeira", n.flagName() == null ? SEM_DADOS : n.flagName());
        m.put("capacidade", n.capacidade() == null ? SEM_DADOS : n.capacidade().stripTrailingZeros().toPlainString());
        m.put("unidadeCapacidade", n.unidade() == null ? SEM_DADOS : n.unidade().name());
        m.put("status", a.status().name());
        m.put("atrasoEmDias", a.diasAtraso());
        m.put("embarquesVinculados", a.embarquesVinculados());
        m.put("ultimoPortoRegistrado", a.localizacao() == null ? SEM_DADOS : a.localizacao());
        m.put("eta", a.eta() == null ? SEM_DADOS : a.eta().toString());
        m.put("etaOriginal", d.etaOriginal() == null ? SEM_DADOS : d.etaOriginal().toString());
        m.put("velocidade", SEM_DADOS);
        return m;
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
