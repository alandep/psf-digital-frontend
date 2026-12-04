package com.eip.modules.logistics.api;

import com.eip.modules.logistics.domain.model.LogisticsContract;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Motor_Indicadores: pure, deterministic indicator functions (no I/O, no AI).
 * The current date is always a parameter so results are reproducible.
 */
@Component
public class MotorIndicadoresService {

    /** Weight (points) of the normalized delay-days component. */
    public static final int PESO_ATRASO = 40;
    /** Weight (points) of the ETA slack component. */
    public static final int PESO_FOLGA = 25;
    /** Weight (points) of the missing-required-documents component. */
    public static final int PESO_DOCUMENTOS = 20;
    /** Weight (points) of the carrier/port historical delay rate component. */
    public static final int PESO_HISTORICO = 15;

    /** Delay days at or above which the delay component saturates. */
    public static final int ATRASO_SATURACAO_DIAS = 15;
    /** Slack (ETA - today, in days) at or above which the slack component is zero. */
    public static final int FOLGA_SEGURA_DIAS = 7;

    /**
     * Delay in days. With ATA: max(0, days from ETA to ATA). Without ATA and ETA before
     * {@code hoje}: days from ETA to {@code hoje}. Otherwise 0.
     */
    public int calcularDiasAtraso(LocalDate eta, LocalDate ata, LocalDate hoje) {
        if (eta == null) {
            return 0;
        }
        if (ata != null) {
            return (int) Math.max(0, ChronoUnit.DAYS.between(eta, ata));
        }
        if (hoje != null && eta.isBefore(hoje)) {
            return (int) ChronoUnit.DAYS.between(eta, hoje);
        }
        return 0;
    }

    /**
     * Tracking status: DELAYED when there is any delay; RISK when the score is at or above
     * {@link LogisticsContract#LIMITE_RISCO}; otherwise ON_TIME.
     */
    public TrackingStatus derivarStatusTracking(int diasAtraso, int scoreRisco) {
        if (diasAtraso > 0) {
            return TrackingStatus.DELAYED;
        }
        if (scoreRisco >= LogisticsContract.LIMITE_RISCO) {
            return TrackingStatus.RISK;
        }
        return TrackingStatus.ON_TIME;
    }

    /**
     * Shipment risk score in [0, 100] (rounded), a weighted sum of components in [0, 1]:
     * <ul>
     *   <li>40 x delay: min(diasAtraso, 15) / 15;</li>
     *   <li>25 x slack: 0 when ETA - hoje &gt;= 7 days, 1 when &lt;= 0 (or ETA unknown),
     *       linear in between;</li>
     *   <li>20 x documents: 1 - presentes / obrigatorios (0 when none are required);</li>
     *   <li>15 x history: mean of the informed delay rates (carrier, port), each clamped
     *       to [0, 1]; null rates are ignored, 0 when neither is informed.</li>
     * </ul>
     *
     * @param taxaAtrasoTransportadora historical delay rate in [0, 1], or null
     * @param taxaAtrasoPorto historical delay rate in [0, 1], or null
     */
    public int calcularScoreRiscoEmbarque(
            int diasAtraso,
            LocalDate eta,
            LocalDate hoje,
            int documentosObrigatorios,
            int documentosPresentes,
            Double taxaAtrasoTransportadora,
            Double taxaAtrasoPorto) {
        double atraso = clamp01(Math.max(0, diasAtraso) / (double) ATRASO_SATURACAO_DIAS);

        double folga;
        if (eta == null || hoje == null) {
            folga = 1.0;
        } else {
            long dias = ChronoUnit.DAYS.between(hoje, eta);
            folga = clamp01((FOLGA_SEGURA_DIAS - dias) / (double) FOLGA_SEGURA_DIAS);
        }

        double docs = 0.0;
        if (documentosObrigatorios > 0) {
            int presentes = Math.min(Math.max(0, documentosPresentes), documentosObrigatorios);
            docs = 1.0 - presentes / (double) documentosObrigatorios;
        }

        double soma = 0.0;
        int n = 0;
        if (taxaAtrasoTransportadora != null) {
            soma += clamp01(taxaAtrasoTransportadora);
            n++;
        }
        if (taxaAtrasoPorto != null) {
            soma += clamp01(taxaAtrasoPorto);
            n++;
        }
        double historico = n == 0 ? 0.0 : soma / n;

        double score = PESO_ATRASO * atraso + PESO_FOLGA * folga
                + PESO_DOCUMENTOS * docs + PESO_HISTORICO * historico;
        return (int) Math.max(0, Math.min(100, Math.round(score)));
    }

