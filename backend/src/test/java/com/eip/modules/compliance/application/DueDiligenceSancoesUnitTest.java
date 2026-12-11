package com.eip.modules.compliance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.eip.modules.compliance.domain.sancoes.DocumentoValidator;

/** Validacao de documentos e escape do CSV de Due Diligence/Sancoes (Requisitos 7.6 e 29). */
class DueDiligenceSancoesUnitTest {

    @Test
    void cpfECnpjComDigitoVerificador() {
        assertThat(DocumentoValidator.cpfValido("529.982.247-25")).isTrue();
        assertThat(DocumentoValidator.cpfValido("529.982.247-26")).isFalse();
        assertThat(DocumentoValidator.cpfValido("111.111.111-11")).isFalse();
        assertThat(DocumentoValidator.cnpjValido("11.222.333/0001-81")).isTrue();
        assertThat(DocumentoValidator.cnpjValido("11.222.333/0001-80")).isFalse();
        assertThat(DocumentoValidator.taxIdValido("12-3456789")).isTrue();
        assertThat(DocumentoValidator.taxIdValido("x")).isFalse();
    }

    @Test
    void csvNeutralizaFormulaEEscapaSeparador() {
        assertThat(CsvCompliance.escapar("=HYPERLINK(\"x\")")).startsWith("\"'=");
        assertThat(CsvCompliance.escapar("+55")).isEqualTo("'+55");
        assertThat(CsvCompliance.escapar("a;b")).isEqualTo("\"a;b\"");
        String csv = new String(CsvCompliance.gerar(List.of("A", "B"), List.of(List.of("1", "-2"))),
                StandardCharsets.UTF_8);
        assertThat(csv).isEqualTo("\uFEFFA;B\r\n1;'-2\r\n");
    }
}
