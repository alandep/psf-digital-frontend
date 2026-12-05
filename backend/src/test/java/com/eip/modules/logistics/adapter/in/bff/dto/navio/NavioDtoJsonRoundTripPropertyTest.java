package com.eip.modules.logistics.adapter.in.bff.dto.navio;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 17: ida e volta de serializacao de
 * DTO (parte do navio). Instancias geradas por reflexao a partir de uma semente.
 *
 * <p><b>Validates: Requirements 21.10</b>
 */
class NavioDtoJsonRoundTripPropertyTest {

    private static final ObjectMapper MAPPER = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    private static final List<Class<?>> DTOS = List.of(NavioResumoDTO.class, NavioKpisDTO.class,
            NavioPaginaDTO.class, NavioDetalheDTO.class, NavioEscalaDTO.class, NavioEmbarqueVinculadoDTO.class,
            NavioEntradaDTO.class);

    @Property(tries = 150)
    void serializarEDesserializarDevolveOMesmoObjeto(@ForAll long seed) throws Exception {
        for (Class<?> dto : DTOS) {
            Object original = gerar(dto, dto, new Random(seed), 0);
            Object volta = MAPPER.readValue(MAPPER.writeValueAsString(original), dto);
            assertThat(volta).as(dto.getSimpleName()).isEqualTo(original);
        }
    }

    private static Object gerar(Class<?> raw, Type type, Random r, int depth) throws ReflectiveOperationException {
        if (raw == String.class) {
            return "t" + r.nextInt(1000);
        }
        if (raw == int.class || raw == Integer.class) {
            return r.nextInt(100_000);
        }
        if (raw == long.class || raw == Long.class) {
            return (long) r.nextInt(100_000);
        }
        if (raw == boolean.class || raw == Boolean.class) {
            return r.nextBoolean();
        }
        if (raw == BigDecimal.class) {
            return BigDecimal.valueOf(r.nextInt(1_000_000), 2);
        }
        if (raw == LocalDate.class) {
            return LocalDate.of(2025, 1, 1).plusDays(r.nextInt(700));
        }
        if (raw.isEnum()) {
            Object[] values = raw.getEnumConstants();
            return values[r.nextInt(values.length)];
        }
        if (List.class.isAssignableFrom(raw)) {
            Type el = ((ParameterizedType) type).getActualTypeArguments()[0];
            List<Object> out = new ArrayList<>();
            for (int i = 0, n = depth > 4 ? 0 : r.nextInt(3); i < n; i++) {
                out.add(gerar((Class<?>) el, el, r, depth + 1));
            }
            return out;
        }
        if (Map.class.isAssignableFrom(raw)) {
            Map<String, String> out = new LinkedHashMap<>();
            for (int i = 0, n = r.nextInt(3); i < n; i++) {
                out.put("k" + i, "m" + r.nextInt(100));
            }
            return out;
        }
        if (raw.isRecord()) {
            RecordComponent[] comps = raw.getRecordComponents();
            Class<?>[] tipos = new Class<?>[comps.length];
            Object[] valores = new Object[comps.length];
            for (int i = 0; i < comps.length; i++) {
                tipos[i] = comps[i].getType();
                Type t = comps[i].getGenericType();
                Class<?> c = t instanceof ParameterizedType pt ? (Class<?>) pt.getRawType() : comps[i].getType();
                // Campos opcionais: ocasionalmente nulos, como no contrato (Sem_Dados).
                boolean primitivo = tipos[i].isPrimitive();
                valores[i] = !primitivo && r.nextInt(5) == 0 ? null : gerar(c, t, r, depth + 1);
            }
            var ctor = raw.getDeclaredConstructor(tipos);
            ctor.setAccessible(true);
            return ctor.newInstance(valores);
        }
        throw new IllegalArgumentException("Tipo nao suportado: " + type);
    }
}
