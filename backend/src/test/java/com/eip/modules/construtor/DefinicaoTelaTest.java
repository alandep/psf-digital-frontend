package com.eip.modules.construtor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.eip.modules.construtor.domain.DefinicaoTela;
import com.eip.modules.construtor.domain.DefinicaoTela.CampoBruto;
import com.eip.modules.construtor.domain.DefinicaoTela.TipoCampo;

/** Esquema fechado do construtor de telas e validacao dos registros (Requisito 32). */
class DefinicaoTelaTest {

    @Test
    void normalizaChavesTiposEReferencias() {
        var n = DefinicaoTela.normalizar(List.of(
                new CampoBruto(null, "Razão Social", "TEXTO", true, 1, null, null, null, null),
                new CampoBruto("razaoSocial", "Outro nome", "TEXTO", false, 1, null, null, null, null),
                new CampoBruto("pais", "País", "REFERENCIA", true, 1, "PAIS", null, null, null),
                new CampoBruto("xy", "Script", "<script>", false, 1, null, null, null, null),
                new CampoBruto("porto", "Porto", "REFERENCIA", false, 1, "TABELA_QUALQUER", null, null, null),
                new CampoBruto("status", "Status", "SELECAO", false, 1, null, List.of("A"), null, null)),
                List.of("pais", "naoExiste"));
        var campos = n.definicao().campos();
        assertThat(campos).extracting(DefinicaoTela.Campo::chave)
                .containsExactly("razaoSocial", "razaoSocial2", "pais", "xy", "status");
        assertThat(campos.get(3).tipo()).isEqualTo(TipoCampo.TEXTO);
        assertThat(campos.get(4).tipo()).isEqualTo(TipoCampo.TEXTO);
        assertThat(n.definicao().colunas()).containsExactly("pais");
        assertThat(n.avisos()).isNotEmpty();
    }

    @Test
    void semCamposValidosFalha() {
        assertThatThrownBy(() -> DefinicaoTela.normalizar(List.of(), List.of()))
                .isInstanceOf(DefinicaoTela.DefinicaoInvalidaException.class);
    }

    @Test
    void validaMascarasEObrigatorios() {
        var d = DefinicaoTela.normalizar(List.of(
                new CampoBruto("doc", "Documento", "CPF_CNPJ", true, 1, null, null, null, null),
                new CampoBruto("data", "Data", "DATA", true, 1, null, null, null, null),
                new CampoBruto("valor", "Valor", "MOEDA", false, 1, null, null, null, null),
                new CampoBruto("email", "E-mail", "EMAIL", false, 1, null, null, null, null)), null).definicao();
        Map<String, String> erros = new HashMap<>();
        var ok = DefinicaoTela.validarRegistro(d, Map.of("doc", "11.222.333/0001-81", "data", "2026-05-10",
                "valor", 1234.5, "email", "a@b.com"), erros);
        assertThat(erros).isEmpty();
        assertThat(ok).containsEntry("doc", "11222333000181").containsEntry("valor", "1234.5");
        erros.clear();
        DefinicaoTela.validarRegistro(d, Map.of("doc", "111.111.111-11", "email", "x"), erros);
        assertThat(erros).containsKeys("doc", "data", "email");
    }
}
