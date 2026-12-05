package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.eip.modules.logistics.api.MotorIndicadoresService.StatusNavio;
import com.eip.modules.logistics.application.NavioApplicationService.NavioAvaliado;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;
import com.eip.modules.logistics.domain.port.out.NavioPort.NavioLinha;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, propriedade do escape de CSV (forma da
 * Propriedade 3 de logistica-embarques-portos-transportadoras-producao) para a Tela_Navios.
 *
 * <p><b>Validates: Requirements 4.2</b>
 */
class NavioCsvPropertyTest {

    private static final String SAFE = "abcXYZ019 .,_/()#";

    @Provide
    Arbitrary<String> nomesSeguros() {
        return Combinators.combine(Arbitraries.strings().withChars(SAFE.toCharArray()).ofLength(1),
                Arbitraries.strings().withChars(SAFE.toCharArray()).ofMaxLength(30)).as((a, b) -> a + b);
    }

    @Provide
    Arbitrary<String> nomesPerigosos() {
        Arbitrary<String> prefix = Arbitraries.of("=", "+", "-", "@");
        Arbitrary<String> rest = Arbitraries.strings().withChars((SAFE + ";\"").toCharArray()).ofMaxLength(30);
        return Combinators.combine(prefix, rest).as((p, r) -> p + r);
    }

    private static NavioAvaliado navio(String nome) {
        NavioLinha n = new NavioLinha(UUID.randomUUID(), nome, "9074729", "BR", "Brasil", null, NavioTipo.TANKER,
                new BigDecimal("1234.5"), UnidadeCapacidade.DWT, null, "Operador", null, null, null, null, null, null,
                null, null, 0L, null);
        return new NavioAvaliado(n, StatusNavio.SEM_VIAGEM, false, 0, LocalDate.of(2026, 2, 1), null, 0, null);
    }

    private static String primeiraCelula(String csv) {
        return csv.split("\r\n")[1];
    }

    @Property(tries = 200)
    void nomeSemPrefixoPerigosoFicaIdentico(@ForAll("nomesSeguros") String nome) {
        String csv = new String(NavioCsv.render(List.of(navio(nome))), StandardCharsets.UTF_8);
        assertThat(csv).startsWith("\uFEFFNome;IMO;Bandeira;");
        assertThat(primeiraCelula(csv)).startsWith(nome + ";9074729;Brasil;");
    }

    @Property(tries = 200)
    void nomeComPrefixoPerigosoGanhaApostrofo(@ForAll("nomesPerigosos") String nome) {
        String csv = new String(NavioCsv.render(List.of(navio(nome))), StandardCharsets.UTF_8);
        String esperado = "'" + nome;
        if (esperado.indexOf(';') >= 0 || esperado.indexOf('"') >= 0) {
            esperado = "\"" + esperado.replace("\"", "\"\"") + "\"";
        }
        String linha = primeiraCelula(csv);
        assertThat(linha).startsWith(esperado + ";9074729;");
        assertThat(linha.charAt(0)).isNotIn('=', '+', '-', '@');
    }

    @org.junit.jupiter.api.Test
    void numerosEDatasEmPtBr() {
        String csv = new String(NavioCsv.render(List.of(navio("MV Teste"))), StandardCharsets.UTF_8);
        assertThat(primeiraCelula(csv)).contains("1.234,50").contains("01/02/2026");
    }
}
