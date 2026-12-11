/**
 * Public API of the Finance module (Spring Modulith named interface "indicators"). Exposes
 * {@link com.eip.modules.finance.api.FinanceIndicadoresPort} so that other modules (e.g. the
 * {@code bi} metrics catalog) read the financial summary without touching payment tables or
 * module-internal packages.
 */
@NamedInterface("indicators")
package com.eip.modules.finance.api;

import org.springframework.modulith.NamedInterface;
