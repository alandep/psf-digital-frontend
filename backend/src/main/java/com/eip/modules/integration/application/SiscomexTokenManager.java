package com.eip.modules.integration.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.IntegrationStatus;
import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.model.SiscomexSession;
import com.eip.modules.integration.domain.port.out.SiscomexPort;
import com.eip.modules.integration.domain.port.out.SiscomexPort.ApiResponse;
import com.eip.modules.integration.domain.port.out.SiscomexPort.AuthResponse;

import lombok.extern.slf4j.Slf4j;

/**
 * Sessoes do Portal Unico em memoria. Chave = (organizacao, versao da credencial,
 * perfil, ambiente). Um lock por chave impede autenticacoes simultaneas; a mesma
 * credencial nunca autentica duas vezes em menos de {@code min-auth-interval}
 * (60 s, inclusive quando a tentativa anterior falhou); o X-CSRF-Token e
 * renovado com o header de cada resposta; 401 provoca UMA reautenticacao
 * (sujeita ao intervalo minimo). Nunca registra segredo, JWT ou CSRF.
 */
@Slf4j
@Component
public class SiscomexTokenManager {

    /** CSRF vale 60 min: a sessao e tratada como vencida um pouco antes. */
    static final Duration SESSION_TTL = Duration.ofMinutes(55);

    private record Key(UUID organizationId, int credentialVersion, String roleType,
            SiscomexEnvironment environment) {
    }

    private static final class Slot {
        final ReentrantLock lock = new ReentrantLock();
        volatile SiscomexSession session;
        volatile Instant lastAuthAt;
        volatile IntegrationException lastFailure;
    }

    private final SiscomexPort port;
    private final Clock clock;
    private final Duration minAuthInterval;
    private final Map<Key, Slot> slots = new ConcurrentHashMap<>();

    @Autowired
    public SiscomexTokenManager(SiscomexPort port,
            @Value("${eip.integration.siscomex.min-auth-interval:60s}") Duration minAuthInterval) {
        this(port, Clock.systemUTC(), minAuthInterval);
    }

    public SiscomexTokenManager(SiscomexPort port, Clock clock, Duration minAuthInterval) {
        this.port = port;
        this.clock = clock;
        this.minAuthInterval = minAuthInterval;
    }

    /** GET autenticado com cache de sessao e reautenticacao unica em 401. */
    public ApiResponse get(SiscomexAccess access, String path) {
        Slot slot = slot(access);
        SiscomexSession session = ensure(access, slot, null);
        ApiResponse response = port.get(access.environment(), path, session.jwt(), session.csrf());
        renewCsrf(slot, session, response.csrf());
        if (response.status() == 401) {
            SiscomexSession fresh = ensure(access, slot, session);
            response = port.get(access.environment(), path, fresh.jwt(), fresh.csrf());
            renewCsrf(slot, fresh, response.csrf());
        }
        return response;
    }

    /** Garante uma sessao valida (autentica se preciso). Lanca {@link IntegrationException} se falhar. */
    public SiscomexSession session(SiscomexAccess access) {
        return ensure(access, slot(access), null);
    }

    /** Descarta todas as sessoes da organizacao (credencial salva ou removida). */
    public void invalidate(UUID organizationId) {
        slots.keySet().removeIf(k -> k.organizationId().equals(organizationId));
    }

    private Slot slot(SiscomexAccess a) {
        return slots.computeIfAbsent(
                new Key(a.organizationId(), a.version(), a.roleType(), a.environment()), k -> new Slot());
    }

    private boolean usable(SiscomexSession s) {
        return s != null && s.authenticatedAt().plus(SESSION_TTL).isAfter(clock.instant());
    }

    private SiscomexSession ensure(SiscomexAccess a, Slot slot, SiscomexSession stale) {
        SiscomexSession current = slot.session;
        if (usable(current) && !sameSession(current, stale)) {
            return current;
        }
        slot.lock.lock();
        try {
            current = slot.session;
            if (usable(current) && !sameSession(current, stale)) {
                return current; // outra thread acabou de autenticar
            }
            Instant now = clock.instant();
            Instant last = slot.lastAuthAt;
            if (last != null && now.isBefore(last.plus(minAuthInterval))) {
                if (slot.lastFailure != null) {
                    throw slot.lastFailure; // mesma falha, sem nova chamada ao Portal
                }
                throw IntegrationException.upstream(IntegrationStatus.RATE_LIMITED,
                        "Nova autenticação no Portal Único só é permitida após "
                                + minAuthInterval.toSeconds() + " s da anterior. Tente novamente em instantes.");
            }
            slot.lastAuthAt = now;
            slot.session = null;
            slot.lastFailure = null;
            AuthResponse r;
            try {
                r = port.authenticate(a.environment(), a.roleType(), a.clientId(), a.clientSecret());
            } catch (IntegrationException transport) {
                slot.lastFailure = transport;
                throw transport;
            }
            if (r.status() != 200) {
                IntegrationStatus status = SiscomexStatusMapper.forAuthentication(r.status());
                log.info("Autenticacao Siscomex recusada (org={}, http={})", a.organizationId(), r.status());
                IntegrationException failure = IntegrationException.upstream(status, authMessage(status), r.status());
                slot.lastFailure = failure;
                throw failure;
            }
            if (r.jwt() == null || r.jwt().isBlank()) {
                throw IntegrationException.upstream(IntegrationStatus.UNAVAILABLE,
                        "O Portal Único autenticou, mas não devolveu o token de sessão.");
            }
            SiscomexSession fresh = new SiscomexSession(r.jwt(), r.csrf(), now);
            slot.session = fresh;
            return fresh;
        } finally {
            slot.lock.unlock();
        }
    }

    private static boolean sameSession(SiscomexSession current, SiscomexSession stale) {
        return stale != null && current != null && current.jwt().equals(stale.jwt());
    }

    private void renewCsrf(Slot slot, SiscomexSession used, String newCsrf) {
        if (newCsrf == null || newCsrf.isBlank()) {
            return;
        }
        synchronized (slot) {
            SiscomexSession cur = slot.session;
            if (cur != null && cur.jwt().equals(used.jwt())) {
                slot.session = cur.withCsrf(newCsrf);
            }
        }
    }

    static String authMessage(IntegrationStatus status) {
        return switch (status) {
            case INVALID_CREDENTIALS -> "O Portal Único recusou as credenciais ou o perfil informado.";
            case UNAUTHORIZED -> "As credenciais não têm permissão para o perfil solicitado.";
            case RATE_LIMITED -> "O Portal Único limitou as requisições. Tente novamente em instantes.";
            default -> "O Portal Único está indisponível no momento.";
        };
    }
}