package com.eip.modules.integration.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.IntegrationStatus;
import com.eip.modules.integration.domain.port.out.SecurityAuditPort;
import com.eip.modules.integration.domain.port.out.SiscomexPort.ApiResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.TextNode;

import lombok.extern.slf4j.Slf4j;

/**
 * Consultas de leitura no Portal Unico (DU-E, LPCO, modelo de LPCO) e a visao
 * MAPA via LPCO. Somente GET; entradas validadas antes de compor a URL; retry
 * (no maximo 2 tentativas) apenas em 5xx/timeout; falhas viram
 * {@link IntegrationException} com HTTP coerente. O JSON oficial volta sem
 * reestruturacao. Nunca registra segredo, JWT ou CSRF.
 */
@Slf4j
@Service
public class SiscomexQueryService {

    public static final String EVENT_QUERY = "INTEGRATION_QUERY";
    /** Modelos de LPCO do MAPA avaliados (orientacoes oficiais do Siscomex). */
    public static final List<String> MAPA_MODELOS = List.of("E00120", "E00104", "E00105");

    static final Pattern NUMERO = Pattern.compile("^[A-Za-z0-9]{4,30}$");
    static final Pattern MODELO = Pattern.compile("^[A-Z]\\d{5}$");
    static final int MAX_ATTEMPTS = 2;

    /** Resposta de consulta: {@code data} e o JSON oficial, sem reestruturar. */
    public record QueryView(String source, String environment, Instant consultedAt, int httpStatus, JsonNode data) {
    }

    /** Resultado por modelo do MAPA; uma falha nao derruba os demais. */
    public record ModeloView(String codigo, boolean disponivel, Integer httpStatus, String mensagem, JsonNode dados) {
    }

    private final SiscomexCredentialService credentials;
    private final SiscomexTokenManager tokens;
    private final SecurityAuditPort audit;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final long backoffMillis;

    @Autowired
    public SiscomexQueryService(SiscomexCredentialService credentials, SiscomexTokenManager tokens,
            SecurityAuditPort audit, ObjectMapper mapper) {
        this(credentials, tokens, audit, mapper, Clock.systemUTC(), 400);
    }

    SiscomexQueryService(SiscomexCredentialService credentials, SiscomexTokenManager tokens,
            SecurityAuditPort audit, ObjectMapper mapper, Clock clock, long backoffMillis) {
        this.credentials = credentials;
        this.tokens = tokens;
        this.audit = audit;
        this.mapper = mapper;
        this.clock = clock;
        this.backoffMillis = backoffMillis;
    }

    public QueryView due(UUID org, UUID user, String ip, String numero) {
        String n = numero(numero, "Número da DU-E inválido.");
        return query(org, user, ip, "/due/api/ext/due/numero-da-due/" + n);
    }

    public QueryView lpco(UUID org, UUID user, String ip, String numero) {
        String n = numero(numero, "Número do LPCO inválido.");
        return query(org, user, ip, "/talpco/api/ext/lpco/" + n);
    }

    public QueryView modelo(UUID org, UUID user, String ip, String codigo) {
        String c = modeloCode(codigo);
        return query(org, user, ip, "/talpco/api/ext/lpco/modelo/" + c);
    }

    /** Consulta os modelos do MAPA. Credencial ausente falha uma vez (nao por modelo). */
    public List<ModeloView> mapaModelos(UUID org, UUID user, String ip) {
        SiscomexAccess access = access(org);
        List<ModeloView> out = new ArrayList<>();
        for (String codigo : MAPA_MODELOS) {
            try {
                ApiResponse r = fetch(access, "/talpco/api/ext/lpco/modelo/" + codigo);
                if (r.status() >= 200 && r.status() < 300) {
                    out.add(new ModeloView(codigo, true, r.status(), "Modelo disponível para consulta.", parse(r.body())));
                } else {
                    IntegrationStatus s = SiscomexStatusMapper.forQuery(r.status());
                    out.add(new ModeloView(codigo, false, r.status(), queryMessage(s, r.status()), null));
                }
            } catch (IntegrationException ex) {
                out.add(new ModeloView(codigo, false, ex.upstreamHttp(), ex.getMessage(), null));
            }
        }
        audit.record(user, org, EVENT_QUERY, ip);
        return out;
    }

