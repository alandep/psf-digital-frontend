package com.eip.modules.crm.application;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.crm.domain.port.out.Cliente360Port;
import com.eip.modules.crm.domain.port.out.Cliente360Port.Agregado;
import com.eip.modules.crm.domain.port.out.Cliente360Port.Gravacao;
import com.eip.modules.crm.domain.port.out.Cliente360Port.Linha;
import com.eip.modules.document.api.StoragePort;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Clientes — Visao 360: cadastro canonico de clientes/importadores com KPIs, risco e relacionamento calculados sobre
 * exportacoes, recebimentos, screenings (Due Diligence) e oportunidades reais do Tenant. Nenhum numero e inventado:
 * sem fonte, Sem_Dados. Novo Cliente aceita "Preencher com IA" (OCR Gemini, docKind CADASTRO_EMPRESA).
 */
@Service
public class Cliente360Service {

    public static final List<String> SEGMENTOS = List.of("AGRO", "TRADING", "INDUSTRIA", "VAREJO", "SERVICOS",
            "DISTRIBUIDOR", "OUTRO");
    private static final List<String> STATUS = List.of("ATIVO", "INATIVO", "PROSPECT");
    private static final List<String> TIPOS_INTERACAO = List.of("REUNIAO", "LIGACAO", "EMAIL", "VISITA", "PROPOSTA",
            "OUTRO");
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final long MAX_BYTES = 15L * 1024 * 1024;

    private final Cliente360Port port;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final ObjectMapper mapper;
    private final Clock clock;

    @Autowired
    public Cliente360Service(Cliente360Port port, StoragePort storage, OcrExtractionUseCase ocr, ObjectMapper mapper) {
        this(port, storage, ocr, mapper, Clock.system(FUSO));
    }

    public Cliente360Service(Cliente360Port port, StoragePort storage, OcrExtractionUseCase ocr, ObjectMapper mapper,
            Clock clock) {
        this.port = port;
        this.storage = storage;
        this.ocr = ocr;
        this.mapper = mapper;
        this.clock = clock;
    }

    public record Filtro(String q, String pais, String segmento, String status) {
    }

    /** Cliente com agregados; {@code scoreRisco} nulo = Sem_Dados (sem screening nem recebimento vencido). */
    public record Item(Linha linha, Agregado agregado, Integer scoreRisco) {
    }

    public record Kpis(long totalClientes, BigDecimal receitaTotalUsd, long exportacoesAtivas, Integer scoreMedioRisco,
            long oportunidadesAbertas, BigDecimal pipelineUsd) {
    }

    public record Entrada(String razaoSocial, String nomeFantasia, String documento, String pais, String cidade,
            String endereco, String segmento, String contatoNome, String contatoEmail, String contatoTelefone,
            String website, String observacoes, String status, Long version) {
    }

    public record Detalhe(Item item, List<Cliente360Port.Exportacao> exportacoes,
            List<Cliente360Port.Interacao> interacoes, List<Cliente360Port.Oportunidade> oportunidades) {
    }

    public record Sugestao(String field, String readText, String value, String warning) {
    }

    public record Ocr(String ocrStatus, int score, boolean needsReview, List<String> messages,
            List<Sugestao> suggestions) {
    }

    // ------------------------------------------------------------ consultas

    @Transactional(readOnly = true)
    public List<Item> listar(Filtro f) {
        UUID org = org();
        Map<UUID, Agregado> ag = new LinkedHashMap<>();
        port.agregados(org, hoje()).forEach(a -> ag.put(a.clienteId(), a));
        String q = norm(f == null ? null : f.q());
        String qd = q.replaceAll("[^a-z0-9]", "");
        return port.listar(org).stream()
                .filter(l -> f == null || vazio(f.pais()) || f.pais().equalsIgnoreCase(l.paisCodigo()))
                .filter(l -> f == null || vazio(f.segmento()) || f.segmento().equals(l.segmento()))
                .filter(l -> f == null || vazio(f.status()) || f.status().equals(l.status()))
                .filter(l -> q.isEmpty() || norm(l.razaoSocial()).contains(q) || norm(l.nomeFantasia()).contains(q)
                        || norm(l.contatoNome()).contains(q)
                        || (!qd.isEmpty() && norm(l.documento()).replaceAll("[^a-z0-9]", "").contains(qd)))
                .map(l -> item(l, ag.get(l.id()))).toList();
    }

