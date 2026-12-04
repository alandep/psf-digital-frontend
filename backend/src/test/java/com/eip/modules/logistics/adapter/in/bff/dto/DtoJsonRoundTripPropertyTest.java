package com.eip.modules.logistics.adapter.in.bff.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.ContainerDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoDetalhe;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoKpis;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraDetalhe;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraKpis;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/**
 * Ida e volta JSON dos DTOs de saida de Embarques, Portos e Transportadoras. Instancias geradas por
 * reflexao a partir de uma semente (valores simples e deterministicos por semente).
 */
class DtoJsonRoundTripPropertyTest {

    /** Configuracao equivalente a do Spring Boot: JavaTimeModule e datas em ISO-8601. */
    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    // ------------------------------------------------------------ gerador
    private static Object gerar(Type type, Random r, int depth) {
        if (type instanceof ParameterizedType pt) {
            Class<?> raw = (Class<?>) pt.getRawType();
            Type[] args = pt.getActualTypeArguments();
            if (List.class.isAssignableFrom(raw)) {
                int n = depth > 6 ? 0 : r.nextInt(4);
                List<Object> out = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    out.add(gerar(args[0], r, depth + 1));
                }
                return out;
            }
            if (Map.class.isAssignableFrom(raw)) {
                int n = r.nextInt(4);
                Map<Object, Object> out = new LinkedHashMap<>();
                for (int i = 0; i < n; i++) {
                    out.put(gerar(args[0], r, depth + 1), gerar(args[1], r, depth + 1));
                }
                return out;
            }
            if (raw.isRecord()) {
                return gerarRecord(raw, args, r, depth);
            }
            throw new IllegalArgumentException("Tipo nao suportado: " + type);
        }
        Class<?> c = (Class<?>) type;
        if (c == String.class) {
            return texto(r);
        }
        if (c == int.class) {
            return r.nextInt(100_000);
        }
        if (c == Integer.class) {
            return r.nextInt(5) == 0 ? null : r.nextInt(100_000);
        }
        if (c == long.class) {
            return (long) r.nextInt(1_000_000);
        }
        if (c == Long.class) {
            return r.nextInt(5) == 0 ? null : (long) r.nextInt(1_000_000);
        }
        if (c == double.class) {
            return r.nextInt(10_000) / 100.0;
        }
        if (c == Double.class) {
            return r.nextInt(5) == 0 ? null : r.nextInt(10_000) / 100.0;
        }
        if (c == boolean.class) {
            return r.nextBoolean();
        }
        if (c == Boolean.class) {
            return r.nextInt(5) == 0 ? null : r.nextBoolean();
        }
        if (c == BigDecimal.class) {
            return r.nextInt(5) == 0 ? null : BigDecimal.valueOf(r.nextInt(10_000_000), r.nextInt(5));
        }
        if (c == LocalDate.class) {
            return r.nextInt(5) == 0 ? null : LocalDate.of(2020, 1, 1).plusDays(r.nextInt(3000));
        }
        if (c == Instant.class) {
            return r.nextInt(5) == 0 ? null : Instant.ofEpochSecond(1_500_000_000L + r.nextInt(300_000_000),
                    r.nextInt(1000) * 1_000_000L);
        }
        if (c == OffsetDateTime.class) {
            return r.nextInt(5) == 0 ? null : OffsetDateTime.ofInstant(
                    Instant.ofEpochSecond(1_500_000_000L + r.nextInt(300_000_000), r.nextInt(1000) * 1_000_000L),
                    ZoneOffset.UTC);
        }
        if (c == UUID.class) {
            return r.nextInt(5) == 0 ? null : new UUID(r.nextLong(), r.nextLong());
        }
        if (c.isEnum()) {
            Object[] v = c.getEnumConstants();
            return r.nextInt(5) == 0 ? null : v[r.nextInt(v.length)];
        }
        if (c.isRecord()) {
            return gerarRecord(c, new Type[0], r, depth);
        }
        throw new IllegalArgumentException("Tipo nao suportado: " + type);
    }

    private static String texto(Random r) {
        if (r.nextInt(5) == 0) {
            return null;
        }
        String alfabeto = "abcXYZ019 -_./çãé";
        int n = r.nextInt(12);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(alfabeto.charAt(r.nextInt(alfabeto.length())));
        }
        return sb.toString();
    }

    private static Object gerarRecord(Class<?> raw, Type[] typeArgs, Random r, int depth) {
        try {
            RecordComponent[] comps = raw.getRecordComponents();
            Class<?>[] tipos = new Class<?>[comps.length];
            Object[] valores = new Object[comps.length];
            for (int i = 0; i < comps.length; i++) {
                tipos[i] = comps[i].getType();
                Type t = comps[i].getGenericType();
                if (t instanceof java.lang.reflect.TypeVariable<?> && typeArgs.length > 0) {
                    t = typeArgs[0];
                }
                valores[i] = gerar(t, r, depth + 1);
            }
            var ctor = raw.getDeclaredConstructor(tipos);
            ctor.setAccessible(true);
            return ctor.newInstance(valores);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> void idaEVolta(Class<T> tipo, long seed) throws Exception {
        @SuppressWarnings("unchecked")
        T original = (T) gerar(tipo, new Random(seed), 0);
        String json = MAPPER.writeValueAsString(original);
        JavaType jt = MAPPER.constructType(tipo);
        T volta = MAPPER.readValue(json, jt);
        assertThat(volta).isEqualTo(original);
        assertThat(MAPPER.writeValueAsString(volta)).isEqualTo(json);
    }

    // ------------------------------------------------------------ propriedades
    /**
     * Feature: logistica-embarques-portos-transportadoras-producao, Property 1
     * <p>Validates: Requirements 1.1 (contrato JSON estavel)
     */
    @Property(tries = 100)
    void embarqueEContainerIdaEVolta(@ForAll long seed) throws Exception {
        idaEVolta(EmbarqueDTO.class, seed);
        idaEVolta(ContainerDTO.class, seed);
    }

    /**
     * Feature: logistica-embarques-portos-transportadoras-producao, Property 1
     * <p>Validates: Requirements 1.1 (contrato JSON estavel)
     */
    @Property(tries = 100)
    void portoIdaEVolta(@ForAll long seed) throws Exception {
        idaEVolta(PortoKpis.class, seed);
        idaEVolta(PortoDetalhe.class, seed);
    }

    /**
     * Feature: logistica-embarques-portos-transportadoras-producao, Property 1
     * <p>Validates: Requirements 1.1 (contrato JSON estavel)
     */
    @Property(tries = 100)
    void transportadoraIdaEVolta(@ForAll long seed) throws Exception {
        idaEVolta(TransportadoraKpis.class, seed);
        idaEVolta(TransportadoraDetalhe.class, seed);
    }
}
