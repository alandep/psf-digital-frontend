package com.eip.modules.integration.adapter.out.siscomex;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.integration.application.SiscomexAccess;
import com.eip.modules.integration.application.SiscomexTokenManager;
import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.port.out.SiscomexPort.ApiResponse;
import com.eip.modules.integration.domain.port.out.SiscomexPort.AuthResponse;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Contract test against a local HTTP server that behaves like the Portal Unico
 * (the real portal requires credentials and is never called from tests).
 */
class SiscomexClientContractTest {

    private record Seen(String method, String path, String authorization, String csrf, String clientId,
            String clientSecret, String roleType) {
    }

    private HttpServer server;
    private SiscomexClient client;
    private final List<Seen> seen = new CopyOnWriteArrayList<>();
    private volatile Function<HttpExchange, Integer> handler = x -> 200;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            seen.add(new Seen(x.getRequestMethod(), x.getRequestURI().getPath(),
                    x.getRequestHeaders().getFirst("Authorization"), x.getRequestHeaders().getFirst("X-CSRF-Token"),
                    x.getRequestHeaders().getFirst("Client-Id"), x.getRequestHeaders().getFirst("Client-Secret"),
                    x.getRequestHeaders().getFirst("Role-Type")));
            int status = handler.apply(x);
            reply(x, status, "{\"status\":" + status + "}");
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        client = new SiscomexClient(url, url, Duration.ofSeconds(1), Duration.ofMillis(600));
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static void reply(HttpExchange x, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().add("Content-Type", "application/json");
        x.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = x.getResponseBody()) {
            os.write(bytes);
        }
    }

    @Test
    void authenticatesWithChaveAcessoHeadersAndReadsTokens() {
        handler = x -> {
            x.getResponseHeaders().add("Set-Token", "jwt-cru");
            x.getResponseHeaders().add("X-CSRF-Token", "csrf-1");
            return 200;
        };
        AuthResponse r = client.authenticate(SiscomexEnvironment.VALIDATION, "IMPEXP", "meu-id", "meu-segredo");

        assertThat(r.status()).isEqualTo(200);
        assertThat(r.jwt()).isEqualTo("jwt-cru");
        assertThat(r.csrf()).isEqualTo("csrf-1");
        Seen s = seen.get(0);
        assertThat(s.method()).isEqualTo("POST");
        assertThat(s.path()).isEqualTo("/portal/api/autenticar/chave-acesso");
        assertThat(s.clientId()).isEqualTo("meu-id");
        assertThat(s.clientSecret()).isEqualTo("meu-segredo");
        assertThat(s.roleType()).isEqualTo("IMPEXP");
        assertThat(r.toString()).doesNotContain("jwt-cru").doesNotContain("csrf-1");
    }

    @Test
    void authenticatedGetSendsRawJwtWithoutBearerAndCsrf() {
        handler = x -> 200;
        ApiResponse r = client.get(SiscomexEnvironment.PRODUCTION, "/talpco/api/ext/lpco/modelo/E00120", "jwt-cru", "csrf-9");
        assertThat(r.status()).isEqualTo(200);
        Seen s = seen.get(0);
        assertThat(s.method()).isEqualTo("GET");
        assertThat(s.path()).isEqualTo("/talpco/api/ext/lpco/modelo/E00120");
        assertThat(s.authorization()).isEqualTo("jwt-cru");
        assertThat(s.csrf()).isEqualTo("csrf-9");
    }

    @Test
    void probeWithoutHeadersReturns422AsReachability() {
        handler = x -> 422;
        ApiResponse r = client.probe(SiscomexEnvironment.VALIDATION);
        assertThat(r.status()).isEqualTo(422);
        assertThat(seen.get(0).clientId()).isNull();
    }

    @Test
    void errorStatusesComeBackAsValuesAndAuthenticationIsNeverRetried() {
        for (int status : new int[] {401, 403, 422, 429, 500, 503}) {
            seen.clear();
            handler = x -> status;
            AuthResponse r = client.authenticate(SiscomexEnvironment.VALIDATION, "IMPEXP", "id", "secret");
            assertThat(r.status()).isEqualTo(status);
            assertThat(r.jwt()).isNull();
            assertThat(seen).as("sem retry de autenticacao para %d", status).hasSize(1);
        }
    }

    @Test
    void getRetriesOnceOnTransient5xxButNotOn4xx() {
        AtomicInteger n = new AtomicInteger();
        handler = x -> n.incrementAndGet() == 1 ? 503 : 200;
        assertThat(client.get(SiscomexEnvironment.VALIDATION, "/x", "j", "c").status()).isEqualTo(200);
        assertThat(seen).hasSize(2);

        seen.clear();
        handler = x -> 429;
        assertThat(client.get(SiscomexEnvironment.VALIDATION, "/x", "j", "c").status()).isEqualTo(429);
        assertThat(seen).hasSize(1);

        seen.clear();
        handler = x -> 500;
        assertThat(client.get(SiscomexEnvironment.VALIDATION, "/x", "j", "c").status()).isEqualTo(500);
        assertThat(seen).as("500 nao e retentado, so 502/503/504").hasSize(1);
    }

    @Test
    void readTimeoutBecomesTimeoutStatus() {
        handler = x -> {
            try {
                Thread.sleep(1500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return 200;
        };
        assertThatThrownBy(() -> client.authenticate(SiscomexEnvironment.VALIDATION, "IMPEXP", "id", "secret"))
                .isInstanceOf(IntegrationException.class)
                .satisfies(e -> {
                    assertThat(((IntegrationException) e).code()).isEqualTo("TIMEOUT");
                    assertThat(((IntegrationException) e).httpStatus()).isEqualTo(503);
                });
        assertThat(seen).as("autenticacao com timeout nao e repetida").hasSize(1);
    }

    @Test
    void connectionRefusedBecomesUnavailable() {
        server.stop(0);
        assertThatThrownBy(() -> client.probe(SiscomexEnvironment.VALIDATION))
                .isInstanceOf(IntegrationException.class)
                .satisfies(e -> assertThat(((IntegrationException) e).code()).isEqualTo("UNAVAILABLE"));
    }

    @Test
    void rejectsUnsafePaths() {
        assertThatThrownBy(() -> client.get(SiscomexEnvironment.VALIDATION, "http://evil/x", "j", "c"))
                .isInstanceOf(IntegrationException.class);
        assertThatThrownBy(() -> client.get(SiscomexEnvironment.VALIDATION, "/x\r\nX-Evil: 1", "j", "c"))
                .isInstanceOf(IntegrationException.class);
        assertThat(seen).isEmpty();
    }

    @Test
    void tokenManagerOverRealHttpReauthenticatesAfter401WithinRules() {
        AtomicInteger auths = new AtomicInteger();
        handler = x -> {
            if (x.getRequestURI().getPath().endsWith("/chave-acesso")) {
                int n = auths.incrementAndGet();
                x.getResponseHeaders().add("Set-Token", "jwt-" + n);
                x.getResponseHeaders().add("X-CSRF-Token", "csrf-" + n);
                return 200;
            }
            return "jwt-1".equals(x.getRequestHeaders().getFirst("Authorization")) ? 401 : 200;
        };
        SiscomexTokenManager manager = new SiscomexTokenManager(client, Duration.ZERO);
        SiscomexAccess access = new SiscomexAccess(java.util.UUID.randomUUID(), 1, SiscomexEnvironment.VALIDATION,
                "IMPEXP", "id", "secret");
        ApiResponse r = manager.get(access, "/talpco/api/ext/lpco/modelo/E00120");
        assertThat(r.status()).isEqualTo(200);
        assertThat(auths.get()).isEqualTo(2);
    }
}