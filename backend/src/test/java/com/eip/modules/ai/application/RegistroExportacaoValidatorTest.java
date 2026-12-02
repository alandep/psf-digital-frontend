package com.eip.modules.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.eip.modules.ai.application.extraction.RegistroExportacaoDto;
import com.eip.platform.error.BusinessRuleException;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.Validation;

class RegistroExportacaoValidatorTest {

    private final ExtractionResultValidator validator = new ExtractionResultValidator(
            new ObjectMapper(), Validation.buildDefaultValidatorFactory().getValidator());

    @Test
    void aceitaReCompletoEMantemNulosParaAusentes() {
        String json = "{\"reNumber\":\"25/001\",\"totalValue\":100,\"incoterm\":null,"
                + "\"lines\":[{\"productName\":\"Cafe\",\"ncm\":\"09011110\",\"quantity\":10,"
                + "\"netWeightKg\":9,\"grossWeightKg\":10}]}";
        RegistroExportacaoDto dto = validator.validateRegistroExportacao(json);
        assertThat(dto.reNumber()).isEqualTo("25/001");
        assertThat(dto.incoterm()).isNull();
        assertThat(dto.exporterCnpj()).isNull();
        assertThat(dto.lines()).hasSize(1);
        assertThat(dto.lines().get(0).lot()).isNull();
    }

    @Test
    void rejeitaValorNegativoEJsonInvalido() {
        assertThatThrownBy(() -> validator.validateRegistroExportacao("{\"totalValue\":-1}"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> validator.validateRegistroExportacao("{\"lines\":[{\"quantity\":-2}]}"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> validator.validateRegistroExportacao("nao e json"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> validator.validateRegistroExportacao(" "))
                .isInstanceOf(BusinessRuleException.class);
    }
}
