package com.eip.modules.superadmin.application;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.integration.api.PtaxLookupApi;
import com.eip.modules.superadmin.domain.port.out.SaasPainelPort;
import com.eip.modules.superadmin.domain.port.out.SaasPainelPort.CustoIa;
import com.eip.modules.superadmin.domain.port.out.SaasPainelPort.Tenant;
import com.eip.platform.billing.UsageQuotaService;
import com.eip.platform.error.CamposInvalidosException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Painel do EIP Business Command Center: MRR/ARR/ARPA, churn, alertas, North Star, funil, saude financeira,
 * unit economics e empresas, calculados a partir das tabelas reais (cross-tenant, papel de relatorios).
 * Custos de IA/OCR vem de {@code ai_usage_event.provider_cost} (USD, convertido pela PTAX do BCB); storage e cloud
 * usam os parametros do Super Admin. A analise textual usa o Gemini (Vertex AI) com fallback local.
 */
@Service
public class SaasPainelService {

    private static final Logger log = LoggerFactory.getLogger(SaasPainelService.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final long CACHE_MS = 5 * 60_000L;
    static final Set<String> OPERANDO = Set.of("ACTIVE", "TRIALING", "PAST_DUE", "GRACE_PERIOD");
    public static final Map<String, String> PARAMETROS = new LinkedHashMap<>();

    static {
        PARAMETROS.put("aliquota_impostos_pct", "Al\u00edquota de impostos sobre a receita (%)");
        PARAMETROS.put("custos_fixos_mensais", "Custos fixos mensais (R$)");
        PARAMETROS.put("custo_cloud_mensal", "Custo mensal de cloud (GCP) rateado entre as empresas (R$)");
        PARAMETROS.put("custo_storage_gb_mes", "Custo de armazenamento por GB/m\u00eas (R$)");
        PARAMETROS.put("cotacao_usd_brl_reserva", "Cota\u00e7\u00e3o USD/BRL de reserva (usada se a PTAX estiver indispon\u00edvel)");
    }

    public record Kpis(BigDecimal mrr, BigDecimal arr, BigDecimal arpa, long empresasAtivas, long trials, long inadimplentes,
            double churnPct, long cancelamentos30d) {
    }

    public record PlanoMrr(String plano, BigDecimal mrr, long empresas) {
    }

    public record Alerta(String nivel, String icone, String texto) {
    }

    public record Analise(String texto, String origem) {
    }

    public record NorthStar(long valor, long anterior, Double variacaoPct) {
    }

    public record Etapa(String chave, String rotulo, long valor, Integer conversaoPct) {
    }

    public record Saude(BigDecimal mrr, BigDecimal arr, BigDecimal arpa, BigDecimal receitaBruta, BigDecimal taxasPagamento,
            BigDecimal impostos, BigDecimal iaOcrCloud, BigDecimal margemContribuicao, BigDecimal custosFixos,
            BigDecimal contribuicaoOperacional, long clientes, Long breakEven, BigDecimal cotacaoUsd, LocalDate cotacaoData,
            String cotacaoFonte) {
    }

    public record UnitEco(UUID orgId, String empresa, BigDecimal assinatura, BigDecimal ia, BigDecimal ocr, BigDecimal storage,
            BigDecimal cloud, BigDecimal contribuicao, Integer margemPct, String score) {
    }

    public record Empresa(UUID orgId, String empresa, String cnpj, String plano, String planCode, String status, BigDecimal mrr,
            LocalDate proximaCobranca, long usuarios, boolean gateway) {
    }

    public record Painel(Kpis kpis, List<PlanoMrr> mrrPorPlano, List<Alerta> alertas, Analise analise, NorthStar northStar,
            List<Etapa> funil, Saude saude, List<UnitEco> unitEconomics, List<Empresa> empresas, boolean parametrosPendentes,
            OffsetDateTime geradoEm) {
    }

    public record Parametro(String chave, String rotulo, BigDecimal valor) {
    }

    private record Cache(Painel painel, long expira) {
    }

    private final SaasPainelPort port;
    private final UsageQuotaService uso;
    private final PtaxLookupApi ptax;
    private final AnalyzeUseCase ia;
    private final AtomicReference<Cache> cache = new AtomicReference<>();

    public SaasPainelService(SaasPainelPort port, UsageQuotaService uso, PtaxLookupApi ptax, AnalyzeUseCase ia) {
        this.port = port;
        this.uso = uso;
        this.ptax = ptax;
        this.ia = ia;
    }

    public List<Parametro> parametros() {
        Map<String, BigDecimal> v = port.parametros();
        return PARAMETROS.entrySet().stream()
                .map(e -> new Parametro(e.getKey(), e.getValue(), v.getOrDefault(e.getKey(), BigDecimal.ZERO))).toList();
    }

    public List<Parametro> salvarParametros(Map<String, BigDecimal> valores, UUID usuario) {
        Map<String, String> erros = new LinkedHashMap<>();
        Map<String, BigDecimal> ok = new LinkedHashMap<>();
        (valores == null ? Map.<String, BigDecimal>of() : valores).forEach((k, v) -> {
            if (!PARAMETROS.containsKey(k)) {
                erros.put(k, "Par\u00e2metro desconhecido");
            } else if (v == null || v.signum() < 0 || v.compareTo(new BigDecimal("100000000")) > 0
                    || ("aliquota_impostos_pct".equals(k) && v.compareTo(BigDecimal.valueOf(100)) > 0)) {
                erros.put(k, "Valor inv\u00e1lido");
            } else {
                ok.put(k, v.setScale(4, RoundingMode.HALF_UP));
            }
        });
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        port.salvarParametros(ok, usuario);
        cache.set(null);
        return parametros();
    }

    public Painel painel(boolean atualizar) {
        Cache c = cache.get();
        if (!atualizar && c != null && c.expira() > System.currentTimeMillis()) {
            return c.painel();
        }
        Painel p = calcular();
        cache.set(new Cache(p, System.currentTimeMillis() + CACHE_MS));
        return p;
    }

    /** Invalida o cache (apos suspender, reativar ou trocar plano). */
    public void invalidar() {
        cache.set(null);
    }

    private Painel calcular() {
        OffsetDateTime agora = OffsetDateTime.now(FUSO);
        OffsetDateTime d30 = agora.minusDays(30);
        Map<String, BigDecimal> par = port.parametros();
        List<Tenant> tenants = port.tenants();
        List<Alerta> alertas = new ArrayList<>();

        // Cotacao para custos em USD
        BigDecimal cotacao = null;
        LocalDate cotacaoData = null;
        String fonte = null;
        try {
            var cot = ptax.cotacaoVenda("USD", agora.toLocalDate());
            if (cot.isPresent()) {
                cotacao = cot.get().taxaVenda();
                cotacaoData = cot.get().dataCotacao();
                fonte = "PTAX BCB";
            }
        } catch (RuntimeException e) {
            log.warn("Command Center: PTAX indisponivel ({})", e.getClass().getSimpleName());
        }
        if (cotacao == null && par.getOrDefault("cotacao_usd_brl_reserva", BigDecimal.ZERO).signum() > 0) {
            cotacao = par.get("cotacao_usd_brl_reserva");
            fonte = "Par\u00e2metro de reserva";
        }
        if (cotacao == null) {
            alertas.add(new Alerta("ATENCAO", "currency_exchange",
                    "Cota\u00e7\u00e3o USD indispon\u00edvel: custos de IA/OCR exibidos como zero. Informe a cota\u00e7\u00e3o de reserva."));
        }
        BigDecimal fx = cotacao == null ? BigDecimal.ZERO : cotacao;

        // KPIs
        List<Tenant> ativos = tenants.stream().filter(t -> "ACTIVE".equals(t.status())).toList();
        BigDecimal mrr = soma(ativos.stream().map(SaasPainelService::mrrMensal).toList());
        long empresasAtivas = ativos.size();
        long trials = tenants.stream().filter(t -> "TRIALING".equals(t.status())
                && (t.fimTrial() == null || t.fimTrial().isAfter(agora))).count();
        long inadimplentes = tenants.stream().filter(t -> "PAST_DUE".equals(t.status()) || "GRACE_PERIOD".equals(t.status())).count();
        long cancel = port.cancelamentos(d30);
        double churn = churnPct(cancel, empresasAtivas);
        BigDecimal arpa = empresasAtivas == 0 ? zero() : mrr.divide(BigDecimal.valueOf(empresasAtivas), 2, RoundingMode.HALF_UP);
        Kpis kpis = new Kpis(mrr, mrr.multiply(BigDecimal.valueOf(12)).setScale(2, RoundingMode.HALF_UP), arpa, empresasAtivas,
                trials, inadimplentes, churn, cancel);

        List<PlanoMrr> porPlano = ativos.stream()
                .collect(Collectors.groupingBy(t -> t.planName() == null ? "Sem plano" : t.planName(), LinkedHashMap::new,
                        Collectors.toList()))
                .entrySet().stream()
                .map(e -> new PlanoMrr(e.getKey(), soma(e.getValue().stream().map(SaasPainelService::mrrMensal).toList()),
                        e.getValue().size()))
                .sorted(Comparator.comparing(PlanoMrr::mrr).reversed()).toList();

        // Custos por empresa
        Map<UUID, CustoIa> custos = port.custosIa(d30).stream().collect(Collectors.toMap(CustoIa::orgId, Function.identity()));
        List<Tenant> operando = tenants.stream().filter(t -> t.status() != null && OPERANDO.contains(t.status())).toList();
        BigDecimal cloudTotal = par.getOrDefault("custo_cloud_mensal", BigDecimal.ZERO);
        BigDecimal cloudPorEmpresa = operando.isEmpty() ? zero()
                : cloudTotal.divide(BigDecimal.valueOf(operando.size()), 2, RoundingMode.HALF_UP);
        BigDecimal precoGb = par.getOrDefault("custo_storage_gb_mes", BigDecimal.ZERO);
        List<UnitEco> eco = new ArrayList<>();
        List<String> iaAlta = new ArrayList<>();
        List<String> storageAlto = new ArrayList<>();
        BigDecimal iaOcrTotal = zero();
        BigDecimal storageTotal = zero();
        for (Tenant t : operando) {
            BigDecimal gb = BigDecimal.ZERO;
            try {
                var snap = uso.snapshot(t.orgId());
                gb = snap.storage().used() == null ? BigDecimal.ZERO : snap.storage().used();
                if (snap.ai().included() != null && snap.ai().percent() >= 90) {
                    iaAlta.add(t.empresa() + " (" + snap.ai().percent() + "%)");
                }
                if (snap.storage().included() != null && snap.storage().percent() >= 90) {
                    storageAlto.add(t.empresa() + " (" + snap.storage().percent() + "%)");
                }
            } catch (RuntimeException e) {
                log.warn("Command Center: uso indisponivel para org {} ({})", t.orgId(), e.getClass().getSimpleName());
            }
            CustoIa ci = custos.get(t.orgId());
            BigDecimal custoIa = brl(ci == null ? null : ci.iaUsd(), fx);
            BigDecimal custoOcr = brl(ci == null ? null : ci.ocrUsd(), fx);
            BigDecimal custoStorage = gb.multiply(precoGb).setScale(2, RoundingMode.HALF_UP);
            BigDecimal assinatura = "ACTIVE".equals(t.status()) ? mrrMensal(t) : zero();
            BigDecimal contrib = assinatura.subtract(custoIa).subtract(custoOcr).subtract(custoStorage).subtract(cloudPorEmpresa);
            Integer margem = assinatura.signum() == 0 ? null
                    : contrib.multiply(BigDecimal.valueOf(100)).divide(assinatura, 0, RoundingMode.HALF_UP).intValue();
            eco.add(new UnitEco(t.orgId(), t.empresa(), assinatura, custoIa, custoOcr, custoStorage, cloudPorEmpresa, contrib, margem,
                    score(margem)));
            iaOcrTotal = iaOcrTotal.add(custoIa).add(custoOcr);
            storageTotal = storageTotal.add(custoStorage);
        }
        eco.sort(Comparator.comparing(UnitEco::assinatura).reversed().thenComparing(UnitEco::empresa));

        // Saude financeira (ultimos 30 dias)
        var fin = port.financeiro(d30);
        BigDecimal bruta = fin.receitaBruta().setScale(2, RoundingMode.HALF_UP);
        BigDecimal taxas = fin.taxas().max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        BigDecimal impostos = bruta.multiply(par.getOrDefault("aliquota_impostos_pct", BigDecimal.ZERO))
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal iaOcrCloud = iaOcrTotal.add(storageTotal).add(cloudTotal).setScale(2, RoundingMode.HALF_UP);
        BigDecimal margemContrib = bruta.subtract(taxas).subtract(impostos).subtract(iaOcrCloud);
        BigDecimal fixos = par.getOrDefault("custos_fixos_mensais", BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        Saude saude = new Saude(mrr, kpis.arr(), arpa, bruta, taxas, impostos, iaOcrCloud, margemContrib, fixos,
                margemContrib.subtract(fixos), empresasAtivas, breakEven(fixos, margemContrib, empresasAtivas), cotacao, cotacaoData,
                fonte);

        // Alertas
        if (fin.faturasComFalha() > 0) {
            alertas.add(0, new Alerta("ERRO", "error_outline", fin.faturasComFalha() + " pagamento(s) com falha nos \u00faltimos 30 dias"));
        }
        long trialAmanha = tenants.stream().filter(t -> "TRIALING".equals(t.status()) && t.fimTrial() != null
                && t.fimTrial().isAfter(agora) && !t.fimTrial().isAfter(agora.plusDays(1))).count();
        long trialSemana = tenants.stream().filter(t -> "TRIALING".equals(t.status()) && t.fimTrial() != null
                && t.fimTrial().isAfter(agora.plusDays(1)) && !t.fimTrial().isAfter(agora.plusDays(7))).count();
        if (trialAmanha > 0) {
            alertas.add(new Alerta("ATENCAO", "schedule", trialAmanha + " trial(s) termina(m) nas pr\u00f3ximas 24 horas"));
        }
        if (trialSemana > 0) {
            alertas.add(new Alerta("INFO", "hourglass_bottom", trialSemana + " trial(s) termina(m) nos pr\u00f3ximos 7 dias"));
        }
        if (inadimplentes > 0) {
            alertas.add(new Alerta("ATENCAO", "report_problem", inadimplentes + " empresa(s) com pagamento pendente"));
        }
        if (!iaAlta.isEmpty()) {
            alertas.add(new Alerta("ATENCAO", "auto_awesome", "Franquia de IA acima de 90%: " + limitar(iaAlta)));
        }
        if (!storageAlto.isEmpty()) {
            alertas.add(new Alerta("ATENCAO", "cloud", "Armazenamento acima de 90%: " + limitar(storageAlto)));
        }
        boolean pendentes = par.getOrDefault("custos_fixos_mensais", BigDecimal.ZERO).signum() == 0
                || par.getOrDefault("custo_cloud_mensal", BigDecimal.ZERO).signum() == 0
                || par.getOrDefault("custo_storage_gb_mes", BigDecimal.ZERO).signum() == 0;
        if (pendentes) {
            alertas.add(new Alerta("INFO", "tune",
                    "Configure custos fixos, cloud e storage em Par\u00e2metros para a sa\u00fade financeira refletir o custo real."));
        }

        // North Star e funil
        long ns = port.empresasComExportacao(d30, agora);
        long nsAnt = port.empresasComExportacao(agora.minusDays(60), d30);
        NorthStar northStar = new NorthStar(ns, nsAnt, variacao(ns, nsAnt));
        var f = port.funil(agora.minusDays(90));
        List<Etapa> funil = etapas(List.of(
                new Etapa("demonstracoes", "Demonstra\u00e7\u00f5es solicitadas", f.demonstracoes(), null),
                new Etapa("cadastros", "Cadastros", f.cadastros(), null),
                new Etapa("trials", "Trials iniciados", f.trials(), null),
                new Etapa("pagantes", "Pagantes", f.pagantes(), null),
                new Etapa("ativados", "Ativados (produto ou cliente)", f.ativados(), null),
                new Etapa("primeira-exportacao", "Primeira exporta\u00e7\u00e3o", f.primeiraExportacao(), null)));

        List<Empresa> empresas = tenants.stream().map(t -> new Empresa(t.orgId(), t.empresa(), t.cnpj(), t.planName(), t.planCode(),
                t.status() == null ? "SEM_ASSINATURA" : t.status(), "ACTIVE".equals(t.status()) ? mrrMensal(t) : zero(),
                t.proximaCobranca(), t.usuarios(), t.gateway())).toList();

        Analise analise = analisar(kpis, porPlano, northStar, saude, iaAlta.size(), trialAmanha + trialSemana);
        return new Painel(kpis, porPlano, alertas, analise, northStar, funil, saude, eco, empresas, pendentes, agora);
    }

    private Analise analisar(Kpis k, List<PlanoMrr> planos, NorthStar ns, Saude s, int iaAlta, long trialsVencendo) {
        String local = textoLocal(k, planos, ns, s, iaAlta, trialsVencendo);
        String dados = """
                MRR: R$ %s; empresas ativas: %d; ARPA: R$ %s; trials ativos: %d (vencendo em 7 dias: %d); inadimplentes: %d; \
                churn 30 dias: %.1f%%; MRR por plano: %s; empresas com exporta\u00e7\u00e3o nos \u00faltimos 30 dias: %d (anterior: %d); \
                receita bruta 30 dias: R$ %s; margem de contribui\u00e7\u00e3o: R$ %s; contribui\u00e7\u00e3o operacional: R$ %s; \
                empresas com franquia de IA acima de 90%%: %d.""".formatted(k.mrr(), k.empresasAtivas(), k.arpa(), k.trials(),
                trialsVencendo, k.inadimplentes(), k.churnPct(), planos.stream().map(p -> p.plano() + " R$ " + p.mrr())
                        .collect(Collectors.joining(", ")), ns.valor(), ns.anterior(), s.receitaBruta(), s.margemContribuicao(),
                s.contribuicaoOperacional(), iaAlta);
        String prompt = """
                Voc\u00ea \u00e9 analista de neg\u00f3cios de um SaaS B2B de exporta\u00e7\u00e3o. Escreva em portugu\u00eas 2 ou 3 frases \
                objetivas (m\u00e1ximo 450 caracteres) com o principal destaque e a principal a\u00e7\u00e3o recomendada, usando SOMENTE \
                os n\u00fameros abaixo. N\u00e3o invente percentuais nem dados. Responda apenas com o texto.
                DADOS: %s""".formatted(dados);
        try {
            String out = ia.analyze(new AnalyzeCommand("CHAT", prompt)).output();
            if (out != null && out.trim().length() > 30) {
                String t = out.trim().replaceAll("\\s+", " ");
                return new Analise(t.length() > 600 ? t.substring(0, 600) : t, "IA");
            }
        } catch (AiQuotaExceededException e) {
            log.info("Command Center: franquia de IA esgotada; analise local");
        } catch (RuntimeException e) {
            log.warn("Command Center: IA indisponivel ({})", e.getClass().getSimpleName());
        }
        return new Analise(local, "LOCAL");
    }

    static String textoLocal(Kpis k, List<PlanoMrr> planos, NorthStar ns, Saude s, int iaAlta, long trialsVencendo) {
        StringBuilder sb = new StringBuilder();
        sb.append("MRR de ").append(moeda(k.mrr())).append(" com ").append(k.empresasAtivas()).append(" empresa(s) ativa(s)");
        if (!planos.isEmpty()) {
            sb.append(", liderado pelo plano ").append(planos.get(0).plano());
        }
        sb.append(". ");
        if (ns.variacaoPct() != null) {
            sb.append("Empresas exportando nos \u00faltimos 30 dias: ").append(ns.valor()).append(" (")
                    .append(ns.variacaoPct() >= 0 ? "+" : "").append(String.format(Locale.ROOT, "%.1f", ns.variacaoPct()))
                    .append("%). ");
        }
        if (k.inadimplentes() > 0) {
            sb.append(k.inadimplentes()).append(" empresa(s) inadimplente(s) pedem a\u00e7\u00e3o de cobran\u00e7a. ");
        } else if (trialsVencendo > 0) {
            sb.append(trialsVencendo).append(" trial(s) vencem em at\u00e9 7 dias: priorize a convers\u00e3o. ");
        } else if (iaAlta > 0) {
            sb.append(iaAlta).append(" empresa(s) acima de 90% da franquia de IA s\u00e3o candidatas a upgrade. ");
        }
        if (s.contribuicaoOperacional().signum() < 0) {
            sb.append("A contribui\u00e7\u00e3o operacional est\u00e1 negativa.");
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------------ regras puras

    /** Valor mensal efetivo: cupom vigente, normalizado pelo intervalo de cobranca. */
    static BigDecimal mrrMensal(Tenant t) {
        BigDecimal v = t.valorCupom() != null && t.ciclosCupom() != null && t.ciclosCupom() > 0 ? t.valorCupom() : t.valor();
        if (v == null) {
            return zero();
        }
        String i = t.intervalo() == null ? "" : t.intervalo().toUpperCase(Locale.ROOT);
        int meses = i.startsWith("ANNU") || i.startsWith("YEAR") ? 12 : i.startsWith("SEMI") ? 6 : i.startsWith("QUARTER") ? 3 : 1;
        return v.divide(BigDecimal.valueOf(meses), 2, RoundingMode.HALF_UP);
    }

    static double churnPct(long cancelados, long ativos) {
        long base = ativos + cancelados;
        return base == 0 ? 0 : Math.round(1000.0 * cancelados / base) / 10.0;
    }

    static String score(Integer margem) {
        if (margem == null) {
            return "SEM_RECEITA";
        }
        return margem >= 60 ? "GREEN" : margem >= 30 ? "YELLOW" : "RED";
    }

    /** Clientes necessarios para cobrir os custos fixos com a margem media por cliente. */
    static Long breakEven(BigDecimal fixos, BigDecimal margem, long clientes) {
        if (clientes <= 0 || margem.signum() <= 0) {
            return null;
        }
        BigDecimal porCliente = margem.divide(BigDecimal.valueOf(clientes), 6, RoundingMode.HALF_UP);
        return fixos.divide(porCliente, 0, RoundingMode.CEILING).longValue();
    }

    static Double variacao(long atual, long anterior) {
        return anterior == 0 ? null : Math.round(1000.0 * (atual - anterior) / anterior) / 10.0;
    }

    static List<Etapa> etapas(List<Etapa> brutas) {
        List<Etapa> out = new ArrayList<>();
        Long prev = null;
        for (Etapa e : brutas) {
            Integer conv = prev == null || prev == 0 ? null : (int) Math.round(100.0 * e.valor() / prev);
            out.add(new Etapa(e.chave(), e.rotulo(), e.valor(), conv));
            prev = e.valor();
        }
        return out;
    }

    private static BigDecimal brl(BigDecimal usd, BigDecimal fx) {
        return usd == null ? zero() : usd.multiply(fx).setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal soma(List<BigDecimal> l) {
        return l.stream().reduce(zero(), BigDecimal::add);
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }

    private static String limitar(List<String> l) {
        return l.size() <= 3 ? String.join(", ", l) : String.join(", ", l.subList(0, 3)) + " e mais " + (l.size() - 3);
    }

    private static String moeda(BigDecimal v) {
        return java.text.NumberFormat.getCurrencyInstance(Locale.forLanguageTag("pt-BR")).format(v);
    }
}
