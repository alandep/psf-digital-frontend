package com.eip.modules.logistics.adapter.in.bff.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.logistics.api.Indicador;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import java.io.File;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * Snapshot of the JSON keys of every record in the transportadora DTO package (Requirements 2.3,
 * 2.4). The versioned file {@code contract/transportadoras-keys.json} is checked by the Karma test
 * against the TS types. To regenerate after an intentional change run with
 * {@code -Dcontract.update=true}.
 */
class TransportadoraDtoKeysSnapshotTest {

    private static final String PACKAGE = "com.eip.modules.logistics.adapter.in.bff.dto.transportadora";
    private static final Path SNAPSHOT =
            Paths.get("src", "test", "resources", "contract", "transportadoras-keys.json");

    private final ObjectMapper mapper =
            new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void jsonKeysMatchVersionedSnapshot() throws Exception {
        Map<String, List<String>> actual = new TreeMap<>();
        for (Class<?> type : discoverRecords()) {
            JsonNode node = mapper.valueToTree(populate(type, type));
            List<String> keys = new ArrayList<>();
            for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
                keys.add(it.next());
            }
            actual.put(type.getSimpleName(), keys);
        }
        assertThat(actual).as("records discovered in %s", PACKAGE).isNotEmpty();

        String rendered = mapper.writerWithDefaultPrettyPrinter().writeValueAsString(actual).replace("\r\n", "\n") + "\n";
        if (Boolean.getBoolean("contract.update")) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, rendered, StandardCharsets.UTF_8);
        }

        assertThat(SNAPSHOT).as("snapshot file (regenerate with -Dcontract.update=true)").exists();
        JsonNode expected = mapper.readTree(Files.readString(SNAPSHOT, StandardCharsets.UTF_8));
        assertThat(mapper.readTree(rendered)).isEqualTo(expected);
    }

    private List<Class<?>> discoverRecords() throws ClassNotFoundException, URISyntaxException {
        URL url = Thread.currentThread().getContextClassLoader().getResource(PACKAGE.replace('.', '/'));
        assertThat(url).isNotNull();
        File[] files = new File(url.toURI()).listFiles((d, n) -> n.endsWith(".class") && !n.contains("$"));
        List<Class<?>> out = new ArrayList<>();
        for (File f : files) {
            Class<?> c = Class.forName(PACKAGE + "." + f.getName().replace(".class", ""));
            if (c.isRecord()) {
                out.add(c);
            }
        }
        return out;
    }

    /** Builds an instance with every component filled (non-null, lists with one element). */
    private Object populate(Type type, Class<?> raw) throws Exception {
        if (raw == String.class) return "x";
        if (raw == int.class || raw == Integer.class) return 1;
        if (raw == long.class || raw == Long.class) return 1L;
        if (raw == boolean.class || raw == Boolean.class) return true;
        if (raw == BigDecimal.class) return BigDecimal.ONE;
        if (raw == Instant.class) return Instant.parse("2025-01-01T00:00:00Z");
        if (raw == LocalDate.class) return LocalDate.of(2025, 1, 1);
        if (raw == Indicador.class) {
            Type arg = ((ParameterizedType) type).getActualTypeArguments()[0];
            return Indicador.de(populate(arg, (Class<?>) arg));
        }
        if (raw == List.class) {
            Type arg = ((ParameterizedType) type).getActualTypeArguments()[0];
            return List.of(populate(arg, (Class<?>) arg));
        }
        if (raw.isRecord()) {
            RecordComponent[] comps = raw.getRecordComponents();
            Object[] args = new Object[comps.length];
            Class<?>[] types = new Class<?>[comps.length];
            for (int i = 0; i < comps.length; i++) {
                types[i] = comps[i].getType();
                args[i] = populate(comps[i].getGenericType(), comps[i].getType());
            }
            return raw.getDeclaredConstructor(types).newInstance(args);
        }
        throw new IllegalStateException("Unsupported DTO component type: " + type);
    }
}
