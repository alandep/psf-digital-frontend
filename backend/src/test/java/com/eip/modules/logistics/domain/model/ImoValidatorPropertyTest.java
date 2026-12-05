package com.eip.modules.logistics.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Feature: logistica-compliance-navios-containers-licencas-producao, Property 4 (IMO check digit). */
class ImoValidatorPropertyTest {

    @Provide
    Arbitrary<String> candidatos() {
        Arbitrary<String> seteDigitos = Arbitraries.strings().withCharRange('0', '9').ofLength(7);
        Arbitrary<String> qualquer = Arbitraries.strings().ofMinLength(0).ofMaxLength(10);
        Arbitrary<String> digitosTamanhoQualquer = Arbitraries.strings().withCharRange('0', '9')
                .ofMinLength(0).ofMaxLength(10);
        Arbitrary<String> comDigitoValido = Arbitraries.strings().withCharRange('0', '9').ofLength(6)
                .map(p -> p + ImoValidator.checkDigit(p));
        Arbitrary<String> comEspacos = seteDigitos.map(s -> " " + s);
        return Arbitraries.oneOf(seteDigitos, seteDigitos, comDigitoValido, comDigitoValido, qualquer,
                digitosTamanhoQualquer, comEspacos);
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 4: Validação do dígito verificador IMO
    // **Validates: Requirements 2.4**
    @Property(tries = 500)
    void aceitaSeESomenteSeSeteDigitosComVerificadorF3(@ForAll("candidatos") String s) {
        boolean esperado = false;
        if (s.matches("[0-9]{7}")) {
            int soma = 0;
            for (int i = 0; i < 6; i++) {
                soma += (s.charAt(i) - '0') * (7 - i);
            }
            esperado = soma % 10 == s.charAt(6) - '0';
        }
        assertThat(ImoValidator.isValid(s)).isEqualTo(esperado);
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 4: Validação do dígito verificador IMO
    // **Validates: Requirements 2.4**
    @Property(tries = 200)
    void alterarOVerificadorInvalida(@ForAll("seisDigitos") String prefixo, @ForAll("deslocamentos") int delta) {
        int certo = ImoValidator.checkDigit(prefixo);
        assertThat(ImoValidator.isValid(prefixo + certo)).isTrue();
        assertThat(ImoValidator.isValid(prefixo + ((certo + delta) % 10))).isFalse();
    }

    @Provide
    Arbitrary<String> seisDigitos() {
        return Arbitraries.strings().withCharRange('0', '9').ofLength(6);
    }

    @Provide
    Arbitrary<Integer> deslocamentos() {
        return Arbitraries.integers().between(1, 9);
    }
}
