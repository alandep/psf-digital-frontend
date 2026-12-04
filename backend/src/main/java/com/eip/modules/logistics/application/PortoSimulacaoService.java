package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.api.MotorIndicadoresService.AlternativaRota;
import com.eip.modules.logistics.api.MotorIndicadoresService.HistoricoRota;
import com.eip.modules.logistics.api.MotorIndicadoresService.ResultadoAlternativas;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.PortoSimulacaoPort;
import com.eip.modules.logistics.domain.port.out.PortoSimulacaoPort.EmbarqueEntregueRota;
import com.eip.modules.logistics.domain.port.out.PortoSimulacaoPort.ReferenciaPorto;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Simulacao de exportacao (docs/portos-contract.md, secao 5). Os numeros vem do historico de embarques
 * ENTREGUE do Tenant na mesma origem e destino, agrupado e ordenado pelo {@link MotorIndicadoresService};
 * abaixo de {@code MIN_AMOSTRA_ROTA} o resultado e Sem_Dados e a IA nao e chamada. A IA so redige a
 * explicacao do resultado ja calculado; falha ou franquia esgotada vira {@code aiNotice} e o resultado
 * permanece intacto. {@code quantity} e {@code incoterm} vao a IA como contexto e nao alteram os numeros.
 */
@Service
public class PortoSimulacaoService {

    private static final Logger LOG = LoggerFactory.getLogger(PortoSimulacaoService.class);

    static final String AI_NOTICE = "Explicação com IA indisponível no momento ou franquia de IA esgotada. "
            + "O resultado da simulação foi calculado normalmente.";
    static final String ROTA_DIRETA_ID = "direta";
    static final String ROTA_DIRETA_ROTULO = "Rota direta";

    private final PortoSimulacaoPort dados;
    private final MotorIndicadoresService motor;
    private final LogisticsAiService ai;
    private final TransactionOperations tx;

    @Autowired
    public PortoSimulacaoService(PortoSimulacaoPort dados, MotorIndicadoresService motor, LogisticsAiService ai,
            PlatformTransactionManager txManager) {
        this(dados, motor, ai, new TransactionTemplate(txManager));
    }

    PortoSimulacaoService(PortoSimulacaoPort dados, MotorIndicadoresService motor, LogisticsAiService ai,
            TransactionOperations tx) {
        this.dados = dados;
        this.motor = motor;
        this.ai = ai;
        this.tx = tx;
    }

    /** Pedido ja desacoplado do DTO HTTP. */
    public record Comando(
            String product, BigDecimal quantity, String origin, String destination, String incoterm,
            LocalDate date) {
    }

    /** Alternativa porto/rota ja ordenada (posicao a partir de 1). */
    public record Alternativa(
            int position, String portId, String port, String routeId, String route,
            BigDecimal cost, BigDecimal time, BigDecimal delayRate, int sampleSize) {
    }

    /** Resultado calculado; a melhor alternativa e a primeira. */
    public record Resultado(
            String bestPort, String bestRoute, BigDecimal estimatedCost, BigDecimal estimatedTime,
            LocalDate eta, BigDecimal delayRate, int sampleSize, List<Alternativa> alternatives) {
    }

    /** Resposta: resultado (ou Sem_Dados), explicacao da IA e aviso de IA indisponivel. */
    public record Simulacao(Indicador<Resultado> resultado, String explanation, String aiNotice) {
    }

    public Simulacao simular(Comando c) {
        return simular(c, LocalDate.now());
    }

