package com.eip.modules.compliance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort;
import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort.Restricao;
import com.eip.modules.compliance.api.ExportacaoLeituraPort;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Exportacao;
import com.eip.modules.integration.api.DueLookupApi;
import com.eip.modules.integration.api.DueLookupApi.LookupException;
import com.eip.modules.integration.api.DueLookupApi.LookupResult;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

/** Tratamento administrativo da DU-E como restricao de fonte "Siscomex": so quando o orgao devolve o dado. */
class RestricoesSiscomexTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final Clock RELOGIO = Clock.fixed(Instant.parse("2025-06-15T12:00:00Z"), ZoneOffset.UTC);
    private static final UUID EXP = UUID.randomUUID();

    @BeforeEach
    void ctx() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), UUID.randomUUID()));
    }

    @AfterEach
    void limpa() {
        OrganizationContextHolder.clear();
    }

    private RestricoesService service(String json, boolean falha, boolean comNumero) {
        RestricaoRegulatoriaPort port = (RestricaoRegulatoriaPort) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {RestricaoRegulatoriaPort.class}, (p, m, a) -> {
                    if (m.getName().equals("listar")) {
                        return List.of();
                    }
                    if (m.getName().equals("numeroOficialDue")) {
                        return comNumero ? Optional.of("25BR0000001") : Optional.empty();
                    }
                    throw new UnsupportedOperationException(m.getName());
                });
        ExportacaoLeituraPort exp = (ExportacaoLeituraPort) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {ExportacaoLeituraPort.class}, (p, m, a) -> List.of(
                        new Exportacao(EXP, "EXP-1", "US", null, null, "CONFIRMADA", false, List.of())));
        DueLookupApi due = (org, user, ip, numero) -> {
            if (falha) {
                throw new LookupException("X", 502, "indisponivel");
            }
            return new LookupResult(200, Instant.now(), "VALIDACAO", json);
        };
        return new RestricoesService(port, null, null, RELOGIO, exp, due);
    }

    @Test
    void tratamentoDevolvidoViraRestricaoSiscomex() {
        String json = "{\"itens\":[{\"tratamentosAdministrativos\":[{\"orgao\":\"MAPA\",\"descricao\":\"Licenca\"}]}]}";
        List<Restricao> r = service(json, false, true).vigentes();
        assertThat(r).hasSize(1);
        assertThat(r.get(0).fonte()).isEqualTo("Siscomex");
        assertThat(r.get(0).inicio()).isEqualTo(LocalDate.of(2025, 6, 15));
        assertThat(r.get(0).descricao()).contains("Licenca").contains("MAPA");
    }

    @Test
    void semDadoFalhaOuSemNumeroNaoGeraNada() {
        assertThat(service("{\"itens\":[{}]}", false, true).vigentes()).isEmpty();
        assertThat(service(null, false, true).vigentes()).isEmpty();
        assertThat(service("{}", true, true).vigentes()).isEmpty();
        assertThat(service("{\"tratamentosAdministrativos\":[{\"descricao\":\"x\"}]}", false, false).vigentes())
                .isEmpty();
    }
}
