/**
 * Public API of the Compliance module (Spring Modulith named interface "alerts"). Exposes
 * {@link com.eip.modules.compliance.api.ComplianceAlertCountPort} (contagem de screening),
 * {@link com.eip.modules.compliance.api.AuditEventPublisherPort},
 * {@link com.eip.modules.compliance.api.ExportacaoBloqueadaPort} and
 * {@link com.eip.modules.compliance.api.LicencaIndicadoresPort} for the Export dashboard and the Embarques
 * screen; all other Compliance packages remain module-internal.
 */
@NamedInterface("alerts")
package com.eip.modules.compliance.api;

import org.springframework.modulith.NamedInterface;
