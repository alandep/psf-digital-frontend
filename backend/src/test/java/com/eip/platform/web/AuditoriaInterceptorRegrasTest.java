package com.eip.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AuditoriaInterceptorRegrasTest {

    private static final String ID = "3f2c1a8e-9b7d-4c21-8a55-0e6f2d9b1c47";

    @Test
    void auditaEscritasEDownloadsMasIgnoraRotasExcluidas() {
        assertThat(AuditoriaInterceptor.auditavel("POST", "/bff/clientes")).isTrue();
        assertThat(AuditoriaInterceptor.auditavel("DELETE", "/bff/clientes/" + ID)).isTrue();
        assertThat(AuditoriaInterceptor.auditavel("GET", "/bff/relatorios/logistica/relatorio.pdf")).isTrue();
        assertThat(AuditoriaInterceptor.auditavel("GET", "/bff/clientes")).isFalse();
        assertThat(AuditoriaInterceptor.auditavel("POST", "/bff/notificacoes/lidas")).isFalse();
        assertThat(AuditoriaInterceptor.auditavel("POST", "/bff/auth/login")).isFalse();
        assertThat(AuditoriaInterceptor.auditavel("POST", "/api/outro")).isFalse();
    }

    @Test
    void classificaAcaoModuloEEntidade() {
        var del = AuditoriaInterceptor.classificar("DELETE", "/bff/clientes/" + ID);
        assertThat(del.acao()).isEqualTo("EXCLUSAO");
        assertThat(del.modulo()).isEqualTo("CRM");
        assertThat(del.entidadeId()).isEqualTo(ID);

        var exp = AuditoriaInterceptor.classificar("GET", "/bff/relatorios/rentabilidade/relatorio.xlsx");
        assertThat(exp.acao()).isEqualTo("EXPORTACAO");

        var cfg = AuditoriaInterceptor.classificar("PUT", "/bff/admin/configuracoes");
        assertThat(cfg.acao()).isEqualTo("ATUALIZACAO");
        assertThat(cfg.modulo()).isEqualTo("ADMIN");

        var apr = AuditoriaInterceptor.classificar("POST", "/bff/licencas/" + ID + "/aprovar");
        assertThat(apr.acao()).isEqualTo("APROVACAO");
    }
}
