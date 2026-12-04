package com.eip.modules.logistics.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.customs.api.DocumentosEmbarquePort;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Documento;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Referencia;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Tipo;
import com.eip.modules.integration.api.DueLookupApi;
import com.eip.modules.integration.api.DueLookupApi.LookupException;
import com.eip.modules.integration.api.DueLookupApi.LookupResult;
import com.eip.modules.integration.api.LpcoLookupApi;
import com.eip.modules.integration.api.PtaxLookupApi;
import com.eip.modules.integration.api.PtaxLookupApi.Cotacao;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueStatusOficialCachePort;
import com.eip.modules.logistics.domain.port.out.EmbarqueStatusOficialCachePort.Entrada;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * "Consultar status oficial" do embarque (docs/embarques-contract.md secao 9, Requisitos 22.x):
 * leitura de DU-E (Siscomex), LPCO (MAPA/Vigiagro) e PTAX (BACEN) somente por GET, pelas portas
 * publicas do modulo integration. Nada e escrito em orgao regulador.
 *
 * <p>Resultados bem-sucedidos ficam em cache por 5 minutos por embarque (DU-E) e Tenant
 * ({@code embarque_regulatory_status}, V55). Em falha, o ultimo status em cache e preservado com a
 * sua data; so um codigo estavel e devolvido, nunca texto livre do orgao nem segredo.
 */
@Service
public class EmbarqueStatusOficialService {

    private static final Logger log = LoggerFactory.getLogger(EmbarqueStatusOficialService.class);

    public static final Duration TTL = Duration.ofMinutes(5);

    public static final String OK = "OK";
    public static final String NAO_CONFIGURADO = "NAO_CONFIGURADO";
    public static final String ERRO = "ERRO";

    static final String KIND_DUE = "DUE";
    static final String KIND_LPCO = "LPCO";
    static final String KIND_PTAX = "PTAX";
    static final String ERRO_GENERICO = "ERRO_REGULATORIO";
    static final String PTAX_INDISPONIVEL = "PTAX_INDISPONIVEL";
    static final String CODIGO_NAO_CONFIGURADO = "NOT_CONFIGURED";

    private static final Pattern CODIGO_ESTAVEL = Pattern.compile("^[A-Z][A-Z0-9_]{1,39}$");
    private static final Pattern NUMERO_LPCO = Pattern.compile("^[A-Za-z]{1,2}\\d{8,12}$");
    private static final List<String> CAMPOS_STATUS = List.of("situacao", "situacaoDue", "situacaoDUE", "status");

    /** Item da resposta. */
    public record Item(String kind, String status, String source, Instant queriedAt, String ambiente,
            boolean cached, String estado, String codigoErro) {
    }

    /** Resposta: itens mais status Vigiagro e liberacao MAPA derivados do LPCO (somente leitura). */
    public record Visao(List<Item> itens, String statusVigiagro, String liberacaoMapa) {
    }

    /** Resultado interno de um tipo: o item e o payload (cache) que o sustenta. */
    private record Resultado(Item item, JsonNode payload) {
    }

    /** Dado lido do orgao, ja reduzido ao que o cache guarda. */
    private record Lido(String status, String ambiente, ObjectNode extras) {
    }

    private final EmbarqueConsultaPort consulta;
    private final DocumentosEmbarquePort documentos;
    private final DueLookupApi due;
    private final LpcoLookupApi lpco;
    private final PtaxLookupApi ptax;
    private final EmbarqueStatusOficialCachePort cache;
    private final ObjectMapper mapper;
    private final Clock clock;

    @Autowired
    public EmbarqueStatusOficialService(EmbarqueConsultaPort consulta, DocumentosEmbarquePort documentos,
            DueLookupApi due, LpcoLookupApi lpco, PtaxLookupApi ptax, EmbarqueStatusOficialCachePort cache,
            ObjectMapper mapper) {
        this(consulta, documentos, due, lpco, ptax, cache, mapper, Clock.systemUTC());
    }

