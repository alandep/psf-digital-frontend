package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Random;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 17: ida e volta de serializacao
 * de DTO (parte da licenca).
 *
 * <p>**Validates: Requirements 21.10**
 */
class LicencaDtoRoundTripPropertyTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Property(tries = 200)
    void serializarEDesserializarProduzObjetoIgual(@ForAll long semente) throws Exception {
        for (Map.Entry<String, Class<?>> e : LicencaDtoReflection.records().entrySet()) {
            Object original = LicencaDtoReflection.criar(e.getValue(), e.getValue(), new Random(semente), false, 0);
            String json = mapper.writeValueAsString(original);
            Object volta = mapper.readValue(json, e.getValue());
            assertThat(volta).as("ida e volta de %s: %s", e.getKey(), json).isEqualTo(original);
        }
    }

    @Property(tries = 50)
    void dtoCompletoTambemFazIdaEVolta(@ForAll long semente) throws Exception {
        for (Map.Entry<String, Class<?>> e : LicencaDtoReflection.records().entrySet()) {
            Object original = LicencaDtoReflection.criar(e.getValue(), e.getValue(), new Random(semente), true, 0);
            Object volta = mapper.readValue(mapper.writeValueAsString(original), e.getValue());
            assertThat(volta).as("ida e volta (completo) de %s", e.getKey()).isEqualTo(original);
        }
    }
}
