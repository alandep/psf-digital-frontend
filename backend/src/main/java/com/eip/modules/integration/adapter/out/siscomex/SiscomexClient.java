package com.eip.modules.integration.adapter.out.siscomex;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.IntegrationStatus;
import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.port.out.SiscomexPort;

import lombok.extern.slf4j.Slf4j;

/**
 * Cliente HTTP do Portal Unico Siscomex. Hosts por ambiente em
 * {@code eip.integration.siscomex.*} (padrao VALIDATION no application.yml).
 * Timeouts 3 s (conexao) e 8 s (leitura). GET e idempotente e tem ate 2 tentativas
 * (502/503/504 ou falha de E/S, com backoff curto); a autenticacao NUNCA e repetida.
 * Nunca registra headers, segredo, JWT ou CSRF. Nenhum metodo de escrita nos
 * orgaos existe aqui.
 */
@Slf4j
@Component
public class SiscomexClient implements SiscomexPort {

    static final String AUTH_PATH = "/portal/api/autenticar/chave-acesso";
    private static final Pattern SAFE_PATH = Pattern.compile("^/[A-Za-z0-9/_.\\-?=&%]*$");
    private static final long BACKOFF_MS = 250;

    private final RestClient client;
    private final String productionUrl;
    private final String validationUrl;

    public SiscomexClient(
            @Value("${eip.integration.siscomex.production-url:https://portalunico.siscomex.gov.br}") String productionUrl,
            @Value("${eip.integration.siscomex.validation-url:https://val.portalunico.siscomex.gov.br}") String validationUrl,
            @Value("${eip.integration.siscomex.connect-timeout:3s}") Duration connectTimeout,
            @Value("${eip.integration.siscomex.read-timeout:8s}") Duration readTimeout) {
        this.productionUrl = trim(productionUrl);
        this.validationUrl = trim(validationUrl);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().requestFactory(factory)
                .defaultHeader(HttpHeaders.USER_AGENT, "EIP-Backend/1.0").build();
    }

    @Override
    public AuthResponse authenticate(SiscomexEnvironment env, String roleType, String clientId, String clientSecret) {
        try {
            return client.post().uri(URI.create(host(env) + AUTH_PATH))
                    .header("Client-Id", clientId)
                    .header("Client-Secret", clientSecret)
                    .header("Role-Type", roleType)
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((req, res) -> new AuthResponse(res.getStatusCode().value(),
                            res.getHeaders().getFirst("Set-Token"),
                            res.getHeaders().getFirst("X-CSRF-Token"), body(res.getBody())), true);
        } catch (RuntimeException ex) {
            throw translate(ex);
        }
    }

    @Override
    public ApiResponse probe(SiscomexEnvironment env) {
        try {
            return client.post().uri(URI.create(host(env) + AUTH_PATH))
                    .accept(MediaType.APPLICATION_JSON)
                    .exchange((req, res) -> new ApiResponse(res.getStatusCode().value(), body(res.getBody()),
                            null), true);
        } catch (RuntimeException ex) {
            throw translate(ex);
        }
    }

    @Override
    public ApiResponse get(SiscomexEnvironment env, String path, String jwt, String csrf) {
        if (path == null || !SAFE_PATH.matcher(path).matches()) {
            throw IntegrationException.validation("Caminho de consulta inválido.");
        }
        URI uri = URI.create(host(env) + path);
        RuntimeException last = null;
        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                ApiResponse r = client.get().uri(uri)
                        .header(HttpHeaders.AUTHORIZATION, jwt) // JWT cru, sem "Bearer"
                        .header("X-CSRF-Token", csrf == null ? "" : csrf)
                        .accept(MediaType.APPLICATION_JSON)
                        .exchange((req, res) -> new ApiResponse(res.getStatusCode().value(), body(res.getBody()),
                                res.getHeaders().getFirst("X-CSRF-Token")), true);
                if (attempt == 1 && (r.status() == 502 || r.status() == 503 || r.status() == 504)) {
                    pause();
                    continue;
                }
                return r;
            } catch (RuntimeException ex) {
                last = ex;
                if (attempt == 1) {
                    pause();
                }
            }
        }
        throw translate(last);
    }

    private String host(SiscomexEnvironment env) {
        return env == SiscomexEnvironment.PRODUCTION ? productionUrl : validationUrl;
    }

    private static String body(java.io.InputStream in) throws IOException {
        return in == null ? "" : StreamUtils.copyToString(in, StandardCharsets.UTF_8);
    }

    private static void pause() {
        try {
            Thread.sleep(BACKOFF_MS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private static String trim(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static IntegrationException translate(RuntimeException ex) {
        if (ex instanceof IntegrationException ie) {
            return ie;
        }
        if (isTimeout(ex)) {
            return IntegrationException.upstream(IntegrationStatus.TIMEOUT,
                    "O Portal Único não respondeu a tempo.");
        }
        log.warn("Falha de transporte no Portal Unico: {}", ex.getClass().getSimpleName());
        return IntegrationException.upstream(IntegrationStatus.UNAVAILABLE,
                "Não foi possível conectar ao Portal Único.");
    }

    private static boolean isTimeout(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof SocketTimeoutException || c instanceof java.net.http.HttpTimeoutException) {
                return true;
            }
            if (c instanceof ResourceAccessException || c instanceof IOException) {
                String m = c.getMessage();
                if (m != null && m.toLowerCase().contains("timed out")) {
                    return true;
                }
            }
        }
        return false;
    }
}