    @Transactional(readOnly = true)
    public Kpis kpis(Filtro f) {
        List<Item> l = listar(f);
        BigDecimal receita = BigDecimal.ZERO;
        BigDecimal pipeline = BigDecimal.ZERO;
        long ativas = 0;
        long oport = 0;
        long soma = 0;
        int comScore = 0;
        for (Item i : l) {
            Agregado a = i.agregado();
            receita = receita.add(a.receitaUsd());
            pipeline = pipeline.add(a.pipelineUsd());
            ativas += a.exportacoesAtivas();
            oport += a.oportunidadesAbertas();
            if (i.scoreRisco() != null) {
                soma += i.scoreRisco();
                comScore++;
            }
        }
        return new Kpis(l.size(), receita, ativas, comScore == 0 ? null : Math.round((float) soma / comScore), oport,
                pipeline);
    }

    @Transactional(readOnly = true)
    public Detalhe detalhe(UUID id) {
        UUID org = org();
        Linha l = exigir(org, id);
        Agregado a = port.agregados(org, hoje()).stream().filter(x -> x.clienteId().equals(id)).findFirst().orElse(null);
        return new Detalhe(item(l, a), port.exportacoes(org, id, 20), port.interacoes(org, id, 50),
                port.oportunidades(org, id));
    }

    // ------------------------------------------------------------ gravacao

    @Transactional
    public Detalhe criar(Entrada in) {
        UUID id = UUID.randomUUID();
        port.inserir(org(), id, validar(in, null), usuario());
        return detalhe(id);
    }