    /** Counts shipments whose status is neither ENTREGUE nor CANCELADO (null entries ignored). */
    public long contarEmbarquesAtivos(Collection<ShipmentStatus> statuses) {
        if (statuses == null) {
            return 0;
        }
        return statuses.stream()
                .filter(s -> s != null && s != ShipmentStatus.ENTREGUE && s != ShipmentStatus.CANCELADO)
                .count();
    }

    // ------------------------------------------------------------------ Portos

    /** Weight of the average waiting time component in the port score. */
    public static final int PESO_PORTO_ESPERA = 30;
    /** Weight of the occupancy component in the port score. */
    public static final int PESO_PORTO_OCUPACAO = 25;
    /** Weight of the delay-rate component in the port score. */
    public static final int PESO_PORTO_ATRASO = 30;
    /** Weight of the registration completeness component in the port score. */
    public static final int PESO_PORTO_CADASTRO = 15;
    /** Average waiting days at or above which the waiting component is fully penalized. */
    public static final double ESPERA_SATURACAO_DIAS = 7.0;

    /**
     * Port logistic score in [0, 100]. Each component is a "goodness" in [0, 1]:
     * espera = 1 - min(esperaMediaDias, 7) / 7; ocupacao = 1 - clamp01(ocupacao);
     * atraso = 1 - clamp01(taxaAtraso); cadastro = clamp01(completudeCadastro).
     * Score = round(100 x sum(peso_i x componente_i) / sum(peso_i)) over the informed
     * components (30 / 25 / 30 / 15); null components (waiting time, occupancy, delay rate)
     * are left out and the remaining weights renormalized, never replaced by a guess.
     * Sem_Dados when there are no historical shipments for the port.
     */
    public Indicador<Integer> calcularScoreLogisticoPorto(
            int embarquesHistoricos,
            Double esperaMediaDias,
            Double ocupacao,
            Double taxaAtraso,
            double completudeCadastro) {
        if (embarquesHistoricos <= 0) {
            return Indicador.semDados("Sem embarques históricos no porto");
        }
        double soma = PESO_PORTO_CADASTRO * clamp01(completudeCadastro);
        double pesos = PESO_PORTO_CADASTRO;
        if (esperaMediaDias != null) {
            soma += PESO_PORTO_ESPERA
                    * (1.0 - clamp01(Math.max(0, esperaMediaDias) / ESPERA_SATURACAO_DIAS));
            pesos += PESO_PORTO_ESPERA;
        }
        if (ocupacao != null) {
            soma += PESO_PORTO_OCUPACAO * (1.0 - clamp01(ocupacao));
            pesos += PESO_PORTO_OCUPACAO;
        }
        if (taxaAtraso != null) {
            soma += PESO_PORTO_ATRASO * (1.0 - clamp01(taxaAtraso));
            pesos += PESO_PORTO_ATRASO;
        }
        return Indicador.de(toScore(100.0 * soma / pesos));
    }

    /**
     * Occupancy = embarquesAtivos / capacidade. Sem_Dados when capacity is null or &lt;= 0
     * (no division by zero).
     */
    public Indicador<Double> calcularOcupacao(int embarquesAtivos, Integer capacidade) {
        if (capacidade == null || capacidade <= 0) {
            return Indicador.semDados("Capacidade não informada no cadastro do porto");
        }
        return Indicador.de(Math.max(0, embarquesAtivos) / (double) capacidade);
    }

