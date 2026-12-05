package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * Contrato de chaves JSON dos DTOs de licencas (requisitos 21.10 e 21.11).
 *
 * <p>Serializa todos os records do pacote {@code dto.licenca} com todos os campos preenchidos e compara as
 * chaves de cada DTO com {@code src/test/resources/contract/licencas-keys.json}. O frontend
 * ({@code src/types/licencas-keys.contract.spec.ts}) le o mesmo arquivo e o compara com os tipos TS.
 *
 * <p>Para regravar o snapshot apos uma mudanca intencional de contrato, execute com
 * {@code -Dcontract.update=true}.
 */
class LicencaDtoKeysContractTest {

    private static final Path SNAPSHOT = Path.of("src/test/resources/contract/licencas-keys.json");

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void chavesJsonDosDtosDeLicencasConferemComOSnapshot() throws Exception {
        Map<String, List<String>> atual = chavesAtuais();
        if (Boolean.getBoolean("contract.update")) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, mapper.writerWithDefaultPrettyPrinter().writeValueAsString(atual) + "\n",
                    StandardCharsets.UTF_8);
        }
        assertThat(Files.exists(SNAPSHOT)).as("snapshot %s (gere com -Dcontract.update=true)", SNAPSHOT).isTrue();
        Map<String, List<String>> esperado = mapper.readValue(Files.readString(SNAPSHOT, StandardCharsets.UTF_8),
                mapper.getTypeFactory().constructMapType(TreeMap.class, mapper.constructType(String.class),
                        mapper.getTypeFactory().constructCollectionType(List.class, String.class)));
        assertThat(atual.keySet()).as("DTOs do pacote x snapshot").isEqualTo(esperado.keySet());
        for (String dto : atual.keySet()) {
            assertThat(atual.get(dto)).as("chaves JSON de %s", dto)
                    .containsExactlyInAnyOrderElementsOf(esperado.get(dto));
        }
    }

    private Map<String, List<String>> chavesAtuais() throws Exception {
        Map<String, List<String>> out = new TreeMap<>();
        for (Map.Entry<String, Class<?>> e : LicencaDtoReflection.records().entrySet()) {
            Object instancia = LicencaDtoReflection.criar(e.getValue(), e.getValue(), new Random(1), true, 0);
            JsonNode json = mapper.readTree(mapper.writeValueAsString(instancia));
            List<String> nomes = new ArrayList<>();
            for (Iterator<String> it = json.fieldNames(); it.hasNext();) {
                nomes.add(it.next());
            }
            nomes.sort(String::compareTo);
            out.put(e.getKey(), nomes);
        }
        return out;
    }
}
