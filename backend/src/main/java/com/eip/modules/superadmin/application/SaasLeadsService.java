package com.eip.modules.superadmin.application;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Campo;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Tipo;
import com.eip.modules.document.api.StoragePort;
import com.eip.modules.superadmin.domain.port.out.SaasLeadsPort;
import com.eip.modules.superadmin.domain.port.out.SaasLeadsPort.Filtro;
import com.eip.modules.superadmin.domain.port.out.SaasLeadsPort.Lead;
import com.eip.modules.superadmin.domain.port.out.SaasLeadsPort.Novo;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import com.eip.platform.web.RespostaPreenchimentoIa;
import com.eip.platform.web.RespostaPreenchimentoIa.Sugestao;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Leads comerciais do SaaS e Conversao por Canal. A lista e alimentada pelas solicitacoes de demonstracao do site,
 * pelos cadastros de Tenant e por inclusao manual; a sincronizacao vincula o lead ao Tenant e promove o status para
 * Em trial / Cliente a partir da assinatura e das faturas pagas (nunca rebaixa um status definido manualmente, exceto
 * cancelamento de cliente, que vira Perdido).
 */
@Service
public class SaasLeadsService {

    private static final Logger log = LoggerFactory.getLogger(SaasLeadsService.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final ObjectMapper JSON = new ObjectMapper();
    public static final List<String> STATUS = List.of("NEW", "CONTACTED", "QUALIFIED", "TRIAL", "CUSTOMER", "LOST");
    public static final List<String> CANAIS = List.of("HOME", "DEMO", "PRICING", "INTELLIGENCE", "EVENT", "REFERRAL",
            "NEWSLETTER", "SIGNUP", "OUTRO");
    static final Map<String, String> ROTULO_ORIGEM = Map.of("GOOGLE", "Google", "LINKEDIN", "LinkedIn", "REFERRAL", "Indica\u00e7\u00e3o",
            "DIRECT", "Direto", "NEWSLETTER", "Newsletter", "FACEBOOK", "Facebook", "INSTAGRAM", "Instagram", "YOUTUBE", "YouTube");
    private static final Set<String> ABERTOS = Set.of("NEW", "CONTACTED", "QUALIFIED");
    private static final long SYNC_MS = 60_000L;

    public record Kpis(long total, long novos, long contatados, long qualificados, long emTrial, long clientes, long perdidos) {
    }

    public record Novo_(String nome, String empresa, String email, String telefone, String cnpj, String canal, String origem,
            String campanha, String mensagem) {
    }

    public record Canal(String chave, String rotulo, long leads, long trials, long clientes, double conversaoPct,
            double conversaoTrialPct) {
    }

    public record Conversao(long totalLeads, long totalTrials, long totalClientes, double conversaoMedia, List<Canal> canais,
            String agrupamento, int dias, String analise, String origemAnalise) {
    }

    private final SaasLeadsPort port;
    private final PreencherFormularioUseCase preencher;
    private final OcrExtractionUseCase ocr;
    private final StoragePort storage;
    private final AnalyzeUseCase ia;
    private volatile long ultimaSync;

    public SaasLeadsService(SaasLeadsPort port, PreencherFormularioUseCase preencher, OcrExtractionUseCase ocr, StoragePort storage,
            AnalyzeUseCase ia) {
        this.port = port;
        this.preencher = preencher;
        this.ocr = ocr;
        this.storage = storage;
        this.ia = ia;
    }

    private static UUID usuario() {
        OrganizationContext c = OrganizationContextHolder.currentOrNull();
        return c == null ? null : c.userId();
    }

    // ------------------------------------------------------------------ leitura

    @Transactional
    public List<Lead> listar(String q, String status, String canal, String origem) {
        sincronizar(false);
        return port.listar(new Filtro(Campos.texto(q, 120), valido(status, STATUS), valido(canal, CANAIS),
                Campos.vazio(origem) ? null : origem.trim().toUpperCase(Locale.ROOT), null), 2000);
    }

    @Transactional
    public Kpis kpis() {
        sincronizar(false);
        List<Lead> l = port.listar(new Filtro(null, null, null, null, null), 100_000);
        Map<String, Long> c = l.stream().collect(Collectors.groupingBy(Lead::status, Collectors.counting()));
        return new Kpis(l.size(), c.getOrDefault("NEW", 0L), c.getOrDefault("CONTACTED", 0L), c.getOrDefault("QUALIFIED", 0L),
                c.getOrDefault("TRIAL", 0L), c.getOrDefault("CUSTOMER", 0L), c.getOrDefault("LOST", 0L));
    }

    @Transactional
    public Conversao conversao(int dias, String agrupamento, boolean comIa) {
        sincronizar(false);
        int d = dias == 30 || dias == 90 || dias == 365 ? dias : 0;
        OffsetDateTime desde = d == 0 ? null : OffsetDateTime.now(FUSO).minusDays(d);
        boolean porCanal = "canal".equalsIgnoreCase(agrupamento);
        List<Lead> l = port.listar(new Filtro(null, null, null, null, desde), 100_000);
        List<Canal> canais = agrupar(l, porCanal);
        long leads = l.size();
        long trials = l.stream().filter(SaasLeadsService::fezTrial).count();
        long clientes = l.stream().filter(x -> x.clienteEm() != null || "CUSTOMER".equals(x.status())).count();
        double media = pct(clientes, leads);
        String analise = null;
        String origem = null;
        if (comIa && !canais.isEmpty()) {
            String dados = canais.stream().map(c -> c.rotulo() + ": " + c.leads() + " leads, " + c.trials() + " trials, " + c.clientes()
                    + " clientes (" + c.conversaoPct() + "%)").collect(Collectors.joining("; "));
            String prompt = """
                    Voc\u00ea \u00e9 analista de marketing B2B de um SaaS para exportadores. Em portugu\u00eas, escreva 2 frases (at\u00e9 350 \
                    caracteres) indicando o canal mais eficiente, o de maior volume e uma recomenda\u00e7\u00e3o de investimento, usando \
                    SOMENTE os n\u00fameros abaixo. Canais com menos de 10 leads t\u00eam amostra pequena: diga isso se for o caso.
                    DADOS: %s""".formatted(dados);
            try {
                String out = ia.analyze(new AnalyzeCommand("CHAT", prompt)).output();
                if (out != null && out.trim().length() > 20) {
                    analise = out.trim().replaceAll("\\s+", " ");
                    analise = analise.length() > 500 ? analise.substring(0, 500) : analise;
                    origem = "IA";
                }
            } catch (AiQuotaExceededException e) {
                log.info("Conversao por canal: franquia de IA esgotada");
            } catch (RuntimeException e) {
                log.warn("Conversao por canal: IA indisponivel ({})", e.getClass().getSimpleName());
            }
            if (analise == null) {
                analise = analiseLocal(canais);
                origem = "LOCAL";
            }
        }
        return new Conversao(leads, trials, clientes, media, canais, porCanal ? "canal" : "origem", d, analise, origem);
    }

    static List<Canal> agrupar(List<Lead> l, boolean porCanal) {
        Map<String, List<Lead>> g = l.stream().collect(Collectors.groupingBy(x -> porCanal ? x.canal() : x.origem(), LinkedHashMap::new,
                Collectors.toList()));
        return g.entrySet().stream().map(e -> {
            long n = e.getValue().size();
            long t = e.getValue().stream().filter(SaasLeadsService::fezTrial).count();
            long c = e.getValue().stream().filter(x -> x.clienteEm() != null || "CUSTOMER".equals(x.status())).count();
            return new Canal(e.getKey(), porCanal ? e.getKey() : rotuloOrigem(e.getKey()), n, t, c, pct(c, n), pct(c, t));
        }).sorted(Comparator.comparingLong(Canal::leads).reversed()).toList();
    }

    static String analiseLocal(List<Canal> canais) {
        Canal volume = canais.get(0);
        Canal eficiente = canais.stream().filter(c -> c.leads() >= 10).max(Comparator.comparingDouble(Canal::conversaoPct))
                .orElse(volume);
        return "Maior volume: " + volume.rotulo() + " (" + volume.leads() + " leads). Melhor convers\u00e3o com amostra relevante: "
                + eficiente.rotulo() + " (" + eficiente.conversaoPct() + "%).";
    }

    private static boolean fezTrial(Lead x) {
        return x.trialEm() != null || "TRIAL".equals(x.status()) || "CUSTOMER".equals(x.status());
    }

    static double pct(long a, long b) {
        return b == 0 ? 0 : Math.round(1000.0 * a / b) / 10.0;
    }

    public static String rotuloOrigem(String o) {
        if (o == null || o.isBlank()) {
            return "Direto";
        }
        String r = ROTULO_ORIGEM.get(o);
        if (r != null) {
            return r;
        }
        String s = o.replace('_', ' ').toLowerCase(Locale.ROOT);
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    // ------------------------------------------------------------------ escrita

    @Transactional
    public Lead criar(Novo_ n) {
        Map<String, String> erros = new LinkedHashMap<>();
        String nome = Campos.texto(n.nome(), 160);
        String email = n.email() == null ? "" : n.email().trim().toLowerCase(Locale.ROOT);
        if (nome == null) {
            erros.put("nome", "Informe o nome");
        }
        if (!email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            erros.put("email", "E-mail inv\u00e1lido");
        } else if (port.porEmail(email).isPresent()) {
            erros.put("email", "J\u00e1 existe um lead com este e-mail");
        }
        String cnpj = cnpj(n.cnpj(), erros);
        String canal = valido(n.canal(), CANAIS);
        if (canal == null) {
            erros.put("canal", "Selecione o canal");
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        UUID id = port.inserir(new Novo(nome, Campos.texto(n.empresa(), 200), email, telefone(n.telefone()), cnpj, canal,
                origem(n.origem()), Campos.texto(n.campanha(), 80), Campos.texto(n.mensagem(), 2000), "NEW", null, null, null, null),
                usuario());
        return exigir(id);
    }

    @Transactional
    public Lead atualizar(UUID id, Novo_ n, String notas) {
        Lead l = exigir(id);
        Map<String, String> erros = new LinkedHashMap<>();
        String nome = Campos.texto(n.nome(), 160);
        if (nome == null) {
            erros.put("nome", "Informe o nome");
        }
        String cnpj = cnpj(n.cnpj(), erros);
        String canal = valido(n.canal(), CANAIS);
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        port.atualizarDados(id, nome, Campos.texto(n.empresa(), 200), telefone(n.telefone()), cnpj, canal == null ? l.canal() : canal,
                Campos.vazio(n.origem()) ? l.origem() : origem(n.origem()), Campos.texto(notas, 4000), usuario());
        return exigir(id);
    }

    @Transactional
    public Lead alterarStatus(UUID id, String status, String motivo) {
        exigir(id);
        String s = valido(status, STATUS);
        if (s == null) {
            throw new CamposInvalidosException(Map.of("status", "Status inv\u00e1lido"));
        }
        String m = Campos.texto(motivo, 500);
        if ("LOST".equals(s) && m == null) {
            throw new CamposInvalidosException(Map.of("motivo", "Informe o motivo da perda"));
        }
        port.atualizarStatus(id, s, "LOST".equals(s) ? m : null, usuario());
        return exigir(id);
    }

    // ------------------------------------------------------------------ sincronizacao

    /** Importa demonstracoes e cadastros e promove status a partir da assinatura (no maximo 1 vez por minuto). */
    @Transactional
    public void sincronizar(boolean forcar) {
        long agora = System.currentTimeMillis();
        if (!forcar && agora - ultimaSync < SYNC_MS) {
            return;
        }
        ultimaSync = agora;
        try {
            port.importarDemonstracoes();
            for (SaasLeadsPort.Tenant t : port.tenants()) {
                if (Campos.vazio(t.emailDono())) {
                    continue;
                }
                var existente = port.porEmail(t.emailDono());
                if (existente.isEmpty()) {
                    port.inserir(new Novo(t.nomeDono() == null ? t.emailDono() : t.nomeDono(), t.nome(), t.emailDono().toLowerCase(Locale.ROOT),
                            t.telefoneDono(), t.cnpj(), "SIGNUP", "DIRECT", null, null,
                            statusDerivado("NEW", t.statusAssinatura(), t.trialEm(), t.clienteEm()), t.orgId(), t.trialEm(),
                            t.clienteEm(), t.criadoEm()), null);
                } else {
                    Lead l = existente.get();
                    String novo = statusDerivado(l.status(), t.statusAssinatura(), t.trialEm(), t.clienteEm());
                    port.sincronizar(l.id(), t.orgId(), t.trialEm(), t.clienteEm(), novo.equals(l.status()) ? null : novo);
                }
            }
        } catch (RuntimeException e) {
            log.warn("Leads SaaS: sincronizacao falhou ({}); exibindo dados ja gravados", e.getClass().getSimpleName());
        }
    }

    /** Promove o status pela situacao do Tenant; cancelamento de quem ja pagou vira Perdido. */
    static String statusDerivado(String atual, String assinatura, OffsetDateTime trialEm, OffsetDateTime clienteEm) {
        String st = assinatura == null ? "" : assinatura;
        if (clienteEm != null && Set.of("CANCELED", "TERMINATED").contains(st)) {
            return "LOST";
        }
        if (clienteEm != null && Set.of("ACTIVE", "PAST_DUE", "GRACE_PERIOD").contains(st)) {
            return "CUSTOMER";
        }
        if (trialEm != null && ABERTOS.contains(atual)) {
            return "TRIAL";
        }
        return atual;
    }

    // ------------------------------------------------------------------ IA

    public RespostaPreenchimentoIa preencherPorTexto(String texto) {
        if (Campos.vazio(texto) || texto.trim().length() < 10) {
            throw new CamposInvalidosException(Map.of("texto", "Descreva o lead (m\u00ednimo 10 caracteres)"));
        }
        var r = preencher.preencher(new PreencherFormularioUseCase.Pedido("Novo lead comercial do SaaS", List.of(
                Campo.de("nome", "Nome da pessoa", Tipo.TEXTO), Campo.de("empresa", "Empresa", Tipo.TEXTO),
                Campo.de("email", "E-mail", Tipo.EMAIL), Campo.de("telefone", "Telefone", Tipo.TELEFONE),
                Campo.de("cnpj", "CNPJ da empresa", Tipo.TEXTO), new Campo("canal", "Canal de entrada", Tipo.OPCAO, CANAIS),
                Campo.de("origem", "Origem (Google, LinkedIn, evento, indica\u00e7\u00e3o...)", Tipo.TEXTO),
                Campo.de("mensagem", "Interesse ou observa\u00e7\u00f5es", Tipo.TEXTO)), texto.length() > 4000 ? texto.substring(0, 4000) : texto));
        List<Sugestao> s = new ArrayList<>();
        r.valores().forEach((k, v) -> s.add(new Sugestao(k, v, "origem".equals(k) ? origem(v) : v, null)));
        return new RespostaPreenchimentoIa("CONCLUIDO", Math.min(100, s.size() * 100 / 6), true, r.avisos(), s);
    }

    /** Cartao de visita, assinatura de e-mail ou cartao CNPJ (OCR Gemini, docKind CADASTRO_EMPRESA). */
    public RespostaPreenchimentoIa preencherPorDocumento(String nomeArquivo, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new CamposInvalidosException(Map.of("file", "Arquivo ausente ou vazio"));
        }
        if (bytes.length > 15L * 1024 * 1024) {
            throw new CamposInvalidosException(Map.of("file", "O arquivo excede 15 MB"));
        }
        String mime = Campos.mimeDocumento(bytes);
        if (mime == null) {
            throw new CamposInvalidosException(Map.of("file", "Envie PDF, PNG ou JPEG"));
        }
        OrganizationContext ctx = OrganizationContextHolder.current();
        String nome = nomeArquivo == null ? "lead" : nomeArquivo.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        String key = storage.buildKey(ctx.organizationId().value(), UUID.randomUUID(), nome.length() > 120 ? nome.substring(0, 120) : nome);
        OcrExtractionUseCase.OcrExtractionView r;
        try {
            String uri = storage.upload(key, bytes, mime);
            r = ocr.extract(new OcrCommand(uri != null ? uri : key, mime, "CADASTRO_EMPRESA"));
        } catch (AiQuotaExceededException e) {
            return RespostaPreenchimentoIa.falha("SEM_FRANQUIA", "Franquia de OCR esgotada. Preencha manualmente.");
        } catch (RuntimeException e) {
            return RespostaPreenchimentoIa.falha("FALHA", "N\u00e3o foi poss\u00edvel ler o documento. Preencha manualmente.");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ex = r.extraction() == null ? Map.of() : JSON.convertValue(r.extraction(), Map.class);
        List<Sugestao> s = new ArrayList<>();
        sug(s, "nome", ex.get("contatoNome"));
        sug(s, "empresa", ex.get("razaoSocial"));
        sug(s, "email", ex.get("email"));
        sug(s, "telefone", ex.get("telefone"));
        sug(s, "cnpj", ex.get("taxId"));
        return new RespostaPreenchimentoIa("CONCLUIDO", r.completenessScore(), true,
                r.discrepancies() == null ? List.of() : r.discrepancies(), List.copyOf(s));
    }

    // ------------------------------------------------------------------ apoio

    private Lead exigir(UUID id) {
        return port.porId(id).orElseThrow(() -> new ResourceNotFoundException("Lead n\u00e3o encontrado: " + id));
    }

    private static void sug(List<Sugestao> s, String campo, Object v) {
        String t = v == null || String.valueOf(v).isBlank() || "null".equals(String.valueOf(v)) ? null : String.valueOf(v).trim();
        if (t != null) {
            s.add(new Sugestao(campo, t, t.length() > 300 ? t.substring(0, 300) : t, null));
        }
    }

    private static String valido(String v, List<String> lista) {
        if (Campos.vazio(v)) {
            return null;
        }
        String s = v.trim().toUpperCase(Locale.ROOT);
        return lista.contains(s) ? s : null;
    }

    static String origem(String v) {
        if (Campos.vazio(v)) {
            return "DIRECT";
        }
        String s = Campos.norm(v).toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]+", "_").replaceAll("^_|_$", "");
        if (s.isEmpty()) {
            return "DIRECT";
        }
        if (s.equals("INDICACAO")) {
            return "REFERRAL";
        }
        if (s.equals("DIRETO")) {
            return "DIRECT";
        }
        return s.length() > 40 ? s.substring(0, 40) : s;
    }

    private static String telefone(String t) {
        String d = t == null ? "" : t.replaceAll("[^0-9+]", "");
        return d.isEmpty() ? null : (d.length() > 20 ? d.substring(0, 20) : d);
    }

    private static String cnpj(String v, Map<String, String> erros) {
        String d = v == null ? "" : v.replaceAll("\\D", "");
        if (d.isEmpty()) {
            return null;
        }
        if (!Campos.cnpj(d)) {
            erros.put("cnpj", "CNPJ inv\u00e1lido");
            return null;
        }
        return d;
    }
}