    /** Leituras em transacao do Tenant; a chamada de IA fica fora dela para que sua falha nao a marque. */
    Simulacao simular(Comando c, LocalDate hoje) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        Calculo calculo = tx.execute(status -> calcular(c, org, hoje));
        if (calculo.semDados() != null) {
            return new Simulacao(Indicador.semDados(calculo.semDados()), null, null);
        }
        Resultado resultado = calculo.resultado();
        String explicacao = null;
        String aviso = null;
        try {
            LogisticsAiService.Insight in = ai.explain(org, LogisticsInsightKind.PORTO,
                    contexto(c, calculo.validado(), resultado));
            explicacao = in.summary() == null || in.summary().isBlank() ? null : in.summary();
        } catch (RuntimeException ex) {
            LOG.warn("PORTO_SIMULACAO_AI_FAILED org={} cause={}", org, ex.getClass().getSimpleName());
            aviso = AI_NOTICE;
        }
        return new Simulacao(Indicador.de(resultado), explicacao, aviso);
    }

    private record Calculo(Validado validado, Resultado resultado, String semDados) {
    }

    private Calculo calcular(Comando c, UUID org, LocalDate hoje) {
        Validado v = validar(c, org, hoje);
        List<EmbarqueEntregueRota> entregues = dados.entreguesDaRota(org, v.origem().codigo(), v.destino().codigo());

        Map<String, String> rotulos = new LinkedHashMap<>();
        List<HistoricoRota> historico = new ArrayList<>();
        for (EmbarqueEntregueRota e : entregues) {
            String texto = e.rotaDescricao() == null || e.rotaDescricao().isBlank() ? null : e.rotaDescricao().trim();
            String rotaId = texto == null ? ROTA_DIRETA_ID : chave(texto);
            rotulos.putIfAbsent(rotaId, texto == null ? ROTA_DIRETA_ROTULO : texto);
            historico.add(new HistoricoRota(
                    e.portoId() == null ? null : e.portoId().toString(), e.portoNome(), rotaId,
                    custoBrl(e), tempoDias(e), motor.calcularDiasAtraso(e.eta(), e.ata(), hoje)));
        }

        Indicador<ResultadoAlternativas> alt = motor.montarAlternativasRota(historico);
        if (alt.semDados()) {
            return new Calculo(v, null, alt.motivo());
        }
        return new Calculo(v, montar(alt.valor(), rotulos, c.date()), null);
    }

    // ------------------------------------------------------------------ validacao

    private record Validado(ReferenciaPorto origem, ReferenciaPorto destino) {
    }

    private Validado validar(Comando c, UUID org, LocalDate hoje) {
        List<FieldIssue> erros = new ArrayList<>();
        if (c.date() == null) {
            erros.add(new FieldIssue("date", "date é obrigatório"));
        } else if (c.date().isBefore(hoje)) {
            erros.add(new FieldIssue("date", "A data prevista não pode ser anterior a hoje"));
        }
        if (c.quantity() == null || c.quantity().signum() <= 0) {
            erros.add(new FieldIssue("quantity", "quantity deve ser maior que zero"));
        }
        if (c.incoterm() == null || c.incoterm().isBlank()) {
            erros.add(new FieldIssue("incoterm", "incoterm é obrigatório"));
        }
        UUID produto = uuid(c.product());
        if (produto == null || !dados.produtoExiste(org, produto)) {
            erros.add(new FieldIssue("product", "Produto não encontrado no cadastro"));
        }
        ReferenciaPorto origem = referencia(c.origin());
        if (origem == null) {
            erros.add(new FieldIssue("origin", "Origem não encontrada no cadastro de referência"));
        }
        ReferenciaPorto destino = referencia(c.destination());
        if (destino == null) {
            erros.add(new FieldIssue("destination", "Destino não encontrado no cadastro de referência"));
        }
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inválidos.", erros);
        }
        return new Validado(origem, destino);
    }

    private ReferenciaPorto referencia(String codigo) {
        if (codigo == null || codigo.isBlank()) {
            return null;
        }
        return dados.referenciaPorto(codigo.trim().toUpperCase(Locale.ROOT)).orElse(null);
    }

    private static UUID uuid(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(s.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ------------------------------------------------------------------ calculo

    static Resultado montar(ResultadoAlternativas r, Map<String, String> rotulos, LocalDate date) {
        List<Alternativa> alts = new ArrayList<>();
        int pos = 1;
        for (AlternativaRota a : r.alternativas()) {
            alts.add(new Alternativa(pos++, a.portoId(), a.portoNome(), a.rotaId(),
                    rotulos.getOrDefault(a.rotaId(), a.rotaId()), a.custoMedio(), a.tempoMedioDias(),
                    a.risco(), a.amostra()));
        }
        Alternativa melhor = alts.get(0);
        LocalDate eta = melhor.time() == null || date == null ? null
                : date.plusDays(melhor.time().setScale(0, RoundingMode.CEILING).longValue());
        return new Resultado(melhor.port(), melhor.route(), melhor.cost(), melhor.time(), eta,
                melhor.delayRate(), r.amostraTotal(), List.copyOf(alts));
    }

    /** Dias entre ETD e ATA; nulo quando falta uma das datas ou a ordem e invalida. */
    static Integer tempoDias(EmbarqueEntregueRota e) {
        if (e.etd() == null || e.ata() == null) {
            return null;
        }
        long d = ChronoUnit.DAYS.between(e.etd(), e.ata());
        return d < 0 ? null : (int) d;
    }

    /**
     * Custo logistico total em BRL (frete + seguro + taxas portuarias; parcela ausente conta 0); nulo sem
     * nenhuma parcela ou em moeda diferente de BRL (sem PTAX). Moeda ausente vale BRL.
     */
    static BigDecimal custoBrl(EmbarqueEntregueRota e) {
        if (e.freightCost() == null && e.insuranceCost() == null && e.portCharges() == null) {
            return null;
        }
        String moeda = e.currency();
        if (moeda != null && !moeda.isBlank() && !"BRL".equalsIgnoreCase(moeda.trim())) {
            return null;
        }
        BigDecimal t = BigDecimal.ZERO;
        for (BigDecimal v : new BigDecimal[] {e.freightCost(), e.insuranceCost(), e.portCharges()}) {
            if (v != null) {
                t = t.add(v);
            }
        }
        return t;
    }

    private static String chave(String texto) {
        String s = Normalizer.normalize(texto.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    // ------------------------------------------------------------------ IA

    private static Map<String, Object> contexto(Comando c, Validado v, Resultado r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("origem", v.origem().codigo() + " " + v.origem().nome());
        m.put("destino", v.destino().codigo() + " " + v.destino().nome());
        m.put("dataPrevista", c.date().toString());
        m.put("quantidade", c.quantity().toPlainString());
        m.put("incoterm", c.incoterm().trim());
        m.put("amostraTotal", r.sampleSize());
        m.put("melhorPorto", r.bestPort());
        m.put("melhorRota", r.bestRoute());
        m.put("custoEstimadoBRL", plano(r.estimatedCost()));
        m.put("tempoEstimadoDias", plano(r.estimatedTime()));
        m.put("etaEstimada", r.eta() == null ? null : r.eta().toString());
        m.put("taxaAtraso", plano(r.delayRate()));
        List<Map<String, Object>> alts = new ArrayList<>();
        for (Alternativa a : r.alternatives()) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("posicao", a.position());
            x.put("porto", a.port());
            x.put("rota", a.route());
            x.put("custoBRL", plano(a.cost()));
            x.put("tempoDias", plano(a.time()));
            x.put("taxaAtraso", plano(a.delayRate()));
            x.put("amostra", a.sampleSize());
            alts.add(x);
        }
        m.put("alternativas", alts);
        return m;
    }

    private static String plano(BigDecimal v) {
        return v == null ? null : v.toPlainString();
    }
}
