package com.eip.modules.compliance.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.compliance.domain.port.out.TrilhaAuditoriaPort.Linha;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class TrilhaAuditoriaNormalizacaoTest {

    private static Linha linha(String origem, String bruta, String modulo, String recurso, Integer status) {
        return new Linha("1", origem, Instant.now(), null, "Ana", "ana@x.com", bruta, bruta, modulo, recurso, null, null, null, null,
                status, null, null, null, null);
    }

    @Test
    void eventoAntigoDerivaAcaoEModulo() {
        var e = TrilhaAuditoriaService.normalizar(linha("NEGOCIO", "LICENSE_DELETE", null, "LICENCA", null));
        assertThat(e.acao()).isEqualTo("EXCLUSAO");
        assertThat(e.modulo()).isEqualTo("COMPLIANCE");
        assertThat(e.critico()).isTrue();
    }

    @Test
    void eventoNovoMantemModuloGravado() {
        var e = TrilhaAuditoriaService.normalizar(linha("NEGOCIO", "CRIACAO", "CRM", null, 201));
        assertThat(e.acao()).isEqualTo("CRIACAO");
        assertThat(e.modulo()).isEqualTo("CRM");
        assertThat(e.critico()).isFalse();
    }

    @Test
    void eventoDeSegurancaEhDoModuloUsuarios() {
        var e = TrilhaAuditoriaService.normalizar(linha("SEGURANCA", "LOGIN_FAILED", null, null, 401));
        assertThat(e.acao()).isEqualTo("LOGIN");
        assertThat(e.modulo()).isEqualTo("USUARIOS");
        assertThat(e.critico()).isTrue();
    }

    @Test
    void alteracaoAdministrativaEhCritica() {
        var e = TrilhaAuditoriaService.normalizar(linha("NEGOCIO", "ATUALIZACAO", "ADMIN", null, 200));
        assertThat(e.critico()).isTrue();
    }
}