    /**
     * Congestion level from the occupancy via {@link LogisticsContract.CongestionLevel#fromRatio}
     * (LOW &lt; 0.5, MEDIUM [0.5, 0.75), HIGH [0.75, 0.9), CRITICAL &gt;= 0.9). Sem_Dados without
     * capacity.
     */
    public Indicador<LogisticsContract.CongestionLevel> derivarCongestionamento(
            int embarquesAtivos, Integer capacidade) {
        Indicador<Double> ocupacao = calcularOcupacao(embarquesAtivos, capacidade);
        if (ocupacao.semDados()) {
            return Indicador.semDados(ocupacao.motivo());
        }
        return Indicador.de(LogisticsContract.CongestionLevel.fromRatio(ocupacao.valor()));
    }

    // ---------------------------------------------------------- Transportadoras

    /** Weight of punctuality (SLA) in the carrier score. */
    public static final int PESO_TRANSP_PONTUALIDADE = 60;
    /** Weight of cost efficiency in the carrier score. */
    public static final int PESO_TRANSP_CUSTO = 40;

    /** A delivered shipment, used for SLA: on time when ATA &lt;= ETA. */
    public record Entrega(LocalDate eta, LocalDate ata) {
    }

    /** Freight cost and carried quantity already converted to tonnes. */
    public record CargaFrete(BigDecimal custoFrete, BigDecimal quantidadeToneladas) {
    }

