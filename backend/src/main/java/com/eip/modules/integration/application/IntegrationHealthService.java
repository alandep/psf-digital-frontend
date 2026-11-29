package com.eip.modules.integration.application;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.integration.application.IntegrationViews.StatusView;
import com.eip.modules.integration.domain.model.AuthMethod;
import com.eip.modules.integration.domain.model.Capability;
import com.eip.modules.integration.domain.model.CheckResult;
import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.IntegrationProvider;
import com.eip.modules.integration.domain.model.IntegrationStatus;
import com.eip.modules.integration.domain.model.Layer;
import com.eip.modules.integration.domain.model.LayerResult;
import com.eip.modules.integration.domain.model.PtaxMoeda;
import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.model.StoredCredential;
import com.eip.modules.integration.domain.port.out.BacenPort;
import com.eip.modules.integration.domain.port.out.CheckResultPort;
import com.eip.modules.integration.domain.port.out.CredentialPort;
import com.eip.modules.integration.domain.port.out.SecurityAuditPort;
import com.eip.modules.integration.domain.port.out.SiscomexPort;
import com.eip.modules.integration.domain.port.out.SiscomexPort.ApiResponse;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Testes em camadas (CONNECTIVITY, AUTHENTICATION, AUTHORIZATION, FUNCTIONAL) e
 * leitura do ultimo resultado salvo. Ler status nunca chama orgao externo e nao
 * depende de RBAC de tela nem do modo de licenca (so exige sessao autenticada).
 * O MAPA nao tem credencial propria: herda o resultado do Siscomex.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IntegrationHealthService {

    /** Siscomex/MAPA so sao retestados por {@link #refresh} se o ultimo teste for mais antigo que isto. */
    static final Duration STALE_AFTER = Duration.ofMinutes(5);
    /** Modelo de LPCO do MAPA usado como prova funcional (nunca /lpco/api). */
    static final String FUNCTIONAL_PATH = "/talpco/api/ext/lpco/modelo/E00120";
    public static final String EVENT_TESTED = "INTEGRATION_TESTED";

    private final SiscomexCredentialService credentials;
    private final CredentialPort credentialPort;
    private final CheckResultPort results;
    private final SiscomexPort siscomex;
    private final SiscomexTokenManager tokens;
    private final BacenPort bacen;
    private final SecurityAuditPort audit;

    private record Outcome(IntegrationStatus status, String message) {
    }

    // ------------------------------------------------------------------ leitura

    /** Ultimo resultado salvo dos tres provedores; sem chamada externa. */
    public List<StatusView> status(UUID org) {
        StatusView sis = siscomexView(org);
        return List.of(sis, mapaFrom(sis), bacenView(org));
    }

    /** Testa o BACEN ao vivo e retesta Siscomex/MAPA so se o ultimo teste tem mais de 5 min. */
    public List<StatusView> refresh(UUID org, UUID user) {
        testBacen(org, user);
        Optional<StoredCredential> cred = credentialPort.find(org);
        if (cred.isPresent()) {
            Optional<CheckResult> last = results.latest(org, IntegrationProvider.SISCOMEX);
            boolean stale = last.isEmpty()
                    || !java.util.Objects.equals(last.get().credentialVersion(), cred.get().version())
                    || last.get().testedAt().isBefore(Instant.now().minus(STALE_AFTER));
            if (stale) {
                testSiscomex(org, user);
            }
        }
        return status(org);
    }

    // ------------------------------------------------------------------ testes ao vivo

    public StatusView test(UUID org, UUID user, String ip, IntegrationProvider provider) {
        StatusView view;
        switch (provider) {
            case SISCOMEX -> {
                testSiscomex(org, user);
                view = siscomexView(org);
            }
            case MAPA -> {
                testSiscomex(org, user);
                view = mapaFrom(siscomexView(org));
                results.save(org, toResult(view, null, user));
            }
            case BACEN -> {
                testBacen(org, user);
                view = bacenView(org);
            }
            default -> throw IntegrationException.validation("Provedor desconhecido.");
        }
        audit.record(user, org, EVENT_TESTED, ip);
        return view;
    }

    private CheckResult testBacen(UUID org, UUID user) {
        long t0 = System.nanoTime();
        List<LayerResult> layers = new ArrayList<>();
        IntegrationStatus status;
        String message;
        try {
            List<PtaxMoeda> moedas = bacen.moedas();
            layers.add(LayerResult.ok(Layer.CONNECTIVITY, 200, "API PTAX acessível"));
            if (moedas.isEmpty()) {
                layers.add(LayerResult.failed(Layer.FUNCTIONAL, 200, "A lista de moedas veio vazia"));
                status = IntegrationStatus.UNAVAILABLE;
                message = "A API PTAX respondeu sem moedas.";
            } else {
                layers.add(LayerResult.ok(Layer.FUNCTIONAL, 200, moedas.size() + " moedas publicadas"));
                status = IntegrationStatus.CONNECTED;
                message = "API PTAX respondeu com " + moedas.size() + " moedas.";
            }
        } catch (IntegrationException ex) {
            status = statusOf(ex);
            message = ex.getMessage();
            layers.add(LayerResult.failed(Layer.CONNECTIVITY, ex.upstreamHttp(), message));
            layers.add(LayerResult.skipped(Layer.FUNCTIONAL, "Não executada"));
        }
        boolean connected = status == IntegrationStatus.CONNECTED;
        List<Capability> caps = List.of(
                new Capability("Cotação PTAX do dia", connected, null),
                new Capability("Histórico PTAX (até 31 dias)", connected, null),
                new Capability("Lista de moedas", connected, null));
        CheckResult r = new CheckResult(IntegrationProvider.BACEN, status, "PUBLICO", AuthMethod.PUBLICA,
                elapsedMs(t0), message, layers, caps, null, Instant.now(), user);
        results.save(org, r);
        return r;
    }

    private CheckResult testSiscomex(UUID org, UUID user) {
        long t0 = System.nanoTime();
        Optional<StoredCredential> stored = credentialPort.find(org);
        SiscomexEnvironment env = stored.map(StoredCredential::environment).orElse(SiscomexEnvironment.VALIDATION);
        List<LayerResult> layers = new ArrayList<>();
        IntegrationStatus status;
        String message;

        IntegrationStatus unreachable = connectivity(env, layers);
        if (stored.isEmpty()) {
            status = IntegrationStatus.NOT_CONFIGURED;
            message = "Credenciais do Portal Único não configuradas.";
            skip(layers, Layer.AUTHENTICATION, Layer.AUTHORIZATION, Layer.FUNCTIONAL);
        } else if (unreachable != null) {
            status = unreachable;
            message = layers.get(0).message();
            skip(layers, Layer.AUTHENTICATION, Layer.AUTHORIZATION, Layer.FUNCTIONAL);
        } else {
            Outcome o = authenticatedChecks(org, layers);
            status = o.status();
            message = o.message();
        }
        CheckResult r = new CheckResult(IntegrationProvider.SISCOMEX, status,
                stored.map(c -> c.environment().name()).orElse(null), AuthMethod.CHAVE_ACESSO, elapsedMs(t0),
                message, layers, siscomexCapabilities(layers), stored.map(StoredCredential::version).orElse(null),
                Instant.now(), user);
        results.save(org, r);
        return r;
    }

    private IntegrationStatus connectivity(SiscomexEnvironment env, List<LayerResult> layers) {
        try {
            ApiResponse p = siscomex.probe(env);
            if (p.status() >= 500) {
                layers.add(LayerResult.failed(Layer.CONNECTIVITY, p.status(),
                        "O Portal Único respondeu HTTP " + p.status() + "."));
                return IntegrationStatus.UNAVAILABLE;
            }
            if (p.status() == 429) {
                layers.add(LayerResult.failed(Layer.CONNECTIVITY, 429, "O Portal Único limitou as requisições."));
                return IntegrationStatus.RATE_LIMITED;
            }
            layers.add(LayerResult.ok(Layer.CONNECTIVITY, p.status(), "Portal acessível"));
            return null;
        } catch (IntegrationException ex) {
            layers.add(LayerResult.failed(Layer.CONNECTIVITY, ex.upstreamHttp(), ex.getMessage()));
            return statusOf(ex);
        }
    }

    private Outcome authenticatedChecks(UUID org, List<LayerResult> layers) {
        SiscomexAccess access;
        try {
            access = credentials.access(org).orElseThrow();
        } catch (RuntimeException ex) {
            String msg = "Não foi possível ler a credencial armazenada; salve-a novamente.";
            layers.add(LayerResult.failed(Layer.AUTHENTICATION, null, msg));
            skip(layers, Layer.AUTHORIZATION, Layer.FUNCTIONAL);
            return new Outcome(IntegrationStatus.INVALID_CREDENTIALS, msg);
        }
        try {
            tokens.session(access);
            layers.add(LayerResult.ok(Layer.AUTHENTICATION, 200, "Autenticado no Portal Único"));
        } catch (IntegrationException ex) {
            layers.add(LayerResult.failed(Layer.AUTHENTICATION, ex.upstreamHttp(), ex.getMessage()));
            skip(layers, Layer.AUTHORIZATION, Layer.FUNCTIONAL);
            return new Outcome(statusOf(ex), ex.getMessage());
        }
        ApiResponse r;
        try {
            r = tokens.get(access, FUNCTIONAL_PATH);
        } catch (IntegrationException ex) {
            IntegrationStatus st = statusOf(ex);
            if (st == IntegrationStatus.INVALID_CREDENTIALS || st == IntegrationStatus.UNAUTHORIZED) {
                layers.add(LayerResult.failed(Layer.AUTHORIZATION, ex.upstreamHttp(), ex.getMessage()));
                skip(layers, Layer.FUNCTIONAL);
            } else {
                skip(layers, Layer.AUTHORIZATION);
                layers.add(LayerResult.failed(Layer.FUNCTIONAL, ex.upstreamHttp(), ex.getMessage()));
            }
            return new Outcome(st, ex.getMessage());
        }
        int h = r.status();
        IntegrationStatus st = SiscomexStatusMapper.forQuery(h);
        switch (st) {
            case CONNECTED -> {
                layers.add(LayerResult.ok(Layer.AUTHORIZATION, h, "Perfil autorizado"));
                layers.add(LayerResult.ok(Layer.FUNCTIONAL, h, "Consulta de modelo de LPCO respondeu"));
                return new Outcome(st, "Consulta autorizada realizada com sucesso.");
            }
            case INVALID_CREDENTIALS, UNAUTHORIZED -> {
                String msg = st == IntegrationStatus.UNAUTHORIZED
                        ? "O perfil informado não tem permissão para a consulta de teste."
                        : "O Portal Único recusou a sessão mesmo após nova autenticação.";
                layers.add(LayerResult.failed(Layer.AUTHORIZATION, h, msg));
                skip(layers, Layer.FUNCTIONAL);
                return new Outcome(st, msg);
            }
            case PARTIAL_SUPPORT -> {
                String msg = "Autenticado, mas a consulta de teste respondeu HTTP " + h + ".";
                layers.add(LayerResult.ok(Layer.AUTHORIZATION, h, "Perfil autorizado"));
                layers.add(LayerResult.failed(Layer.FUNCTIONAL, h, msg));
                return new Outcome(st, msg);
            }
            default -> {
                String msg = st == IntegrationStatus.RATE_LIMITED
                        ? "O Portal Único limitou as requisições. Tente novamente em instantes."
                        : "O Portal Único está indisponível no momento.";
                skip(layers, Layer.AUTHORIZATION);
                layers.add(LayerResult.failed(Layer.FUNCTIONAL, h, msg));
                return new Outcome(st, msg);
            }
        }
    }

    private static List<Capability> siscomexCapabilities(List<LayerResult> layers) {
        boolean authz = layerOk(layers, Layer.AUTHORIZATION);
        boolean func = layerOk(layers, Layer.FUNCTIONAL);
        return List.of(
                new Capability("Consulta de LPCO", func, null),
                new Capability("Consulta de DU-E", authz, authz ? "Mesma sessão autenticada; endpoint não exercitado no teste." : null),
                new Capability("Registro, retificação e cancelamento", false, "Fora do escopo: integração somente leitura."),
                new Capability("Autenticação por certificado (A1/mTLS)", false, "Pendente de autorização governamental."));
    }

    private static boolean layerOk(List<LayerResult> layers, Layer layer) {
        return layers.stream().anyMatch(l -> l.layer() == layer && Boolean.TRUE.equals(l.ok()));
    }

    private static void skip(List<LayerResult> layers, Layer... skipped) {
        for (Layer l : skipped) {
            layers.add(LayerResult.skipped(l, "Não executada"));
        }
    }

    // ------------------------------------------------------------------ views

    private StatusView siscomexView(UUID org) {
        IntegrationProvider p = IntegrationProvider.SISCOMEX;
        Optional<StoredCredential> cred = credentialPort.find(org);
        if (cred.isEmpty()) {
            // Mostra a camada de conectividade do ultimo teste feito sem credencial, se houver.
            Optional<CheckResult> probe = results.latest(org, p)
                    .filter(r -> r.status() == IntegrationStatus.NOT_CONFIGURED && r.credentialVersion() == null);
            return view(p, IntegrationStatus.NOT_CONFIGURED, null, false,
                    probe.map(CheckResult::testedAt).orElse(null), probe.map(CheckResult::latencyMs).orElse(null),
                    "Credenciais do Portal Único não configuradas.",
                    probe.map(CheckResult::layers).orElse(List.of()),
                    probe.map(CheckResult::capabilities).orElse(List.of()));
        }
        Optional<CheckResult> last = results.latest(org, p);
        if (last.isEmpty() || !java.util.Objects.equals(last.get().credentialVersion(), cred.get().version())) {
            return view(p, IntegrationStatus.NOT_TESTED, cred.get().environment().name(), true, null, null,
                    "Credenciais salvas. Execute o teste de conexão.", List.of(), List.of());
        }
        CheckResult r = last.get();
        return view(p, r.status(), r.environment(), true, r.testedAt(), r.latencyMs(), r.message(), r.layers(),
                r.capabilities());
    }

    private StatusView bacenView(UUID org) {
        IntegrationProvider p = IntegrationProvider.BACEN;
        return results.latest(org, p)
                .map(r -> view(p, r.status(), "PUBLICO", true, r.testedAt(), r.latencyMs(), r.message(),
                        r.layers(), r.capabilities()))
                .orElseGet(() -> view(p, IntegrationStatus.NOT_TESTED, "PUBLICO", true, null, null,
                        "API pública. Execute o teste de conexão.", List.of(), List.of()));
    }

    /** MAPA herda o Siscomex; com o Portal conectado so a consulta de LPCO esta coberta (suporte parcial). */
    StatusView mapaFrom(StatusView sis) {
        IntegrationStatus siscomexStatus = IntegrationStatus.valueOf(sis.status());
        boolean connected = siscomexStatus == IntegrationStatus.CONNECTED;
        IntegrationStatus status = connected ? IntegrationStatus.PARTIAL_SUPPORT : siscomexStatus;
        String message = connected
                ? "Consulta de LPCO do MAPA disponível via Portal Único. SHIVA/ePhyto e SIGVIG não têm API pública genérica."
                : "Depende do Siscomex: " + sis.message();
        List<Capability> caps = List.of(
                new Capability("Consulta de modelos de LPCO (E00120, E00104, E00105)", connected, null),
                new Capability("SHIVA / ePhyto", false, "Sem contrato público de API genérica."),
                new Capability("SIGVIG", false, "Sem contrato público de API genérica."));
        return view(IntegrationProvider.MAPA, status,
                sis.environment(), sis.configured(), sis.lastTestAt(), sis.latencyMs(), message, sis.layers(), caps);
    }

    private static StatusView view(IntegrationProvider p, IntegrationStatus status, String environment,
            boolean configured, Instant lastTestAt, Integer latencyMs, String message, List<LayerResult> layers,
            List<Capability> capabilities) {
        return new StatusView(p.name(), p.displayName(), p.description(), status.name(), status.label(),
                environment, p.authMethod().name(), p.authMethod().label(), configured, lastTestAt, latencyMs,
                message, p.dependsOn(), layers, capabilities);
    }

    private static CheckResult toResult(StatusView v, Integer credentialVersion, UUID user) {
        return new CheckResult(IntegrationProvider.valueOf(v.provider()), IntegrationStatus.valueOf(v.status()),
                v.environment(), AuthMethod.valueOf(v.authMethod()), v.latencyMs(), v.message(), v.layers(),
                v.capabilities(), credentialVersion, Instant.now(), user);
    }

    // ------------------------------------------------------------------ util

    static IntegrationStatus statusOf(IntegrationException ex) {
        try {
            return IntegrationStatus.valueOf(ex.code());
        } catch (IllegalArgumentException e) {
            return IntegrationStatus.UNAVAILABLE;
        }
    }

    private static int elapsedMs(long startNanos) {
        return (int) ((System.nanoTime() - startNanos) / 1_000_000L);
    }
}