package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-embarques-portos-transportadoras-producao, Property 3: Escape de prefixos perigosos no CSV.
 *
 * <p><b>Validates: Requirements 4.2</b>
 */
class EmbarqueCsvPropertyTest {

    private static final String SAFE = "abcXYZ019 .,_/()#";

    @Provide
    Arbitrary<String> safeCells() {
        // Nao comeca com = + - @ tab CR e nao tem ; " \n \r: o CSV deve devolver o mesmo texto.
        return Combinators.combine(Arbitraries.strings().withChars(SAFE.toCharArray()).ofMinLength(1).ofMaxLength(1),
                Arbitraries.strings().withChars(SAFE.toCharArray()).ofMaxLength(30)).as((a, b) -> a + b);
    }

    @Provide
    Arbitrary<String> dangerousCells() {
        Arbitrary<String> prefix = Arbitraries.of("=", "+", "-", "@");
        Arbitrary<String> rest = Arbitraries.strings().withChars((SAFE + ";\"").toCharArray()).ofMaxLength(30);
        return Combinators.combine(prefix, rest).as((p, r) -> p + r);
    }

    @Property(tries = 200)
    void celulasSemPrefixoPerigosoFicamIdenticas(@ForAll("safeCells") String cell) {
        assertThat(EmbarqueCsv.text(cell)).isEqualTo(cell);
    }

    @Property(tries = 200)
    void celulasComPrefixoPerigosoGanhamApostrofo(@ForAll("dangerousCells") String cell) {
        String esperado = "'" + cell;
        if (esperado.indexOf(';') >= 0 || esperado.indexOf('"') >= 0) {
            esperado = "\"" + esperado.replace("\"", "\"\"") + "\"";
        }
        assertThat(EmbarqueCsv.text(cell)).isEqualTo(esperado);
    }
}