package com.eip.modules.logistics.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsAiService.Insight;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.PortoApplicationService.PortoAvaliado;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarqueDoPortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoCadastro;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * IA & Insights do porto (docs/portos-contract.md, secoes 3 e 4). Score, alertas deterministicos e ranking
 * vem do Motor_Indicadores sobre os dados do Tenant e nao dependem da IA. O resumo executivo so e lido do
 * cache no GET e so e gerado no POST; falha de IA ou franquia esgotada vira {@code aiNotice} e o restante
 * permanece intacto.
 */
@Service
public class PortoInsightsService {

    private static final Logger LOG = LoggerFactory.getLogger(PortoInsightsService.class);

    static final String AI_NOTICE = "Resumo com IA indisponível no momento ou franquia de IA esgotada. "
            + "Score, alertas e ranking foram calculados normalmente.";
    static final double LIMITE_TAXA_ATRASO = 0.3;
    static final int MIN_HISTORICO_ALERTA_ATRASO = 5;
    static final String MOTIVO_SEM_CAPACIDADE = "Capacidade não informada no cadastro do porto";
    private static final Set<String> STATUS_ALERTA = Set.of("congestionado", "inoperante", "manutencao");

    private final PortoConsultaPort consulta;
    private final MotorIndicadoresService motor;
    private final LogisticsAiService ai;
    private final TransactionOperations tx;

    @Autowired
    public PortoInsightsService(PortoConsultaPort consulta, MotorIndicadoresService motor, LogisticsAiService ai,
            PlatformTransactionManager txManager) {
        this(consulta, motor, ai, new TransactionTemplate(txManager));
    }

    PortoInsightsService(PortoConsultaPort consulta, MotorIndicadoresService motor, LogisticsAiService ai,
            TransactionOperations tx) {
        this.consulta = consulta;
        this.motor = motor;
        this.ai = ai;
        this.tx = tx;
    }

    /** Alerta deterministico; severity: LOW, MEDIUM, HIGH ou CRITICAL. */
    public record Alerta(String severity, String message, Instant detectedAt) {
    }

    /** Linha do ranking de portos (posicao a partir de 1). */
    public record ItemRanking(
            int position, UUID portId, String portName, Indicador<Integer> logisticsScore,
            Indicador<CongestionLevel> congestionLevel) {
    }

    /** Insights do porto; resumo, modelo e data so existem com resumo gerado ou em cache. */
    public record Insights(
            UUID portId,
            Indicador<Integer> logisticsScore,
            List<Alerta> alerts,
            List<ItemRanking> portRanking,
            String executiveSummary,
            String aiNotice,
            String model,
            Instant generatedAt,
            boolean cached) {
    }

    /** Parte deterministica; {@code contexto} e a entrada entregue a IA. */
    private record Base(UUID portId, Indicador<Integer> score, List<Alerta> alertas, List<ItemRanking> ranking,
            Map<String, Object> contexto) {
    }

    /** GET: score, alertas, ranking e resumo somente se ja estiver em cache. */
    public Insights consultar(UUID id) {
        UUID org = org();
        Base base = tx.execute(status -> base(org, id, LocalDate.now(), Instant.now()));
        Optional<Insight> cache = Optional.empty();
        try {
            cache = ai.latest(org, LogisticsInsightKind.PORTO, id);
        } catch (RuntimeException ex) {
            LOG.warn("PORTO_INSIGHT_CACHE_READ_FAILED org={} cause={}", org, ex.getClass().getSimpleName());
        }
        return com(base, cache.orElse(null), null);
    }

    /** POST: gera (ou reaproveita pelo hash) o resumo; falha de IA fica em {@code aiNotice}. */
    public Insights gerar(UUID id) {
        UUID org = org();
        Base base = tx.execute(status -> base(org, id, LocalDate.now(), Instant.now()));
        try {
            return com(base, ai.generate(org, LogisticsInsightKind.PORTO, id, base.contexto()), null);
        } catch (RuntimeException ex) {
            LOG.warn("PORTO_INSIGHT_AI_FAILED org={} port={} cause={}", org, id, ex.getClass().getSimpleName());
            return com(base, null, AI_NOTICE);
        }
    }

    private static Insights com(Base b, Insight in, String aviso) {
        if (in == null) {
            return new Insights(b.portId(), b.score(), b.alertas(), b.ranking(), null, aviso, null, null, false);
        }
        return new Insights(b.portId(), b.score(), b.alertas(), b.ranking(), in.summary(), null, in.model(),
                in.generatedAt() == null ? null : in.generatedAt().toInstant(), in.cached());
    }

    // ------------------------------------------------------------------ calculo

