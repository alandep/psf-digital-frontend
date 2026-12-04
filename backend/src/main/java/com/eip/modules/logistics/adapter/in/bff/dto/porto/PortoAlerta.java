package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import java.time.Instant;

/** Deterministic alert from Motor_Indicadores. severity: LOW, MEDIUM, HIGH, CRITICAL. */
public record PortoAlerta(String severity, String message, Instant detectedAt) {
}
