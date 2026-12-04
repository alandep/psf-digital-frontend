/**
 * Public API of the Logistics module (Spring Modulith named interface "indicadores").
 * Exposes {@link com.eip.modules.logistics.api.MotorIndicadoresService}, the pure and
 * deterministic indicator engine shared by shipments, ports and carriers; all other
 * Logistics packages remain module-internal.
 */
@NamedInterface("indicadores")
package com.eip.modules.logistics.api;

import org.springframework.modulith.NamedInterface;
