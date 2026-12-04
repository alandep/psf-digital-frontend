package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.eip.modules.logistics.domain.model.ShipmentStatus;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Shipment create/update input. Read-only fields of {@link EmbarqueDTO} (names, vesselImo,
 * delayDays, trackingStatus, delayRiskScore, containerCount, derived blocks) are not accepted.
 * {@code version} is required on update (optimistic locking) and ignored on create.
 */
public record EmbarqueInput(
        @Size(max = 60) String shipmentNumber,
        String contractId,
        @NotBlank String exporterId,
        @NotBlank String importerId,
        @NotBlank String commodityId,
        @NotNull @DecimalMin(value = "0", inclusive = false) BigDecimal quantity,
        @NotNull @Pattern(regexp = "MT|KG|TON") String unit,
        @Size(max = 10) String incoterm,
        @Pattern(regexp = "MARITIMO|RODOVIARIO|FERROVIARIO") String transportMode,
        String vesselId,
        String shippingCompanyId,
        @Size(max = 60) String bookingNumber,
        String billOfLadingId,
        @Pattern(regexp = "FCL|LCL|BULK") String freightType,
        @Valid List<ContainerInput> containers,
        @NotBlank String portOriginId,
        @NotBlank String portDestinationId,
        String transshipmentPortId,
        @Size(max = 500) String routeDescription,
        LocalDate etd,
        LocalDate eta,
        LocalDate ata,
        @Size(max = 500) String trackingUrl,
        ShipmentStatus shipmentStatus,
        @Valid FinanceiroInput financeiro,
        Long version) {

    /** Cost fields editable on the Financeiro tab. */
    public record FinanceiroInput(
            @jakarta.validation.constraints.PositiveOrZero BigDecimal freightCost,
            @jakarta.validation.constraints.PositiveOrZero BigDecimal insuranceCost,
            @jakarta.validation.constraints.PositiveOrZero BigDecimal portCharges,
            @Size(min = 3, max = 3) String currency) {
    }
}