    /**
     * SLA (punctuality) in percent, 0..100 with 2 decimals (HALF_UP):
     * 100 x entregasNoPrazo / entregasContadas, where an entry counts only when both ETA and
     * ATA are known and is on time when ATA &lt;= ETA. Sem_Dados when nothing is countable.
     */
    public Indicador<BigDecimal> calcularSla(Collection<Entrega> entregas) {
        long total = 0;
        long noPrazo = 0;
        if (entregas != null) {
            for (Entrega e : entregas) {
                if (e == null || e.eta() == null || e.ata() == null) {
                    continue;
                }
                total++;
                if (!e.ata().isAfter(e.eta())) {
                    noPrazo++;
                }
            }
        }
        if (total == 0) {
            return Indicador.semDados("Sem entregas com ETA e ATA");
        }
        return Indicador.de(BigDecimal.valueOf(noPrazo * 100L)
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP));
    }

    /**
     * Converts a quantity to tonnes: MT and TON x1, KG / 1000. Returns null for a null
     * quantity or an unknown unit.
     */
    public BigDecimal converterParaToneladas(BigDecimal quantidade, String unidade) {
        if (quantidade == null || unidade == null) {
            return null;
        }
        return switch (unidade.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "MT", "TON", "T" -> quantidade;
            case "KG" -> quantidade.divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
            default -> null;
        };
    }

    /**
     * Cost per tonne = sum(custoFrete) / sum(toneladas), 2 decimals (HALF_UP), over entries
     * with a known cost and a quantity &gt; 0. Sem_Dados when the total tonnage is zero.
     */
    public Indicador<BigDecimal> calcularCustoPorTonelada(Collection<CargaFrete> cargas) {
        BigDecimal custo = BigDecimal.ZERO;
        BigDecimal ton = BigDecimal.ZERO;
        if (cargas != null) {
            for (CargaFrete c : cargas) {
                if (c == null || c.custoFrete() == null || c.quantidadeToneladas() == null
                        || c.quantidadeToneladas().signum() <= 0) {
                    continue;
                }
                custo = custo.add(c.custoFrete());
                ton = ton.add(c.quantidadeToneladas());
            }
        }
        if (ton.signum() == 0) {
            return Indicador.semDados("Sem frete e quantidade em toneladas nos embarques entregues");
        }
        return Indicador.de(custo.divide(ton, 2, RoundingMode.HALF_UP));
    }

    /**
     * Carrier score in [0, 100]: round((60 x pontualidade + 40 x custo) / pesos) where
     * pontualidade = slaPercent / 100 (clamped) and custo = min(1, custoReferencia /
     * custoPorTonelada) (clamped; 1 when the cost is 0). When the cost or the reference is
     * unknown or not positive, only punctuality is used. Sem_Dados without delivered shipments
     * or without SLA.
     */
    public Indicador<Integer> calcularScoreTransportadora(
            int entregas, BigDecimal slaPercent, BigDecimal custoPorTonelada, BigDecimal custoReferencia) {
        if (entregas <= 0 || slaPercent == null) {
            return Indicador.semDados("Transportadora sem embarques entregues");
        }
        double pontualidade = clamp01(slaPercent.doubleValue() / 100.0);
        double soma = PESO_TRANSP_PONTUALIDADE * pontualidade;
        double pesos = PESO_TRANSP_PONTUALIDADE;
        if (custoPorTonelada != null && custoReferencia != null
                && custoPorTonelada.signum() >= 0 && custoReferencia.signum() > 0) {
            double custo = custoPorTonelada.signum() == 0
                    ? 1.0
                    : clamp01(custoReferencia.doubleValue() / custoPorTonelada.doubleValue());
            soma += PESO_TRANSP_CUSTO * custo;
            pesos += PESO_TRANSP_CUSTO;
        }
        return Indicador.de(toScore(100.0 * soma / pesos));
    }

    // -------------------------------------------------------------- Simulações

    /** A delivered shipment of the Tenant on the simulated origin/destination. */
    public record HistoricoRota(
            String portoId, String portoNome, String rotaId,
            BigDecimal custo, Integer tempoDias, int diasAtraso) {
    }

    /** Aggregated port/route alternative. Risk = share of shipments with delay (0..1). */
    public record AlternativaRota(
            String portoId, String portoNome, String rotaId, int amostra,
            BigDecimal custoMedio, BigDecimal tempoMedioDias, BigDecimal risco) {
    }

    /** Alternatives ordered best first; {@code melhor} is the first one. */
    public record ResultadoAlternativas(
            List<AlternativaRota> alternativas, AlternativaRota melhor, int amostraTotal) {
    }

    /**
     * Groups the delivered history by (portoId, rotaId) and computes, per group, the sample
     * size, mean cost (known costs only), mean time (known times only) and risk
     * (delayed / sample, 4 decimals). Order: risco asc, custoMedio asc, tempoMedio asc
     * (unknown values last), then portoId asc, rotaId asc. Sem_Dados when the total sample is
     * below {@link LogisticsContract#MIN_AMOSTRA_ROTA}.
     */
    public Indicador<ResultadoAlternativas> montarAlternativasRota(Collection<HistoricoRota> historico) {
        List<HistoricoRota> validos = new ArrayList<>();
        if (historico != null) {
            for (HistoricoRota h : historico) {
                if (h != null) {
                    validos.add(h);
                }
            }
        }
        if (validos.size() < LogisticsContract.MIN_AMOSTRA_ROTA) {
            return Indicador.semDados("Histórico insuficiente para simular esta rota");
        }
        Map<List<String>, List<HistoricoRota>> grupos = new LinkedHashMap<>();
        for (HistoricoRota h : validos) {
            grupos.computeIfAbsent(java.util.Arrays.asList(h.portoId(), h.rotaId()), k -> new ArrayList<>())
                    .add(h);
        }
        List<AlternativaRota> alternativas = new ArrayList<>();
        for (List<HistoricoRota> g : grupos.values()) {
            HistoricoRota primeiro = g.get(0);
            long atrasados = g.stream().filter(h -> h.diasAtraso() > 0).count();
            alternativas.add(new AlternativaRota(
                    primeiro.portoId(), primeiro.portoNome(), primeiro.rotaId(), g.size(),
                    mediaDecimal(g.stream().map(HistoricoRota::custo).toList()),
                    mediaDecimal(g.stream()
                            .map(h -> h.tempoDias() == null ? null : BigDecimal.valueOf(h.tempoDias()))
                            .toList()),
                    BigDecimal.valueOf(atrasados).divide(BigDecimal.valueOf(g.size()), 4, RoundingMode.HALF_UP)));
        }
        Comparator<BigDecimal> nuloUltimo = Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder());
        Comparator<String> idNuloUltimo = Comparator.nullsLast(Comparator.<String>naturalOrder());
        alternativas.sort(Comparator
                .comparing(AlternativaRota::risco)
                .thenComparing(AlternativaRota::custoMedio, nuloUltimo)
                .thenComparing(AlternativaRota::tempoMedioDias, nuloUltimo)
                .thenComparing(AlternativaRota::portoId, idNuloUltimo)
                .thenComparing(AlternativaRota::rotaId, idNuloUltimo));
        return Indicador.de(new ResultadoAlternativas(
                List.copyOf(alternativas), alternativas.get(0), validos.size()));
    }

    /** Carrier candidate with its history on the route and modal. */
    public record CandidatoTransportadora(
            String id, String nome, boolean ativa, int entregasNaRota, int entregasNoPrazoNaRota,
            BigDecimal custoPorTonelada, Boolean disponivel) {
    }

    /** Ranking line (position starts at 1). Availability null means unknown. */
    public record ItemRanking(
            int posicao, String id, String nome, BigDecimal sla, BigDecimal custoPorTonelada,
            Boolean disponibilidade, int amostra) {
    }

    /**
     * Ranks active carriers with at least {@link LogisticsContract#MIN_AMOSTRA_ROTA} deliveries
     * on the route and modal. SLA = 100 x noPrazo / entregas (2 decimals). Order: SLA desc,
     * cost per tonne asc (unknown last), sample desc, id asc. Sem_Dados when no carrier
     * qualifies.
     */
    public Indicador<List<ItemRanking>> montarRankingTransportadoras(
            Collection<CandidatoTransportadora> candidatos) {
        List<ItemRanking> itens = new ArrayList<>();
        if (candidatos != null) {
            for (CandidatoTransportadora c : candidatos) {
                if (c == null || !c.ativa() || c.entregasNaRota() < LogisticsContract.MIN_AMOSTRA_ROTA) {
                    continue;
                }
                int noPrazo = Math.max(0, Math.min(c.entregasNoPrazoNaRota(), c.entregasNaRota()));
                BigDecimal sla = BigDecimal.valueOf(noPrazo * 100L)
                        .divide(BigDecimal.valueOf(c.entregasNaRota()), 2, RoundingMode.HALF_UP);
                itens.add(new ItemRanking(0, c.id(), c.nome(), sla, c.custoPorTonelada(),
                        c.disponivel(), c.entregasNaRota()));
            }
        }
        if (itens.isEmpty()) {
            return Indicador.semDados("Histórico insuficiente para simular este transporte");
        }
        itens.sort(Comparator
                .comparing(ItemRanking::sla, Comparator.reverseOrder())
                .thenComparing(ItemRanking::custoPorTonelada,
                        Comparator.nullsLast(Comparator.<BigDecimal>naturalOrder()))
                .thenComparing(ItemRanking::amostra, Comparator.reverseOrder())
                .thenComparing(ItemRanking::id, Comparator.nullsLast(Comparator.<String>naturalOrder())));
        List<ItemRanking> resultado = new ArrayList<>();
        for (int i = 0; i < itens.size(); i++) {
            ItemRanking it = itens.get(i);
            resultado.add(new ItemRanking(i + 1, it.id(), it.nome(), it.sla(),
                    it.custoPorTonelada(), it.disponibilidade(), it.amostra()));
        }
        return Indicador.de(List.copyOf(resultado));
    }

    private static BigDecimal mediaDecimal(List<BigDecimal> valores) {
        BigDecimal soma = BigDecimal.ZERO;
        int n = 0;
        for (BigDecimal v : valores) {
            if (Objects.nonNull(v)) {
                soma = soma.add(v);
                n++;
            }
        }
        return n == 0 ? null : soma.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
    }

    private static int toScore(double v) {
        return (int) Math.max(0, Math.min(100, Math.round(v)));
    }

    private static double clamp01(double v) {
        if (Double.isNaN(v)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(1.0, v));
    }
}
