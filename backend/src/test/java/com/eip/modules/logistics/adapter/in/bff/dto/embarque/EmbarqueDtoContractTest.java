package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.domain.model.ContainerType;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;

/**
 * Contract snapshot: the JSON keys of the shipment DTOs must equal
 * src/test/resources/contract/embarque-keys.json. The frontend spec
 * (src/types/embarque.contract.spec.ts) checks the same file against the TS types.
 */
class EmbarqueDtoContractTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder().findAndAddModules().build();

    private static final DocumentacaoDTO DOC =
            new DocumentacaoDTO("d", "r", "i", "p", "c", "b", 1, 1);
    private static final IaAutomacaoDTO IA = new IaAutomacaoDTO("s", "pid", "p",
            LocalDate.of(2025, 1, 2), 1, BigDecimal.ONE, "tid", "t", 1, false, "m");
    private static final FinanceiroDTO FIN =
            new FinanceiroDTO(BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, "USD");
    private static final AuditoriaDTO AUD =
            new AuditoriaDTO("u", "U", Instant.EPOCH, "v", "V", Instant.EPOCH);
    private static final ContainerDTO CONTAINER = new ContainerDTO("id", "n", ContainerType.HC40,
            "s", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE, LocalDate.of(2025, 1, 1));
    private static final EmbarqueDTO EMBARQUE = new EmbarqueDTO("id", "sn", "c", "ei", "en", "ii",
            "in", "ci", "cn", BigDecimal.ONE, "MT", "FOB", "MARITIMO", "vi", "vn", "imo", "si",
            "sn2", "bk", "bl", "FCL", List.of(CONTAINER), 1, "po", "pon", "pd", "pdn", "tp", "rd",
            LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 2), LocalDate.of(2025, 1, 3), 1, "url",
            ShipmentStatus.PLANEJADO, TrackingStatus.ON_TIME, 1, DOC, IA, FIN, AUD, 1L);
    private static final EmbarqueResumoDTO RESUMO = new EmbarqueResumoDTO(1,
            Map.of("PLANEJADO", 1), Map.of("On Time", 1), 1, Map.of("MT", BigDecimal.ONE));

    @Test
    void jsonKeysMatchVersionedSnapshot() throws Exception {
        JsonNode embarque = MAPPER.valueToTree(EMBARQUE);
        JsonNode snapshot;
        try (InputStream in = getClass().getResourceAsStream("/contract/embarque-keys.json")) {
            assertThat(in).as("contract/embarque-keys.json").isNotNull();
            snapshot = MAPPER.readTree(in);
        }

        assertKeys(snapshot, "EmbarqueDTO", embarque);
        assertKeys(snapshot, "ContainerDTO", embarque.get("containers").get(0));
        assertKeys(snapshot, "DocumentacaoDTO", embarque.get("documentacao"));
        assertKeys(snapshot, "IaAutomacaoDTO", embarque.get("iaAutomacao"));
        assertKeys(snapshot, "FinanceiroDTO", embarque.get("financeiro"));
        assertKeys(snapshot, "AuditoriaDTO", embarque.get("auditoria"));
        assertKeys(snapshot, "EmbarqueResumoDTO", MAPPER.valueToTree(RESUMO));
        assertThat(snapshot.size()).as("snapshot sections").isEqualTo(7);
    }

    private static void assertKeys(JsonNode snapshot, String section, JsonNode actual) {
        List<String> actualKeys = new ArrayList<>();
        actual.fieldNames().forEachRemaining(actualKeys::add);
        Collections.sort(actualKeys);
        TreeSet<String> expected = new TreeSet<>();
        snapshot.get(section).forEach(n -> expected.add(n.asText()));
        assertThat(actualKeys).as(section).containsExactlyElementsOf(expected);
    }
}
