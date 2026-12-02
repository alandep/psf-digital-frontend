package com.eip.modules.customs.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.eip.modules.customs.application.DueViews.DueProductView;
import com.eip.modules.customs.application.DueViews.ItemCommand;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Contrato JSON entre o frontend da DU-E (netWeightKg/grossWeightKg) e o backend. */
class DueJsonContractTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void itemCommandAceitaPesosComNomeDoFrontend() throws Exception {
        ItemCommand c = mapper.readValue("{\"productName\":\"Soja\",\"netWeightKg\":10.5,\"grossWeightKg\":11}",
                ItemCommand.class);
        assertThat(c.netWeight()).isEqualByComparingTo("10.5");
        assertThat(c.grossWeight()).isEqualByComparingTo("11");
        ItemCommand legacy = mapper.readValue("{\"netWeight\":1,\"grossWeight\":2}", ItemCommand.class);
        assertThat(legacy.netWeight()).isEqualByComparingTo("1");
    }

    @Test
    void produtoSerializaPesosComNomeDoFrontend() throws Exception {
        String json = mapper.writeValueAsString(new DueProductView("1", "2", "Soja", "12019000",
                java.math.BigDecimal.ONE, "TON", java.math.BigDecimal.ONE, java.math.BigDecimal.ONE, java.util.List.of(),
                new java.math.BigDecimal("3"), new java.math.BigDecimal("4")));
        assertThat(json).contains("\"netWeightKg\":3").contains("\"grossWeightKg\":4");
    }
}