    @Transactional
    public Detalhe atualizar(UUID id, Entrada in) {
        exigir(org(), id);
        if (in == null || in.version() == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "version: campo obrigat\u00f3rio");
        }
        if (!port.atualizar(org(), id, validar(in, id), in.version())) {
            throw new ConcurrentModificationConflictException("Registro alterado por outro usu\u00e1rio");
        }
        return detalhe(id);
    }

    @Transactional
    public Detalhe registrarInteracao(UUID id, String tipo, String descricao, Instant quando) {
        exigir(org(), id);
        if (!TIPOS_INTERACAO.contains(tipo)) {
            throw new BusinessRuleException("VALIDATION_ERROR", "tipo: inv\u00e1lido");
        }
        String d = descricao == null ? "" : descricao.trim();
        if (d.length() < 3 || d.length() > 2000) {
            throw new BusinessRuleException("VALIDATION_ERROR", "descricao: informe de 3 a 2000 caracteres");
        }
        Instant t = quando == null ? Instant.now(clock) : quando;
        if (t.isAfter(Instant.now(clock).plusSeconds(60))) {
            throw new BusinessRuleException("VALIDATION_ERROR", "ocorridoEm: data no futuro");
        }
        port.inserirInteracao(org(), id, tipo, d, t, usuario());
        return detalhe(id);
    }

    private Gravacao validar(Entrada in, UUID excetoId) {
        if (in == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "Corpo ausente");
        }
        Map<String, String> erros = new LinkedHashMap<>();
        String razao = texto(in.razaoSocial(), 200);
        if (razao == null) {
            erros.put("razaoSocial", "Campo obrigat\u00f3rio");
        }
        String pais = in.pais() == null ? null : port.paisPorNomeOuCodigo(in.pais()).orElse(null);
        if (pais == null) {
            erros.put("pais", "Selecione o pa\u00eds");
        }
        String doc = in.documento() == null ? "" : in.documento().trim();
        String digitos = doc.replaceAll("\\D", "");
        if (doc.isEmpty()) {
            erros.put("documento", "Campo obrigat\u00f3rio");
        } else if ("BR".equals(pais)) {
            if (digitos.length() == 14 ? !cnpj(digitos) : digitos.length() != 11 || !cpf(digitos)) {
                erros.put("documento", digitos.length() == 11 ? "CPF inv\u00e1lido" : "CNPJ inv\u00e1lido");
            }
            doc = digitos;
        } else if (!doc.matches("[A-Za-z0-9][A-Za-z0-9 ./-]{2,29}")) {
            erros.put("documento", "Tax ID inv\u00e1lido");
        }
        String segmento = vazio(in.segmento()) ? null : in.segmento();
        if (segmento != null && !SEGMENTOS.contains(segmento)) {
            erros.put("segmento", "Segmento inv\u00e1lido");
        }
        String status = vazio(in.status()) ? "ATIVO" : in.status();
        if (!STATUS.contains(status)) {
            erros.put("status", "Status inv\u00e1lido");
        }
        String email = texto(in.contatoEmail(), 200);
        if (email != null && !EMAIL.matcher(email).matches()) {
            erros.put("contatoEmail", "E-mail inv\u00e1lido");
        }
        String tel = texto(in.contatoTelefone(), 30);
        if (tel != null) {
            String d = tel.replaceAll("\\D", "");
            if (d.length() < 8 || d.length() > 15) {
                erros.put("contatoTelefone", "Telefone inv\u00e1lido");
            }
        }
        String site = texto(in.website(), 200);
        if (site != null && !site.matches("(?i)https?://[^\\s]+")) {
            erros.put("website", "Use http:// ou https://");
        }
        if (!erros.isEmpty()) {
            throw new ClienteInvalidoException(erros);
        }
        String chave = doc.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        if (port.documentoExiste(org(), chave, excetoId)) {
            throw new ConcurrentModificationConflictException("J\u00e1 existe cliente com este documento");
        }
        return new Gravacao(razao, texto(in.nomeFantasia(), 120), doc, pais, texto(in.cidade(), 120),
                texto(in.endereco(), 300), segmento, texto(in.contatoNome(), 120), email, tel, site,
                texto(in.observacoes(), 2000), status);
    }

    /** Erros de campo do cadastro (422 com {@code errors}). */
    public static final class ClienteInvalidoException extends RuntimeException {
        private final Map<String, String> erros;

        public ClienteInvalidoException(Map<String, String> erros) {
            super("Dados inv\u00e1lidos.");
            this.erros = Map.copyOf(erros);
        }

        public Map<String, String> erros() {
            return erros;
        }
    }

    // ------------------------------------------------------------ Preencher com IA

    public Ocr preencherComIa(String nomeArquivo, byte[] bytes) {
        UUID org = org();
        String mime = mime(bytes);
        String nome = nomeArquivo == null ? "documento" : nomeArquivo.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        String key = storage.buildKey(org, UUID.randomUUID(), nome.length() > 120 ? nome.substring(0, 120) : nome);
        String uri = storage.upload(key, bytes, mime);
        OcrExtractionUseCase.OcrExtractionView r;
        try {
            r = ocr.extract(new OcrCommand(uri != null ? uri : key, mime, "CADASTRO_EMPRESA"));
        } catch (AiQuotaExceededException e) {
            return new Ocr("SEM_FRANQUIA", 0, true, List.of("Franquia de OCR esgotada. Preencha manualmente."), List.of());
        } catch (RuntimeException e) {
            return new Ocr("FALHA", 0, true, List.of("N\u00e3o foi poss\u00edvel ler o documento. Preencha manualmente."),
                    List.of());
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ex = r.extraction() == null ? Map.of() : mapper.convertValue(r.extraction(), Map.class);
        List<Sugestao> s = new ArrayList<>();
        sug(s, "razaoSocial", ex.get("razaoSocial"));
        sug(s, "nomeFantasia", ex.get("nomeFantasia"));
        sug(s, "documento", ex.get("taxId"));
        Object paisLido = ex.get("pais");
        if (paisLido != null && !String.valueOf(paisLido).isBlank()) {
            String p = port.paisPorNomeOuCodigo(String.valueOf(paisLido)).orElse(null);
            s.add(new Sugestao("pais", String.valueOf(paisLido), p,
                    p == null ? "Pa\u00eds n\u00e3o encontrado no cadastro; selecione manualmente." : null));
        }
        sug(s, "cidade", ex.get("cidade"));
        sug(s, "endereco", ex.get("endereco"));
        sug(s, "contatoNome", ex.get("contatoNome"));
        Object email = ex.get("email");
        if (email != null && !String.valueOf(email).isBlank()) {
            boolean ok = EMAIL.matcher(String.valueOf(email).trim()).matches();
            s.add(new Sugestao("contatoEmail", String.valueOf(email), ok ? String.valueOf(email).trim() : null,
                    ok ? null : "E-mail ileg\u00edvel"));
        }
        sug(s, "contatoTelefone", ex.get("telefone"));
        sug(s, "website", ex.get("website"));
        return new Ocr("CONCLUIDO", r.completenessScore(), r.needsReview(),
                r.discrepancies() == null ? List.of() : r.discrepancies(), List.copyOf(s));
    }

    private static void sug(List<Sugestao> s, String campo, Object v) {
        if (v != null && !String.valueOf(v).isBlank() && !"null".equals(String.valueOf(v))) {
            String t = String.valueOf(v).trim();
            s.add(new Sugestao(campo, t, t.length() > 300 ? t.substring(0, 300) : t, null));
        }
    }

    private static String mime(byte[] b) {
        if (b == null || b.length == 0) {
            throw new BusinessRuleException("VALIDATION_ERROR", "file: arquivo ausente ou vazio");
        }
        if (b.length > MAX_BYTES) {
            throw new BusinessRuleException("VALIDATION_ERROR", "file: o arquivo excede 15 MB");
        }
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') {
            return "application/pdf";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        throw new BusinessRuleException("VALIDATION_ERROR", "file: envie PDF, PNG ou JPEG");
    }

    // ------------------------------------------------------------ score de risco

    /**
     * Score 0..100: base pelo risco do screening mais recente do mesmo documento (BAIXO 10, MEDIO 40, ALTO 70,
     * CRITICO 95) mais 10 por recebimento vencido (maximo 30), limitado a 100. Sem screening e sem vencidos: nulo.
     */
    static Integer scoreRisco(Agregado a) {
        if (a == null || (a.riscoScreening() == null && a.recebimentosVencidos() == 0)) {
            return null;
        }
        int base = a.riscoScreening() == null ? 0 : switch (a.riscoScreening()) {
            case "CRITICO" -> 95;
            case "ALTO" -> 70;
            case "MEDIO" -> 40;
            default -> 10;
        };
        return (int) Math.min(100, base + Math.min(30, 10 * a.recebimentosVencidos()));
    }

    private static Item item(Linha l, Agregado a) {
        Agregado ag = a != null ? a : new Agregado(l.id(), BigDecimal.ZERO, 0, 0, 0, null, null, 0, BigDecimal.ZERO);
        return new Item(l, ag, scoreRisco(a));
    }

    // ------------------------------------------------------------ auxiliares

    private Linha exigir(UUID org, UUID id) {
        return port.porId(org, id).orElseThrow(() -> new ResourceNotFoundException("CLIENT_NOT_FOUND",
                "Cliente n\u00e3o encontrado"));
    }

    static boolean cpf(String d) {
        if (d.length() != 11 || d.chars().distinct().count() == 1) {
            return false;
        }
        for (int n = 9; n <= 10; n++) {
            int s = 0;
            for (int i = 0; i < n; i++) {
                s += (d.charAt(i) - '0') * (n + 1 - i);
            }
            int r = (s * 10) % 11;
            if ((r == 10 ? 0 : r) != d.charAt(n) - '0') {
                return false;
            }
        }
        return true;
    }

    static boolean cnpj(String d) {
        if (d.length() != 14 || d.chars().distinct().count() == 1) {
            return false;
        }
        int[] p1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] p2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        return dv(d, p1) == d.charAt(12) - '0' && dv(d, p2) == d.charAt(13) - '0';
    }

    private static int dv(String d, int[] p) {
        int s = 0;
        for (int i = 0; i < p.length; i++) {
            s += (d.charAt(i) - '0') * p[i];
        }
        int r = s % 11;
        return r < 2 ? 0 : 11 - r;
    }

    private static String texto(String v, int max) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.replaceAll("[\\p{Cntrl}]", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static String norm(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).trim();
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    private LocalDate hoje() {
        return LocalDate.now(clock);
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