    private Base base(UUID org, UUID id, LocalDate hoje, Instant agora) {
        PortoCadastro cadastro = consulta.cadastro(org, id).orElseThrow(
                () -> LogisticsException.notFound("PORTO_NOT_FOUND", "Porto não encontrado"));
        List<PortoAvaliado> avaliados = PortoApplicationService.avaliar(
                consulta.portos(org), consulta.embarquesComPorto(org), motor, hoje);
        List<ItemRanking> ranking = ranking(avaliados);
        PortoAvaliado avaliado = avaliados.stream().filter(a -> a.linha().id().equals(id)).findFirst()
                .orElseThrow(() -> LogisticsException.notFound("PORTO_NOT_FOUND", "Porto não encontrado"));
        List<Alerta> alertas = alertas(cadastro.linha(), avaliado.congestionLevel(),
                consulta.embarquesDoPorto(org, id), motor, hoje, agora);
        return new Base(id, avaliado.logisticsScore(), alertas, ranking,
                contexto(cadastro.linha(), avaliado, alertas, ranking));
    }

    /** Ranking: score decrescente, Sem_Dados por ultimo, depois nome e id ascendentes. */
    static List<ItemRanking> ranking(List<PortoAvaliado> avaliados) {
        List<PortoAvaliado> ordenados = new ArrayList<>(avaliados);
        ordenados.sort(Comparator
                .comparing((PortoAvaliado a) -> a.logisticsScore().valor(),
                        Comparator.nullsLast(Comparator.<Integer>reverseOrder()))
                .thenComparing(a -> a.linha().name(), Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(a -> a.linha().id().toString()));
        List<ItemRanking> out = new ArrayList<>();
        int pos = 1;
        for (PortoAvaliado a : ordenados) {
            out.add(new ItemRanking(pos++, a.linha().id(), a.linha().name(), a.logisticsScore(),
                    a.congestionLevel()));
        }
        return List.copyOf(out);
    }

    /**
     * Alertas da secao 4 do contrato: congestionamento HIGH/CRITICAL, status operacional
     * CONGESTIONADO/INOPERANTE/MANUTENCAO, taxa de atraso &gt;= 0,3 com ao menos 5 embarques historicos e
     * cadastro sem capacidade.
     */
    static List<Alerta> alertas(PortoLinha p, Indicador<CongestionLevel> congestionamento,
            List<EmbarqueDoPortoLinha> embarques, MotorIndicadoresService motor, LocalDate hoje, Instant agora) {
        List<Alerta> out = new ArrayList<>();
        CongestionLevel nivel = congestionamento == null ? null : congestionamento.valor();
        if (nivel == CongestionLevel.CRITICAL) {
            out.add(new Alerta("CRITICAL", "Congestionamento crítico no porto", agora));
        } else if (nivel == CongestionLevel.HIGH) {
            out.add(new Alerta("HIGH", "Congestionamento alto no porto", agora));
        }
        String status = PortoApplicationService.normalizar(p.operationalStatus());
        if (status != null && STATUS_ALERTA.contains(status)) {
            out.add(new Alerta("HIGH", "Status operacional do porto: " + p.operationalStatus().trim(), agora));
        }
        int historicos = 0;
        int atrasados = 0;
        for (EmbarqueDoPortoLinha e : embarques) {
            if (e.status() != ShipmentStatus.ENTREGUE) {
                continue;
            }
            historicos++;
            if (motor.calcularDiasAtraso(e.eta(), e.ata(), hoje) > 0) {
                atrasados++;
            }
        }
        if (historicos >= MIN_HISTORICO_ALERTA_ATRASO && atrasados / (double) historicos >= LIMITE_TAXA_ATRASO) {
            out.add(new Alerta("MEDIUM", "Taxa de atraso elevada nos embarques entregues do porto", agora));
        }
        if (p.dailyThroughput() == null || p.dailyThroughput() <= 0) {
            out.add(new Alerta("LOW", MOTIVO_SEM_CAPACIDADE, agora));
        }
        return List.copyOf(out);
    }

    /** Entrada da IA: so valores ja calculados. */
    private static Map<String, Object> contexto(PortoLinha p, PortoAvaliado a, List<Alerta> alertas,
            List<ItemRanking> ranking) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("porto", p.name());
        m.put("unLocode", p.unLocode());
        m.put("pais", p.country());
        m.put("statusOperacional", p.operationalStatus());
        m.put("scoreLogistico", a.logisticsScore().semDados() ? "Sem dados" : a.logisticsScore().valor());
        m.put("congestionamento", a.congestionLevel().semDados() ? "Sem dados" : a.congestionLevel().valor().name());
        m.put("alertas", alertas.stream().map(Alerta::message).toList());
        int posicao = 0;
        for (ItemRanking r : ranking) {
            if (r.portId().equals(p.id())) {
                posicao = r.position();
            }
        }
        m.put("posicaoNoRanking", posicao);
        m.put("totalPortosNoRanking", ranking.size());
        return m;
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
