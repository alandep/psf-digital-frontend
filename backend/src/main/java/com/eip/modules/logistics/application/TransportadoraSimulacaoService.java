package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.api.MotorIndicadoresService.CandidatoTransportadora;
import com.eip.modules.logistics.api.MotorIndicadoresService.CargaFrete;
import com.eip.modules.logistics.api.MotorIndicadoresService.ItemRanking;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.TransportadoraSimulacaoPort;
import com.eip.modules.logistics.domain.port.out.TransportadoraSimulacaoPort.EntregaRotaLinha;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Transport simulation (docs/transportadoras-contract.md, sections 3 and 4). The ranking, cost and
 * time come from the history of delivered shipments on the same origin, destination and modal
 * (Motor_Indicadores); the AI only writes text about the ranking already calculated and its failure
 * never removes the ranking. With no qualified carrier the answer is Sem_Dados and the AI is not
 * called. The reads run in a transaction; the AI call runs outside it, so an AI failure cannot mark
 * the read transaction for rollback.
 */
@Service
public class TransportadoraSimulacaoService {

    public static final String MOTIVO_SEM_HISTORICO = "Histórico insuficiente para simular este transporte";
    static final String MOTIVO_SEM_CUSTO = "Sem frete e quantidade em toneladas nos embarques entregues";
    static final String MOTIVO_SEM_TEMPO = "Sem entregas com ETD e ATA na rota";
    private static final String STATUS_ATIVA = "ATIVA";
    private static final Logger LOG = LoggerFactory.getLogger(TransportadoraSimulacaoService.class);

    private final TransportadoraSimulacaoPort port;
    private final MotorIndicadoresService motor;
    private final LogisticsAiService ai;
    private final TransactionOperations tx;

    public TransportadoraSimulacaoService(TransportadoraSimulacaoPort port, MotorIndicadoresService motor,
            LogisticsAiService ai, TransactionOperations tx) {
        this.port = port;
        this.motor = motor;
        this.ai = ai;
        this.tx = tx;
    }

    /** Simulation input; {@code origin}, {@code destination} and {@code product} are ids as text. */
    public record Pedido(String origin, String destination, String product, BigDecimal quantity,
            String modal, String incoterm, LocalDate desiredDate) {
    }

    /** Simulation output; the fields follow {@code TransportadoraSimulacaoResultado}. */
    public record Resultado(
            boolean semDados,
            String motivo,
            String bestCarrierId,
            String bestCarrier,
            Indicador<BigDecimal> estimatedCost,
            Indicador<BigDecimal> estimatedTime,
            LocalDate eta,
            Boolean availability,
            int sampleSize,
            List<ItemRanking> ranking,
            String aiExplanation,
            String aiUnavailableReason) {
    }

    private record Rota(UUID origem, UUID destino, String modal) {
    }

