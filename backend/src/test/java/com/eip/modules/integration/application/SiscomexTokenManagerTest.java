package com.eip.modules.integration.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.model.SiscomexSession;
import com.eip.modules.integration.domain.port.out.SiscomexPort;

/** Tests the token manager against a port implementation scripted by the test. */
class SiscomexTokenManagerTest {

    private static final class MutableClock extends Clock {
        private volatile Instant now = Instant.parse("2026-11-24T10:00:00Z");

        void advance(Duration d) {
            now = now.plus(d);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private static final class ScriptedPort implements SiscomexPort {
        final AtomicInteger auths = new AtomicInteger();
        final List<String> authorizations = Collections.synchronizedList(new ArrayList<>());
        final List<String> csrfs = Collections.synchronizedList(new ArrayList<>());
        volatile Function<Integer, AuthResponse> auth = n -> new AuthResponse(200, "jwt-" + n, "csrf-" + n, "");
        volatile Function<String, ApiResponse> get = jwt -> new ApiResponse(200, "{}", null);
        volatile long authDelayMs;

        @Override
        public AuthResponse authenticate(SiscomexEnvironment env, String role, String id, String secret) {
            int n = auths.incrementAndGet();
            if (authDelayMs > 0) {
                try {
                    Thread.sleep(authDelayMs);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return auth.apply(n);
        }

        @Override
        public ApiResponse probe(SiscomexEnvironment env) {
            return new ApiResponse(422, "", null);
        }

        @Override
        public ApiResponse get(SiscomexEnvironment env, String path, String jwt, String csrf) {
            authorizations.add(jwt);
            csrfs.add(csrf);
            return get.apply(jwt);
        }
    }

    private static final UUID ORG = UUID.randomUUID();

    private static SiscomexAccess access(int version) {
        return new SiscomexAccess(ORG, version, SiscomexEnvironment.VALIDATION, "IMPEXP", "id", "secret");
    }

    @Test
    void cachesSessionSendsRawJwtAndRenewsCsrfFromEveryResponse() {
        ScriptedPort port = new ScriptedPort();
        AtomicInteger calls = new AtomicInteger();
        port.get = jwt -> new SiscomexPort.ApiResponse(200, "{}", "csrf-renovado-" + calls.incrementAndGet());
        SiscomexTokenManager m = new SiscomexTokenManager(port, new MutableClock(), Duration.ofSeconds(60));

        m.get(access(1), "/talpco/api/ext/lpco/modelo/E00120");
        m.get(access(1), "/talpco/api/ext/lpco/modelo/E00120");
        m.get(access(1), "/talpco/api/ext/lpco/modelo/E00120");

        assertThat(port.auths.get()).isEqualTo(1);
        assertThat(port.authorizations).containsOnly("jwt-1"); // JWT cru, sem Bearer
        assertThat(port.csrfs).containsExactly("csrf-1", "csrf-renovado-1", "csrf-renovado-2");
    }

    @Test
    void concurrentCallersShareASingleAuthentication() throws Exception {
        ScriptedPort port = new ScriptedPort();
        port.authDelayMs = 150;
        SiscomexTokenManager m = new SiscomexTokenManager(port, new MutableClock(), Duration.ofSeconds(60));
        int threads = 24;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                go.await();
                return m.get(access(1), "/x").status();
            }));
        }
        go.countDown();
        for (Future<Integer> f : futures) {
            assertThat(f.get()).isEqualTo(200);
        }
        pool.shutdownNow();
        assertThat(port.auths.get()).isEqualTo(1);
    }

    @Test
    void reauthenticatesOn401ButNeverWithinTheMinimumWindow() {
        MutableClock clock = new MutableClock();
        ScriptedPort port = new ScriptedPort();
        port.get = jwt -> jwt.equals("jwt-1") ? new SiscomexPort.ApiResponse(401, "", null)
                : new SiscomexPort.ApiResponse(200, "{}", null);
        SiscomexTokenManager m = new SiscomexTokenManager(port, clock, Duration.ofSeconds(60));

        // 1st auth, then 401, then the re-authentication is blocked: same credential authenticated < 60 s ago.
        assertThatThrownBy(() -> m.get(access(1), "/x")).isInstanceOf(IntegrationException.class)
                .extracting(e -> ((IntegrationException) e).code()).isEqualTo("RATE_LIMITED");
        assertThat(port.auths.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(61));
        assertThat(m.get(access(1), "/x").status()).isEqualTo(200);
        assertThat(port.auths.get()).isEqualTo(2);
        assertThat(port.authorizations).containsExactly("jwt-1", "jwt-1", "jwt-2");
    }

    @Test
    void rejectedCredentialIsNotRetriedWithinWindowAndReportsTheSameFailure() {
        MutableClock clock = new MutableClock();
        ScriptedPort port = new ScriptedPort();
        port.auth = n -> new SiscomexPort.AuthResponse(422, null, null, "credencial invalida");
        SiscomexTokenManager m = new SiscomexTokenManager(port, clock, Duration.ofSeconds(60));

        assertThatThrownBy(() -> m.session(access(1))).isInstanceOf(IntegrationException.class)
                .extracting(e -> ((IntegrationException) e).code()).isEqualTo("INVALID_CREDENTIALS");
        clock.advance(Duration.ofSeconds(10));
        assertThatThrownBy(() -> m.session(access(1))).isInstanceOf(IntegrationException.class)
                .extracting(e -> ((IntegrationException) e).code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(port.auths.get()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(60));
        assertThatThrownBy(() -> m.session(access(1))).isInstanceOf(IntegrationException.class);
        assertThat(port.auths.get()).isEqualTo(2);
    }

    @Test
    void newCredentialVersionOrInvalidationGetsAFreshSession() {
        ScriptedPort port = new ScriptedPort();
        SiscomexTokenManager m = new SiscomexTokenManager(port, new MutableClock(), Duration.ofSeconds(60));
        m.session(access(1));
        m.session(access(2)); // PUT bumps the version: different key, does not inherit the 60 s window
        assertThat(port.auths.get()).isEqualTo(2);
        m.invalidate(ORG);
        m.session(access(2));
        assertThat(port.auths.get()).isEqualTo(3);
    }

    @Test
    void sessionExpiresBeforeCsrfValidityEnds() {
        MutableClock clock = new MutableClock();
        ScriptedPort port = new ScriptedPort();
        SiscomexTokenManager m = new SiscomexTokenManager(port, clock, Duration.ofSeconds(60));
        m.session(access(1));
        clock.advance(Duration.ofMinutes(56));
        m.session(access(1));
        assertThat(port.auths.get()).isEqualTo(2);
    }

    @Test
    void toStringsDoNotLeakTokensOrSecrets() {
        SiscomexSession s = new SiscomexSession("JWT-SECRETO", "CSRF-SECRETO", Instant.now());
        assertThat(s.toString()).doesNotContain("JWT-SECRETO").doesNotContain("CSRF-SECRETO");
        assertThat(access(1).toString()).doesNotContain("secret");
    }
}
