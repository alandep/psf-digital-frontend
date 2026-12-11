package com.eip.modules.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.eip.platform.error.BusinessRuleException;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.Validation;

class TranscricaoValidatorTest {

    private final ExtractionResultValidator validator = new ExtractionResultValidator(
            new ObjectMapper(), Validation.buildDefaultValidatorFactory().getValidator());

    @Test
    void aceitaTranscricaoELimitaTexto() {
        var r = validator.validateTranscricao("{\"tipoDocumento\":\"Fatura\",\"texto\":\"" + "a".repeat(16_000) + "\"}");
        assertThat(r.get("tipoDocumento")).isEqualTo("Fatura");
        assertThat(r.get("texto")).hasSize(15_000);
    }

    @Test
    void camposAusentesFicamNulos() {
        var r = validator.validateTranscricao("{\"texto\":123}");
        assertThat(r.get("texto")).isNull();
        assertThat(r.get("tipoDocumento")).isNull();
    }

    @Test
    void rejeitaVazioEJsonInvalido() {
        assertThatThrownBy(() -> validator.validateTranscricao(" ")).isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> validator.validateTranscricao("{texto")).isInstanceOf(BusinessRuleException.class);
    }
}
