package com.eip.modules.integration.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.eip.modules.integration.application.SiscomexQueryService.ModeloView;
import com.eip.modules.integration.application.SiscomexQueryService.QueryView;
import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.SiscomexEnvironment;
import com.eip.modules.integration.domain.port.out.SecurityAuditPort;
import com.eip.modules.integration.domain.port.out.SiscomexPort;
import com.eip.modules.integration.domain.port.out.SiscomexPort.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
/** Consultas de leitura: caminhos oficiais, validacao de entrada, retry e mapeamento de falhas. */
class SiscomexQueryServiceTest {
    private static final UUID ORG = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final SiscomexAccess ACCESS = new SiscomexAccess(ORG, 1, SiscomexEnvironment.VALIDATION,
            "IMPEXP", "client-id-secreto", "client-secret-secreto");
    private static final class Port implements SiscomexPort {
        final List<String> paths = Collections.synchronizedList(new ArrayList<>());
        volatile Function<String, ApiResponse> get = p -> new ApiResponse(200, "{\"ok\":true}", "csrf-2");
        @Override
        public AuthResponse authenticate(SiscomexEnvironment env, String role, String id, String secret) {
            return new AuthResponse(200, "jwt-1", "csrf-1", "");
        }
        @Override
        public ApiResponse probe(SiscomexEnvironment env) {
            return new ApiResponse(422, "", null);
        }
        @Override
        public ApiResponse get(SiscomexEnvironment env, String path, String jwt, String csrf) {
            paths.add(path);
            return get.apply(path);
        }
    }
    private Port port;
    private SiscomexCredentialService credentials;
    private SiscomexQueryService service;
    @BeforeEach
    void setUp() {
        port = new Port();
        credentials = mock(SiscomexCredentialService.class);
        when(credentials.access(ORG)).thenReturn(Optional.of(ACCESS));
        SiscomexTokenManager tokens = new SiscomexTokenManager(port, Duration.ofSeconds(60));
        service = new SiscomexQueryService(credentials, tokens, mock(SecurityAuditPort.class), new ObjectMapper(),
                java.time.Clock.systemUTC(), 0);
    }
    @Test
    void usaCaminhosOficiaisEDevolveJsonSemReestruturar() {
        QueryView lpco = service.lpco(ORG, USER, "1.1.1.1", " e2600000123 ");
        service.modelo(ORG, USER, "1.1.1.1", "e00120");
        service.due(ORG, USER, "1.1.1.1", "26BR0000012345-6");
        assertThat(port.paths).containsExactly("/talpco/api/ext/lpco/E2600000123",
                "/talpco/api/ext/lpco/modelo/E00120", "/due/api/ext/due/numero-da-due/26BR00000123456");
        assertThat(lpco.source()).isEqualTo("SISCOMEX");
        assertThat(lpco.environment()).isEqualTo("VALIDATION");
        assertThat(lpco.httpStatus()).isEqualTo(200);
        assertThat(lpco.data().get("ok").asBoolean()).isTrue();
    }
    @Test
    void rejeitaEntradaInvalidaSemChamarOPortal() {
        assertThatThrownBy(() -> service.lpco(ORG, USER, null, "../../portal/api"))
                .isInstanceOf(IntegrationException.class).extracting("code").isEqualTo("VALIDATION_ERROR");
        assertThatThrownBy(() -> service.modelo(ORG, USER, null, "E0012"))
                .isInstanceOf(IntegrationException.class).extracting("code").isEqualTo("VALIDATION_ERROR");
        assertThat(port.paths).isEmpty();
    }
    @Test
    void semCredencialFalhaComNotConfigured() {
        when(credentials.access(ORG)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.lpco(ORG, USER, null, "E2600000123"))
                .isInstanceOf(IntegrationException.class)
                .satisfies(e -> {
                    IntegrationException ie = (IntegrationException) e;
                    assertThat(ie.code()).isEqualTo("NOT_CONFIGURED");
                    assertThat(ie.httpStatus()).isEqualTo(422);
                });
    }
    @Test
    void repeteLeituraUmaVezEm5xx() {
        List<Integer> answers = new ArrayList<>(List.of(503, 200));
        port.get = p -> new ApiResponse(answers.remove(0), "{}", null);
        assertThat(service.lpco(ORG, USER, null, "E2600000123").httpStatus()).isEqualTo(200);
        assertThat(port.paths).hasSize(2);
    }
    @Test
    void mapeiaFalhasSemDevolver200() {
        port.get = p -> new ApiResponse(403, "{}", null);
        assertThatThrownBy(() -> service.lpco(ORG, USER, null, "E2600000123"))
                .isInstanceOf(IntegrationException.class).extracting("code").isEqualTo("UNAUTHORIZED");
        port.get = p -> new ApiResponse(429, "{}", null);
        assertThatThrownBy(() -> service.lpco(ORG, USER, null, "E2600000123"))
                .isInstanceOf(IntegrationException.class).extracting("code").isEqualTo("RATE_LIMITED");
        port.get = p -> new ApiResponse(404, "{}", null);
        assertThatThrownBy(() -> service.lpco(ORG, USER, null, "E2600000123"))
                .isInstanceOf(IntegrationException.class).extracting("httpStatus").isEqualTo(404);
    }
    @Test
    void falhaDeUmModeloMapaNaoDerrubaOsOutros() {
        port.get = p -> p.endsWith("E00104") ? new ApiResponse(403, "{}", null) : new ApiResponse(200, "{\"m\":1}", null);
        List<ModeloView> modelos = service.mapaModelos(ORG, USER, null);
        assertThat(modelos).extracting(ModeloView::codigo).containsExactly("E00120", "E00104", "E00105");
        assertThat(modelos).extracting(ModeloView::disponivel).containsExactly(true, false, true);
        assertThat(modelos.get(1).httpStatus()).isEqualTo(403);
    }
    @Test
    void mensagensNaoVazamSegredo() {
        port.get = p -> new ApiResponse(500, "{}", null);
        assertThatThrownBy(() -> service.lpco(ORG, USER, null, "E2600000123"))
                .isInstanceOf(IntegrationException.class)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("client-secret-secreto", "client-id-secreto", "jwt-1", "csrf"));
    }
}