package com.eip.modules.logistics.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class Iso6346Test {

    @Test
    void aceitaNumerosReaisValidos() {
        assertThat(Iso6346.isValid("CSQU3054383")).isTrue();
        assertThat(Iso6346.isValid("MSKU9070323")).isTrue();
    }

    @Test
    void rejeitaDigitoVerificadorErrado() {
        assertThat(Iso6346.isValid("CSQU3054384")).isFalse();
        assertThat(Iso6346.isValid("MSKU9070320")).isFalse();
    }

    @Test
    void rejeitaFormatoInvalido() {
        assertThat(Iso6346.isValid(null)).isFalse();
        assertThat(Iso6346.isValid("")).isFalse();
        assertThat(Iso6346.isValid("CSQU305438")).isFalse();
        assertThat(Iso6346.isValid("CSQU30543833")).isFalse();
        assertThat(Iso6346.isValid("csqu3054383")).isFalse();
        assertThat(Iso6346.isValid("CSQ13054383")).isFalse();
        assertThat(Iso6346.isValid("CSQUA054383")).isFalse();
        assertThat(Iso6346.isValid("1234ABC5678")).isFalse();
    }

    @Test
    void valoresDasLetrasPulamMultiplosDeOnze() {
        // Para um prefixo so com letras A..: o digito muda coerentemente com os valores 10,12,13...
        assertThat(Iso6346.checkDigit("CSQU305438")).isEqualTo(3);
        assertThat(Iso6346.checkDigit("MSKU907032")).isEqualTo(3);
    }

    @Test
    void restoDezViraZero() {
        for (int serie = 0; serie < 1_000_000; serie++) {
            String dez = "ABCU" + String.format("%06d", serie);
            int soma = 0;
            for (int i = 0; i < 10; i++) {
                char c = dez.charAt(i);
                int v = c >= 'A' ? valorLetra(c) : c - '0';
                soma += v * (1 << i);
            }
            if (soma % 11 == 10) {
                assertThat(Iso6346.checkDigit(dez)).isZero();
                assertThat(Iso6346.isValid(dez + "0")).isTrue();
                assertThat(Iso6346.isValid(dez + "1")).isFalse();
                return;
            }
        }
        throw new AssertionError("nenhuma serie com resto 10");
    }

    private static int valorLetra(char c) {
        int[] tabela = {10, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 34, 35,
            36, 37, 38};
        return tabela[c - 'A'];
    }
}