    EmbarqueStatusOficialService(EmbarqueConsultaPort consulta, DocumentosEmbarquePort documentos,
            DueLookupApi due, LpcoLookupApi lpco, PtaxLookupApi ptax, EmbarqueStatusOficialCachePort cache,
            ObjectMapper mapper, Clock clock) {
        this.consulta = consulta;
        this.documentos = documentos;
        this.due = due;
        this.lpco = lpco;
        this.ptax = ptax;
        this.cache = cache;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public Visao consultar(UUID embarqueId) {
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        UUID user = ctx.userId();
        EmbarqueLinha linha = consulta.porId(org, embarqueId).orElseThrow(
                () -> LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + embarqueId));

        List<Item> itens = new ArrayList<>();
        String vigiagro = null;
        String liberacao = null;

        String numeroDue = numeroOficialDaDue(org, linha);
        if (numeroDue != null) {
            Resultado rDue = consultarTipo(org, embarqueId, KIND_DUE, "Siscomex", numeroDue,
                    () -> lerDue(due.due(org, user, null, numeroDue)));
            itens.add(rDue.item());
            String numeroLpco = texto(rDue.payload(), "lpcoNumero");
            if (numeroLpco != null) {
                Resultado rLpco = consultarTipo(org, embarqueId, KIND_LPCO, "MAPA", numeroLpco,
                        () -> lerLpco(lpco.lpco(org, user, null, numeroLpco)));
                itens.add(rLpco.item());
                vigiagro = texto(rLpco.payload(), "statusVigiagro");
                liberacao = texto(rLpco.payload(), "liberacaoMapa");
            }
        }

        String moeda = moedaPtax(linha.currency());
        Resultado rPtax = consultarTipo(org, embarqueId, KIND_PTAX, "BACEN", moeda, () -> lerPtax(moeda));
        itens.add(rPtax.item());
        return new Visao(itens, vigiagro, liberacao);
    }

    // ---- consulta com cache ----

    private Resultado consultarTipo(UUID org, UUID embarqueId, String kind, String source, String chave,
            Supplier<Lido> leitura) {
        Instant agora = clock.instant();
        Optional<Entrada> guardada = cache.buscar(org, embarqueId, kind).filter(e -> mesmaChave(e, chave));
        if (guardada.isPresent() && agora.isBefore(guardada.get().queriedAt().plus(TTL))) {
            return doCache(kind, source, guardada.get(), OK, null, embarqueId);
        }
        try {
            Lido lido = leitura.get();
            ObjectNode payload = lido.extras();
            payload.put("chave", chave);
            payload.put("status", lido.status());
            payload.put("ambiente", lido.ambiente());
            cache.gravar(org, embarqueId, kind, new Entrada(payload.toString(), source, agora));
            log.info("status-oficial embarque={} kind={} estado={} cached=false", embarqueId, kind, OK);
            return new Resultado(new Item(kind, lido.status(), source, agora, lido.ambiente(), false, OK, null),
                    payload);
        } catch (LookupException ex) {
            boolean naoConfigurado = CODIGO_NAO_CONFIGURADO.equals(ex.code());
            return falha(kind, source, embarqueId, agora, guardada, naoConfigurado ? NAO_CONFIGURADO : ERRO,
                    codigoEstavel(ex.code()));
        } catch (RuntimeException ex) {
            log.warn("status-oficial embarque={} kind={} falha inesperada tipo={}", embarqueId, kind,
                    ex.getClass().getSimpleName());
            return falha(kind, source, embarqueId, agora, guardada, ERRO, ERRO_GENERICO);
        }
    }

    private Resultado falha(String kind, String source, UUID embarqueId, Instant agora, Optional<Entrada> guardada,
            String estado, String codigo) {
        log.info("status-oficial embarque={} kind={} estado={} codigo={} cached={}", embarqueId, kind, estado, codigo,
                guardada.isPresent());
        if (guardada.isPresent()) {
            return doCache(kind, source, guardada.get(), estado, codigo, embarqueId);
        }
        return new Resultado(new Item(kind, null, source, agora, null, false, estado, codigo), null);
    }

    private Resultado doCache(String kind, String source, Entrada e, String estado, String codigo, UUID embarqueId) {
        JsonNode payload = parse(e.payload());
        if (estado.equals(OK)) {
            log.info("status-oficial embarque={} kind={} estado=OK cached=true", embarqueId, kind);
        }
        return new Resultado(new Item(kind, texto(payload, "status"), source, e.queriedAt(),
                texto(payload, "ambiente"), true, estado, codigo), payload);
    }