    public Resultado simular(Pedido pedido) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        return simular(org, pedido, LocalDate.now());
    }

    Resultado simular(UUID org, Pedido pedido, LocalDate hoje) {
        List<EntregaRotaLinha> entregas = tx.execute(status -> {
            Rota rota = validar(org, pedido, hoje);
            return port.entregasDaRota(org, rota.origem(), rota.destino(), rota.modal());
        });
        return calcular(org, pedido, entregas == null ? List.of() : entregas);
    }

    // ------------------------------------------------------------- validacao

    private Rota validar(UUID org, Pedido p, LocalDate hoje) {
        List<FieldIssue> erros = new ArrayList<>();
        UUID origem = portoValido(org, p.origin(), "origin", erros);
        UUID destino = portoValido(org, p.destination(), "destination", erros);
        UUID produto = uuid(p.product());
        if (produto == null || !port.produtoDoTenant(org, produto)) {
            erros.add(new FieldIssue("product", "Produto inválido"));
        }
        if (p.quantity() == null || p.quantity().signum() <= 0) {
            erros.add(new FieldIssue("quantity", "Quantidade deve ser maior que zero"));
        }
        String modal = p.modal() == null ? "" : p.modal().trim().toUpperCase(Locale.ROOT);
        if (!TransportadoraCadastroService.MODAIS.contains(modal)) {
            erros.add(new FieldIssue("modal", "Modal inválido"));
        }
        if (p.desiredDate() == null || p.desiredDate().isBefore(hoje)) {
            erros.add(new FieldIssue("desiredDate", "A data desejada não pode ser anterior a hoje"));
        }
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Simulação inválida", erros);
        }
        return new Rota(origem, destino, modal);
    }

    private UUID portoValido(UUID org, String valor, String campo, List<FieldIssue> erros) {
        UUID id = uuid(valor);
        if (id == null || !port.portoDoTenant(org, id)) {
            erros.add(new FieldIssue(campo, "Porto inválido"));
            return null;
        }
        return id;
    }

    private static UUID uuid(String s) {
        try {
            return s == null || s.isBlank() ? null : UUID.fromString(s.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ------------------------------------------------------------- calculo

    private Resultado calcular(UUID org, Pedido p, List<EntregaRotaLinha> entregas) {
        Map<UUID, List<EntregaRotaLinha>> porTransportadora = new LinkedHashMap<>();
        for (EntregaRotaLinha e : entregas) {
            if (e.transportadoraId() != null) {
                porTransportadora.computeIfAbsent(e.transportadoraId(), k -> new ArrayList<>()).add(e);
            }
        }
        List<CandidatoTransportadora> candidatos = new ArrayList<>();
        porTransportadora.forEach((id, es) -> candidatos.add(candidato(id, es)));
        Indicador<List<ItemRanking>> ranking = motor.montarRankingTransportadoras(candidatos);
        if (ranking.semDados()) {
            return semDados(ranking.motivo() == null ? MOTIVO_SEM_HISTORICO : ranking.motivo());
        }
        List<ItemRanking> itens = ranking.valor();
        ItemRanking melhor = itens.get(0);
        List<EntregaRotaLinha> daMelhor = porTransportadora.get(UUID.fromString(melhor.id()));

        Indicador<BigDecimal> custo = melhor.custoPorTonelada() == null
                ? Indicador.semDados(MOTIVO_SEM_CUSTO)
                : Indicador.de(melhor.custoPorTonelada().multiply(p.quantity()).setScale(2, RoundingMode.HALF_UP));
        BigDecimal dias = mediaDias(daMelhor);
        Indicador<BigDecimal> tempo = dias == null ? Indicador.semDados(MOTIVO_SEM_TEMPO) : Indicador.de(dias);
        LocalDate eta = dias == null ? null
                : p.desiredDate().plusDays(dias.setScale(0, RoundingMode.CEILING).longValueExact());

        String explicacao = null;
        String motivoIa = null;
        try {
            LogisticsAiService.Insight insight = ai.explain(org, LogisticsInsightKind.TRANSPORTADORA, indicadores(p, itens, custo, tempo, eta));
            explicacao = texto(insight);
        } catch (RuntimeException e) {
            LOG.warn("Simulacao de transporte sem IA: {}", e.toString());
            motivoIa = AiFalha.motivo(e);
        }
        return new Resultado(false, null, melhor.id(), melhor.nome(), custo, tempo, eta, melhor.disponibilidade(),
                melhor.amostra(), itens, explicacao, motivoIa);
    }

    private CandidatoTransportadora candidato(UUID id, List<EntregaRotaLinha> es) {
        int noPrazo = 0;
        List<CargaFrete> cargas = new ArrayList<>();
        for (EntregaRotaLinha e : es) {
            if (e.eta() != null && e.ata() != null && !e.ata().isAfter(e.eta())) {
                noPrazo++;
            }
            if (e.freightCost() != null && emBrl(e.currency())) {
                BigDecimal ton = motor.converterParaToneladas(e.quantity(), e.unit());
                if (ton != null && ton.signum() > 0) {
                    cargas.add(new CargaFrete(e.freightCost(), ton));
                }
            }
        }
        EntregaRotaLinha primeira = es.get(0);
        boolean ativa = primeira.transportadoraStatus() != null
                && STATUS_ATIVA.equals(primeira.transportadoraStatus().trim().toUpperCase(Locale.ROOT));
        return new CandidatoTransportadora(id.toString(), primeira.transportadoraNome(), ativa, es.size(), noPrazo,
                motor.calcularCustoPorTonelada(cargas).valor(), null);
    }

    private static boolean emBrl(String moeda) {
        return moeda == null || moeda.isBlank() || "BRL".equalsIgnoreCase(moeda.trim());
    }

    private static BigDecimal mediaDias(List<EntregaRotaLinha> es) {
        long soma = 0;
        int n = 0;
        for (EntregaRotaLinha e : es) {
            if (e.etd() != null && e.ata() != null) {
                soma += ChronoUnit.DAYS.between(e.etd(), e.ata());
                n++;
            }
        }
        return n == 0 ? null
                : BigDecimal.valueOf(soma).divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
    }

    private static Resultado semDados(String motivo) {
        return new Resultado(true, motivo, null, null, null, null, null, null, 0, List.of(), null, null);
    }

    private static Map<String, Object> indicadores(Pedido p, List<ItemRanking> itens, Indicador<BigDecimal> custo,
            Indicador<BigDecimal> tempo, LocalDate eta) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("modal", p.modal().trim().toUpperCase(Locale.ROOT));
        m.put("quantidadeToneladas", p.quantity());
        m.put("dataDesejada", p.desiredDate().toString());
        List<Map<String, Object>> linhas = new ArrayList<>();
        for (ItemRanking it : itens) {
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("posicao", it.posicao());
            l.put("transportadora", it.nome());
            l.put("slaPercentual", it.sla());
            l.put("custoPorTonelada", it.custoPorTonelada() == null ? "Sem dados" : it.custoPorTonelada());
            l.put("entregasNaRota", it.amostra());
            linhas.add(l);
        }
        m.put("ranking", linhas);
        m.put("custoEstimado", custo.semDados() ? "Sem dados" : custo.valor());
        m.put("tempoEstimadoDias", tempo.semDados() ? "Sem dados" : tempo.valor());
        m.put("etaEstimada", eta == null ? "Sem dados" : eta.toString());
        return m;
    }

    private static String texto(LogisticsAiService.Insight insight) {
        StringBuilder sb = new StringBuilder(insight.summary() == null ? "" : insight.summary().trim());
        for (String s : insight.suggestions()) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("- ").append(s);
        }
        return sb.length() == 0 ? null : sb.toString();
    }
}
