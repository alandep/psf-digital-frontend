package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.time.Instant;
import java.time.LocalDate;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Aba Datas do detalhe do container (datas {@code aaaa-MM-dd}; {@code updatedAt} ISO-8601). */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ContainerDatasDTO(
        LocalDate gateInDate,
        LocalDate loadDate,
        LocalDate dischargeDate,
        LocalDate gateOutDate,
        LocalDate returnDate,
        Instant updatedAt) {
}
