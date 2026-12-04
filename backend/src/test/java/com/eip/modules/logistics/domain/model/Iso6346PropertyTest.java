package com.eip.modules.logistics.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-embarques-portos-transportadoras-producao, Property 4: Validacao ISO 6346 de numero de container.
 *
 * <p><b>Validates: Requirements 6.4</b>
 */
class Iso6346PropertyTest {

    /** Valores de A..Z (sem multiplos de 11), tabela explicita independente da implementacao. */
    private static final int[] LETRAS = {10, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 23, 24, 25, 26, 27, 28, 29,
        30, 31, 32, 34, 35, 36, 37, 38};

    private static int referencia(String first10) {
        long soma = 0;
        for (int i = 0; i < 10; i++) {
            char c = first10.charAt(i);
            int v = Character.isDigit(c) ? c - '0' : LETRAS[c - 'A'];
            soma += (long) v * (long) Math.pow(2, i);
        }
        int resto = (int) (soma % 11);
        return resto == 10 ? 0 : resto;
    }

    private static boolean esperado(String s) {
        return s.matches("[A-Z]{4}[0-9]{7}") && referencia(s.substring(0, 10)) == s.charAt(10) - '0';
    }

    @Provide
    Arbitrary<String> primeiros10() {
        return Combinators.combine(Arbitraries.strings().withCharRange('A', 'Z').ofLength(4),
                Arbitraries.strings().numeric().ofLength(6)).as((a, b) -> a + b);
    }

    @Property(tries = 300)
    void numeroComDigitoCalculadoEhAceito(@ForAll("primeiros10") String base) {
        assertThat(Iso6346.isValid(base + referencia(base))).isTrue();
    }

    @Property(tries = 300)
    void perturbarUmDigitoSegueOOraculo(@ForAll("primeiros10") String base,
            @ForAll("posicoesDigito") int pos, @ForAll("deltas") int delta) {
        String valido = base + referencia(base);
        char[] c = valido.toCharArray();
        c[pos] = (char) ('0' + ((c[pos] - '0' + delta) % 10));
        String perturbado = new String(c);
        assertThat(Iso6346.isValid(perturbado)).isEqualTo(esperado(perturbado));
        if (pos == 10) {
            assertThat(Iso6346.isValid(perturbado)).isFalse();
        }
    }

    @Provide
    Arbitrary<Integer> posicoesDigito() {
        return Arbitraries.integers().between(4, 10);
    }

    @Provide
    Arbitrary<Integer> deltas() {
        return Arbitraries.integers().between(1, 9);
    }

    @Property(tries = 300)
    void candidatasArbitrariasSeguemOOraculo(@ForAll("candidatas") String s) {
        assertThat(Iso6346.isValid(s)).isEqualTo(esperado(s));
    }

    @Provide
    Arbitrary<String> candidatas() {
        Arbitrary<String> formato = Combinators.combine(primeiros10(), Arbitraries.integers().between(0, 9))
                .as((b, d) -> b + d);
        Arbitrary<String> minusculas = formato.map(String::toLowerCase);
        Arbitrary<String> livres = Arbitraries.strings().withCharRange('0', 'Z').ofMaxLength(13);
        return Arbitraries.frequencyOf(net.jqwik.api.Tuple.of(6, formato), net.jqwik.api.Tuple.of(1, minusculas),
                net.jqwik.api.Tuple.of(1, livres));
    }
}