    private QueryView query(UUID org, UUID user, String ip, String path) {
        SiscomexAccess access = access(org);
        ApiResponse r = fetch(access, path);
        audit.record(user, org, EVENT_QUERY, ip);
        if (r.status() >= 200 && r.status() < 300) {
            return new QueryView("SISCOMEX", access.environment().name(), clock.instant(), r.status(), parse(r.body()));
        }
        if (r.status() == 404) {
            throw new IntegrationException("NOT_FOUND", 404,
                    "O Portal Único não encontrou o registro consultado.", 404);
        }
        if (r.status() == 400 || r.status() == 422) {
            throw new IntegrationException("VALIDATION_ERROR", 422,
                    "O Portal Único recusou a consulta (dados inválidos ou inexistentes).", r.status());
        }
        IntegrationStatus s = SiscomexStatusMapper.forQuery(r.status());
        if (s == IntegrationStatus.PARTIAL_SUPPORT || s == IntegrationStatus.CONNECTED) {
            s = IntegrationStatus.UNAVAILABLE;
        }
        throw IntegrationException.upstream(s, queryMessage(s, r.status()), r.status());
    }

    /** GET com retry so em 5xx/timeout/indisponibilidade (autenticacao nunca e repetida aqui). */
    private ApiResponse fetch(SiscomexAccess access, String path) {
        IntegrationException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                ApiResponse r = tokens.get(access, path);
                if (r.status() < 500 || attempt == MAX_ATTEMPTS) {
                    return r;
                }
                log.info("Portal Unico respondeu {} (tentativa {}), repetindo leitura", r.status(), attempt);
            } catch (IntegrationException ex) {
                boolean transientFailure = "TIMEOUT".equals(ex.code())
                        || ("UNAVAILABLE".equals(ex.code()) && ex.upstreamHttp() == null);
                if (!transientFailure || attempt == MAX_ATTEMPTS) {
                    throw ex;
                }
                last = ex;
            }
            sleep(backoffMillis * attempt);
        }
        throw last != null ? last : IntegrationException.upstream(IntegrationStatus.UNAVAILABLE,
                "O Portal Único está indisponível no momento.");
    }

    private SiscomexAccess access(UUID org) {
        return credentials.access(org).orElseThrow(() -> IntegrationException.upstream(
                IntegrationStatus.NOT_CONFIGURED,
                "Cadastre as chaves de acesso do Portal Único Siscomex antes de consultar."));
    }

    private JsonNode parse(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return mapper.readTree(body);
        } catch (Exception ex) {
            return TextNode.valueOf(body);
        }
    }

    static String numero(String raw, String message) {
        String v = raw == null ? "" : raw.trim().replaceAll("[\\s.-]", "");
        if (!NUMERO.matcher(v).matches()) {
            throw IntegrationException.validation(message);
        }
        return v.toUpperCase();
    }

    static String modeloCode(String raw) {
        String v = raw == null ? "" : raw.trim().toUpperCase();
        if (!MODELO.matcher(v).matches()) {
            throw IntegrationException.validation("Código de modelo de LPCO inválido (ex.: E00120).");
        }
        return v;
    }

    static String queryMessage(IntegrationStatus s, int http) {
        return switch (s) {
            case INVALID_CREDENTIALS -> "O Portal Único recusou a sessão. Revise as chaves de acesso.";
            case UNAUTHORIZED -> "O perfil informado não tem permissão para esta consulta no Portal Único.";
            case RATE_LIMITED -> "O Portal Único limitou as consultas desta credencial. Tente mais tarde.";
            case UNAVAILABLE -> "O Portal Único está indisponível no momento (HTTP " + http + ").";
            default -> "O Portal Único não respondeu como esperado (HTTP " + http + ").";
        };
    }

    private static void sleep(long ms) {
        if (ms <= 0) {
            return;
        }
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }
}