    private boolean mesmaChave(Entrada e, String chave) {
        return chave.equals(texto(parse(e.payload()), "chave"));
    }

    // ---- leitura nos orgaos (somente GET) ----

    private Lido lerDue(LookupResult r) {
        JsonNode json = parse(r.json());
        ObjectNode extras = mapper.createObjectNode();
        String numeroLpco = acharLpco(json);
        if (numeroLpco != null) {
            extras.put("lpcoNumero", numeroLpco);
        }
        return new Lido(statusDe(json, "CONSULTADA"), r.environment(), extras);
    }

    private Lido lerLpco(LookupResult r) {
        JsonNode json = parse(r.json());
        String situacao = statusDe(json, "CONSULTADO");
        ObjectNode extras = mapper.createObjectNode();
        extras.put("statusVigiagro", situacao);
        extras.put("liberacaoMapa", liberacao(situacao));
        return new Lido(situacao, r.environment(), extras);
    }

    private Lido lerPtax(String moeda) {
        Cotacao c = ptax.cotacaoVenda(moeda, LocalDate.now(clock)).orElseThrow(
                () -> new LookupException(PTAX_INDISPONIVEL, 503, "Cota\u00e7\u00e3o PTAX indispon\u00edvel"));
        String status = c.moeda() + " " + c.taxaVenda().toPlainString() + " (" + c.dataCotacao() + ")";
        return new Lido(status, "PRODUCTION", mapper.createObjectNode());
    }

    /** Liberacao MAPA derivada da situacao do LPCO. */
    static String liberacao(String situacao) {
        String s = situacao == null ? "" : situacao.toUpperCase(Locale.ROOT);
        if (s.contains("INDEFER") || s.contains("CANCEL")) {
            return "NAO_LIBERADO";
        }
        if (s.contains("DEFER") || s.contains("LIBERAD") || s.contains("APROVAD")) {
            return "LIBERADO";
        }
        return "PENDENTE";
    }

    private static String statusDe(JsonNode json, String padrao) {
        if (json != null && json.isObject()) {
            for (String campo : CAMPOS_STATUS) {
                JsonNode n = json.get(campo);
                if (n != null && n.isTextual() && !n.asText().isBlank()) {
                    String t = n.asText().trim();
                    return t.length() > 120 ? t.substring(0, 120) : t;
                }
            }
        }
        return padrao;
    }

    /** Primeiro valor textual com formato de numero de LPCO em campo cujo nome contem "lpco". */
    static String acharLpco(JsonNode no) {
        if (no == null) {
            return null;
        }
        if (no.isObject()) {
            var campos = no.fields();
            while (campos.hasNext()) {
                var e = campos.next();
                if (e.getKey().toLowerCase(Locale.ROOT).contains("lpco") && e.getValue().isTextual()
                        && NUMERO_LPCO.matcher(e.getValue().asText().trim()).matches()) {
                    return e.getValue().asText().trim();
                }
                String achado = acharLpco(e.getValue());
                if (achado != null) {
                    return achado;
                }
            }
        } else if (no.isArray()) {
            for (JsonNode filho : no) {
                String achado = acharLpco(filho);
                if (achado != null) {
                    return achado;
                }
            }
        }
        return null;
    }

    // ---- apoio ----

    private String numeroOficialDaDue(UUID org, EmbarqueLinha linha) {
        if (linha.dueId() == null) {
            return null;
        }
        return documentos.consultar(org, List.of(new Referencia(linha.id(), Tipo.DUE, linha.dueId()))).stream()
                .map(Documento::numero).filter(n -> n != null && !n.isBlank()).map(String::trim).findFirst()
                .orElse(null);
    }

    private static String moedaPtax(String moeda) {
        return moeda == null || moeda.isBlank() || "BRL".equalsIgnoreCase(moeda) ? "USD"
                : moeda.trim().toUpperCase(Locale.ROOT);
    }

    private static String codigoEstavel(String code) {
        return code != null && CODIGO_ESTAVEL.matcher(code).matches() ? code : ERRO_GENERICO;
    }

    private static String texto(JsonNode n, String campo) {
        if (n == null) {
            return null;
        }
        JsonNode v = n.get(campo);
        return v == null || v.isNull() ? null : v.asText();
    }

    private JsonNode parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return mapper.readTree(json);
        } catch (Exception ex) {
            return null;
        }
    }
}
