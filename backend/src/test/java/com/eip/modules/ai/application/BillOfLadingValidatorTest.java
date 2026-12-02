package com.eip.modules.ai.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.eip.modules.ai.application.extraction.BillOfLadingDto;
import com.eip.platform.error.BusinessRuleException;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.Validation;

class BillOfLadingValidatorTest {

    private final ExtractionResultValidator validator = new ExtractionResultValidator(
            new ObjectMapper(), Validation.buildDefaultValidatorFactory().getValidator());

    @Test
    void aceitaBlParcialMantendoNulosEIgnorandoCamposDesconhecidos() {
        String json = "{\"blNumber\":\"MSCU1\",\"type\":null,\"containers\":[\"CSQU3054383\"],"
                + "\"grossWeightKg\":100.5,\"extra\":1}";
        BillOfLadingDto dto = validator.validateBillOfLading(json);
        assertThat(dto.blNumber()).isEqualTo("MSCU1");
        assertThat(dto.type()).isNull();
        assertThat(dto.containers()).containsExactly("CSQU3054383");
        assertThat(dto.grossWeightKg()).isEqualByComparingTo("100.5");
        assertThat(OcrService.blCompletenessScore(dto)).isEqualTo(25);
    }

    @Test
    void rejeitaJsonInvalidoOuVazio() {
        assertThatThrownBy(() -> validator.validateBillOfLading("nao e json"))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> validator.validateBillOfLading(" ")).isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void detectaDiscrepancias() {
        BillOfLadingDto dto = validator.validateBillOfLading("{\"containers\":[\"ABC123\",\"CSQU3054383\"],"
                + "\"issueDate\":\"2026-01-01\",\"shippedOnBoard\":\"2026-01-05\",\"grossWeightKg\":0}");
        assertThat(OcrService.detectBlDiscrepancies(dto)).hasSize(3);
        assertThat(OcrService.detectBlDiscrepancies(validator.validateBillOfLading("{}"))).isEmpty();
    }
}
