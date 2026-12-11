package com.eip.modules.configuracoes.domain;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.configuracoes.domain.CatalogoConfiguracoes.Item;
import com.eip.modules.configuracoes.domain.CatalogoConfiguracoes.Tipo;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class CatalogoConfiguracoesTest {

    private static Item item(String chave) {
        return CatalogoConfiguracoes.item(chave).orElseThrow();
    }

    @Test
    void chavesUnicasECategoriasConhecidas() {
        var chaves = new HashSet<String>();
        var categorias = CatalogoConfiguracoes.CATEGORIAS.stream().map(CatalogoConfiguracoes.Categoria::codigo).toList();
        for (Item i : CatalogoConfiguracoes.ITENS) {
            assertThat(chaves.add(i.chave())).as(i.chave()).isTrue();
            assertThat(categorias).contains(i.categoria());
            if (i.tipo() != Tipo.INFO) {
                assertThat(CatalogoConfiguracoes.validar(i, i.padrao())).as("padrao de " + i.chave()).isNotNull();
            }
        }
    }

    @Test
    void validaBooleanoInteiroEOpcao() {
        assertThat(CatalogoConfiguracoes.validar(item("ia.assistente_ativo"), " TRUE ")).isEqualTo("true");
        assertThat(CatalogoConfiguracoes.validar(item("ia.assistente_ativo"), "sim")).isNull();
        Item timeout = item("seguranca.timeout_sessao_min");
        assertThat(CatalogoConfiguracoes.validar(timeout, String.valueOf(timeout.minimo()))).isNotNull();
        assertThat(CatalogoConfiguracoes.validar(timeout, String.valueOf(timeout.minimo() - 1))).isNull();
        assertThat(CatalogoConfiguracoes.validar(timeout, "abc")).isNull();
        assertThat(CatalogoConfiguracoes.validar(item("geral.moeda_padrao"), "XYZ")).isNull();
        assertThat(CatalogoConfiguracoes.validar(item("ia.modelo"), "outro")).isNull();
    }
}
