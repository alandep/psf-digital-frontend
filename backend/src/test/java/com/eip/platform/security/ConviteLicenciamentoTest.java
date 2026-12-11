package com.eip.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Com permissões gravadas por convite, o trial deixa de liberar todos os módulos. */
class ConviteLicenciamentoTest {

    private static Map<String, Object> linha(String chave, String plano) {
        Map<String, Object> m = new HashMap<>();
        m.put("feature_key", chave);
        m.put("applied_plan", plano);
        return m;
    }

    @Test
    void detectaModulosDefinidosPorConvite() {
        assertThat(AccessPolicyService.conviteRestrito(List.of(linha("mod.export", "CONVITE"),
                linha("mod.finance", "CONVITE")))).isTrue();
    }

    @Test
    void cadastroPublicoContinuaLiberandoTudoNoTrial() {
        assertThat(AccessPolicyService.conviteRestrito(List.of(linha("mod.export", "BUSINESS"),
                linha("limit.ai_credits", "CONVITE")))).isFalse();
    }
}
