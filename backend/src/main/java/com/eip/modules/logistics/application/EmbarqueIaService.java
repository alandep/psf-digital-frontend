package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Alerta;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.api.MotorIndicadoresService.AlternativaRota;
import com.eip.modules.logistics.api.MotorIndicadoresService.CandidatoTransportadora;
import com.eip.modules.logistics.api.MotorIndicadoresService.CargaFrete;
import com.eip.modules.logistics.api.MotorIndicadoresService.HistoricoRota;
import com.eip.modules.logistics.api.MotorIndicadoresService.ItemRanking;
import com.eip.modules.logistics.api.MotorIndicadoresService.ResultadoAlternativas;
import com.eip.modules.logistics.domain.model.LogisticsContract;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueIaConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueIaConsultaPort.EntregueRota;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Aba IA &amp; Automacao do embarque, parte deterministica (docs/embarques-contract.md secoes 5.3 e
 * 8.7). Considera os embarques ENTREGUE do Tenant na mesma rota (porto de origem e destino); com
 * amostra menor que {@link LogisticsContract#MIN_AMOSTRA_ROTA} devolve Sem_Dados, sem estimar.
 * Agrupamento e ordenacao vem do {@link MotorIndicadoresService}; este servico nao chama IA.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueIaService {

    public static final String MSG_SEM_DADOS = "Hist\u00f3rico insuficiente";

    private final EmbarqueConsultaPort consulta;
    private final EmbarqueIaConsultaPort historico;
    private final IndicadoresListaEmbarquesService listaMotor;
    private final MotorIndicadoresService motor;

    /** Resultado deterministico; campos previstos nulos quando {@code semDados}. */
    public record Previsao(
            String sugestaoRota,
            String portoSugeridoId,
            String portoSugerido,
            LocalDate etaPredito,
            int delayRiskScore,
            BigDecimal economiaEstimada,
            String melhorTransportadoraId,
            String melhorTransportadora,
            int tamanhoAmostra,
            boolean semDados,
            String motivo) {
    }

    /** Previsao mais score, atraso, tracking e alertas do embarque (sempre devolvidos, com ou sem IA). */
    public record Painel(Previsao previsao, int delayDays, String trackingStatus, List<Alerta> alertas) {
    }

    @Transactional(readOnly = true)
    public Previsao obter(UUID id) {
        return painel(id).previsao();
    }

    @Transactional(readOnly = true)
    public Painel painel(UUID id) {
        UUID org = currentOrg();
        EmbarqueLinha linha = consulta.porId(org, id)
                .orElseThrow(() -> LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + id));
        LocalDate hoje = LocalDate.now();
        Avaliado avaliado = listaMotor.avaliar(EmbarqueQueryService.entrada(linha,
                consulta.taxaAtrasoPorTransportadora(org), consulta.taxaAtrasoPorPortoDestino(org)), hoje);
        List<EntregueRota> entregues = linha.portoOrigemId() == null || linha.portoDestinoId() == null
                ? List.of()
                : historico.entreguesDaRota(org, linha.portoOrigemId(), linha.portoDestinoId());
        Previsao previsao = prever(linha, avaliado.scoreRisco(), entregues);
        return new Painel(previsao, avaliado.diasAtraso(), avaliado.tracking().label(),
                listaMotor.gerarAlertas(List.of(avaliado), hoje));
    }

    /** Funcao pura sobre o historico da rota (amostra 4 -> Sem_Dados; 5 -> valores). */
    Previsao prever(EmbarqueLinha linha, int score, List<EntregueRota> entregues) {
        int amostra = entregues.size();
        if (amostra < LogisticsContract.MIN_AMOSTRA_ROTA) {
            return semDados(score, amostra);
        }
        List<HistoricoRota> hist = new ArrayList<>();
        for (EntregueRota e : entregues) {
            hist.add(new HistoricoRota(e.portoDestinoId() == null ? null : e.portoDestinoId().toString(),
                    e.portoDestinoNome(), e.rotaId(), e.custoTotalBrl(), e.tempoDias(), e.diasAtraso()));
        }
        Indicador<ResultadoAlternativas> alt = motor.montarAlternativasRota(hist);
        if (alt.semDados()) {
            return semDados(score, amostra);
        }
        AlternativaRota melhor = alt.valor().melhor();
        LocalDate eta = null;
        if (linha.etd() != null && melhor.tempoMedioDias() != null) {
            eta = linha.etd().plusDays(melhor.tempoMedioDias().setScale(0, RoundingMode.CEILING).longValueExact());
        }
        BigDecimal economia = economia(entregues, melhor);
        ItemRanking transportadora = melhorTransportadora(entregues);
        return new Previsao(rotulo(linha, melhor), melhor.portoId(), melhor.portoNome(), eta, score, economia,
                transportadora == null ? null : transportadora.id(),
                transportadora == null ? null : transportadora.nome(), amostra, false, null);
    }

    private static Previsao semDados(int score, int amostra) {
        return new Previsao(null, null, null, null, score, null, null, null, amostra, true, MSG_SEM_DADOS);
    }

    private static String rotulo(EmbarqueLinha linha, AlternativaRota melhor) {
        if (melhor.rotaId() != null && !melhor.rotaId().isBlank()) {
            return melhor.rotaId();
        }
        return nome(linha.portoOrigemNome()) + " \u2192 " + nome(melhor.portoNome());
    }

    private static String nome(String s) {
        return s == null || s.isBlank() ? "-" : s;
    }

    /** Custo medio da rota menos o da melhor alternativa; so quando positivo (BRL, custos conhecidos). */
    private static BigDecimal economia(List<EntregueRota> entregues, AlternativaRota melhor) {
        BigDecimal soma = BigDecimal.ZERO;
        int n = 0;
        for (EntregueRota e : entregues) {
            if (e.custoTotalBrl() != null) {
                soma = soma.add(e.custoTotalBrl());
                n++;
            }
        }
        if (n == 0 || melhor.custoMedio() == null) {
            return null;
        }
        BigDecimal media = soma.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP);
        BigDecimal diferenca = media.subtract(melhor.custoMedio());
        return diferenca.signum() > 0 ? diferenca : null;
    }

    private ItemRanking melhorTransportadora(List<EntregueRota> entregues) {
        Map<UUID, List<EntregueRota>> porTransp = new LinkedHashMap<>();
        for (EntregueRota e : entregues) {
            if (e.transportadoraId() != null) {
                porTransp.computeIfAbsent(e.transportadoraId(), k -> new ArrayList<>()).add(e);
            }
        }
        List<CandidatoTransportadora> candidatos = new ArrayList<>();
        for (Map.Entry<UUID, List<EntregueRota>> g : porTransp.entrySet()) {
            List<EntregueRota> lista = g.getValue();
            int consideradas = 0;
            int noPrazo = 0;
            List<CargaFrete> cargas = new ArrayList<>();
            for (EntregueRota e : lista) {
                if (e.considerada()) {
                    consideradas++;
                    if (e.noPrazo()) {
                        noPrazo++;
                    }
                }
                cargas.add(new CargaFrete(e.custoTotalBrl(), motor.converterParaToneladas(e.quantidade(), e.unidade())));
            }
            Indicador<BigDecimal> cpt = motor.calcularCustoPorTonelada(cargas);
            candidatos.add(new CandidatoTransportadora(g.getKey().toString(), lista.get(0).transportadoraNome(),
                    true, consideradas, noPrazo, cpt.semDados() ? null : cpt.valor(), null));
        }
        Indicador<List<ItemRanking>> ranking = motor.montarRankingTransportadoras(candidatos);
        return ranking.semDados() ? null : ranking.valor().get(0);
    }

    private static UUID currentOrg() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
