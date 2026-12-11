/**
 * Public API of the Export module (Spring Modulith named interface "analytics"). Exposes
 * {@link com.eip.modules.export.api.ExportacaoIndicadoresPort} so that other modules (e.g. the
 * {@code bi} metrics catalog) read the export KPIs and series produced by the dashboard
 * analytics without touching export tables or module-internal packages.
 */
@NamedInterface("analytics")
package com.eip.modules.export.api;

import org.springframework.modulith.NamedInterface;
