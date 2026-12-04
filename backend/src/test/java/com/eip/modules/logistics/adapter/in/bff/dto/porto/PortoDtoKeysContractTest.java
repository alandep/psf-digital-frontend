package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

import com.eip.modules.logistics.api.Indicador;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/**
 * Contrato de chaves JSON dos DTOs de portos (requisitos 2.3, 2.4).
 *
 * <p>Serializa todos os records do pacote {@code dto.porto} com todos os campos preenchidos e compara
 * as chaves de cada DTO com {@code src/test/resources/contract/portos-keys.json}. O frontend
 * ({@code src/types/portos-keys.contract.spec.ts}) le o mesmo arquivo e o compara com os tipos TS.
 *
 * <p>Para regravar o snapshot apos uma mudanca intencional de contrato, execute com
 * {@code -Dcontract.update=true}.
 */
class PortoDtoKeysContractTest {

    private static final Path SNAPSHOT = Path.of("src/test/resources/contract/portos-keys.json");
    private static final String PACKAGE_DIR = "src/main/java/com/eip/modules/logistics/adapter/in/bff/dto/porto";

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void chavesJsonDosDtosDePortosConferemComOSnapshot() throws Exception {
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
            assertThat(atual.get(dto)).as("chaves JSON de %s", dto).containsExactlyInAnyOrderElementsOf(esperado.get(dto));
        }
    }

    private Map<String, List<String>> chavesAtuais() throws Exception {
        Map<String, List<String>> out = new TreeMap<>();
        try (var files = Files.list(Path.of(PACKAGE_DIR))) {
            for (Path p : (Iterable<Path>) files::iterator) {
                String nome = p.getFileName().toString();
                if (!nome.endsWith(".java")) {
                    continue;
                }
                String simples = nome.substring(0, nome.length() - 5);
                Class<?> tipo = Class.forName(PortoAlerta.class.getPackageName() + "." + simples);
                out.put(simples, chaves(tipo));
            }
        }
        out.put("Indicador", chaves(Indicador.class));
        return out;
    }

    private List<String> chaves(Class<?> tipo) throws IOException {
        Object instancia = preencher(tipo, tipo, 0);
        JsonNode json = mapper.readTree(mapper.writeValueAsString(instancia));
        List<String> nomes = new ArrayList<>();
        for (Iterator<String> it = json.fieldNames(); it.hasNext();) {
            nomes.add(it.next());
        }
        nomes.sort(String::compareTo);
        return nomes;
    }

    /** Cria um valor nao nulo para o tipo; records sao construidos recursivamente. */
    private Object preencher(Class<?> raw, Type generico, int profundidade) {
        if (profundidade > 6) {
            throw new IllegalStateException("recursao em " + generico);
        }
        if (raw == String.class) {
            return "x";
        }
        if (raw == int.class || raw == Integer.class) {
            return 1;
        }
        if (raw == long.class || raw == Long.class) {
            return 1L;
        }
        if (raw == double.class || raw == Double.class) {
            return 1.0d;
        }
        if (raw == boolean.class || raw == Boolean.class) {
            return true;
        }
        if (raw == BigDecimal.class) {
            return BigDecimal.ONE;
        }
        if (raw == Instant.class) {
            return Instant.parse("2025-01-01T00:00:00Z");
        }
        if (raw == LocalDate.class) {
            return LocalDate.of(2025, 1, 1);
        }
        if (raw.isEnum()) {
            return raw.getEnumConstants()[0];
        }
        if (List.class.isAssignableFrom(raw)) {
            Type elemento = ((ParameterizedType) generico).getActualTypeArguments()[0];
            return List.of(preencher(rawDe(elemento), elemento, profundidade + 1));
        }
        if (raw.isRecord()) {
            RecordComponent[] comps = raw.getRecordComponents();
            Class<?>[] tipos = new Class<?>[comps.length];
            Object[] valores = new Object[comps.length];
            Map<String, Type> vars = new TreeMap<>();
            if (generico instanceof ParameterizedType pt) {
                var params = raw.getTypeParameters();
                for (int i = 0; i < params.length; i++) {
                    vars.put(params[i].getName(), pt.getActualTypeArguments()[i]);
                }
            }
            for (int i = 0; i < comps.length; i++) {
                Type t = comps[i].getGenericType();
                if (t instanceof java.lang.reflect.TypeVariable<?> tv) {
                    t = vars.getOrDefault(tv.getName(), String.class);
                }
                tipos[i] = comps[i].getType();
                Class<?> r = rawDe(t);
                valores[i] = preencher(r, t, profundidade + 1);
            }
            try {
                var ctor = raw.getDeclaredConstructor(tipos);
                ctor.setAccessible(true);
                return ctor.newInstance(valores);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("nao foi possivel instanciar " + raw, e);
            }
        }
        throw new IllegalStateException("tipo nao suportado: " + generico);
    }

    private static Class<?> rawDe(Type t) {
        if (t instanceof Class<?> c) {
            return c;
        }
        if (t instanceof ParameterizedType pt) {
            return (Class<?>) pt.getRawType();
        }
        if (t instanceof GenericArrayType) {
            throw new IllegalStateException("arrays nao suportados");
        }
        return Object.class;
    }
}
