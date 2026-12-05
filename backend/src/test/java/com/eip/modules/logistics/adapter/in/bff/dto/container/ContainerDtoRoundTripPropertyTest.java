package com.eip.modules.logistics.adapter.in.bff.dto.container;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;

import com.eip.modules.logistics.domain.model.ContainerSize;
import com.eip.modules.logistics.domain.model.ContainerStatus;
import com.eip.modules.logistics.domain.model.EquipmentType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 17: Ida e volta de serializacao de DTO
 * (parte do container, tarefa 5.10): serializar e desserializar devolve um DTO igual, inclusive com campos Sem_Dados.
 *
 * <p><b>Validates: Requirements 21.10</b>
 */
class ContainerDtoRoundTripPropertyTest {

    private final ObjectMapper mapper = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Provide
    Arbitrary<String> textoOpcional() {
        return Arbitraries.strings().alpha().ofMinLength(1).ofMaxLength(12).injectNull(0.3);
    }

    @Provide
    Arbitrary<Instant> instantes() {
        return Arbitraries.longs().between(1_600_000_000L, 1_900_000_000L).map(Instant::ofEpochSecond);
    }

    @Provide
    Arbitrary<ContainerResumoDTO> resumos() {
        return Combinators.combine(
                Arbitraries.strings().alpha().ofMinLength(1).ofMaxLength(8),
                Arbitraries.of(ContainerSize.values()).injectNull(0.3),
                Arbitraries.of(EquipmentType.values()).injectNull(0.3),
                Arbitraries.of(ContainerStatus.values()),
                textoOpcional(), textoOpcional(),
                Arbitraries.integers().between(0, 30), instantes())
                .as((id, tam, tipo, st, loc, navio, free, upd) -> new ContainerResumoDTO(id, "MSCU" + id, tam, tipo, st,
                        loc, navio, navio, loc, null, null, free, Math.max(0, free - 3), free < 4, upd, free));
    }

    @Property(tries = 200)
    void resumoIdaEVolta(@ForAll("resumos") ContainerResumoDTO dto) throws Exception {
        String json = mapper.writeValueAsString(dto);
        assertThat(mapper.readValue(json, ContainerResumoDTO.class)).isEqualTo(dto);
        // Sem_Dados: campo nulo nao aparece no JSON.
        if (dto.location() == null) {
            assertThat(mapper.readTree(json).has("location")).isFalse();
        }
    }

    @Property(tries = 200)
    void detalheIdaEVolta(@ForAll("resumos") ContainerResumoDTO r, @ForAll("textoOpcional") String sem,
            @ForAll("instantes") Instant quando) throws Exception {
        ContainerDetalheDTO dto = new ContainerDetalheDTO(r.id(), r.containerNumber(), r.size(), r.equipmentType(),
                r.status(), r.location(), r.vesselId(), r.vesselName(), r.bookingNumber(), r.shipmentId(),
                r.shipmentNumber(), r.freeDays(), r.freeDaysRemaining(), r.demurrageRisk(), r.updatedAt(),
                r.version(),
                new ContainerInformacoesDTO(sem, sem, null, null, null, null, new BigDecimal("1200.500"), sem, null,
                        null, null, null, null, null, null, null),
                new ContainerDatasDTO(LocalDate.of(2025, 1, 2), null, LocalDate.of(2025, 2, 3), null, null, quando),
                new ContainerDemurrageDTO(5, 3, 2, 0, new BigDecimal("100.00"), new BigDecimal("0.00"), 0,
                        new BigDecimal("0.00"), new BigDecimal("0.00"), null, "USD",
                        Map.of("cobrancaArmadorTerminal", "Sem fonte do armador ou terminal")),
                new ContainerIaDTO(sem, sem, quando, true, null));
        String json = mapper.writeValueAsString(dto);
        assertThat(mapper.readValue(json, ContainerDetalheDTO.class)).isEqualTo(dto);
    }

    @Property(tries = 100)
    void entradaIdaEVolta(@ForAll("textoOpcional") String texto, @ForAll("instantes") Instant ignorado)
            throws Exception {
        ContainerEntradaDTO dto = new ContainerEntradaDTO("MSCU1234567", "40HC", "DRY", texto, "v", "BKG", texto, "c",
                "s", "k", new BigDecimal("100.250"), texto, texto, null, 7, new BigDecimal("55.50"), null, 3, 2L);
        assertThat(mapper.readValue(mapper.writeValueAsString(dto), ContainerEntradaDTO.class)).isEqualTo(dto);
    }
}
