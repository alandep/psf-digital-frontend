/**
 * Public API of the Customs module (Spring Modulith named interface "documentos").
 * Exposes {@link com.eip.modules.customs.api.DocumentosEmbarquePort}, a read-only port that
 * returns number and status of the customs documents linked to a shipment; all other Customs
 * packages remain module-internal.
 */
@NamedInterface("documentos")
package com.eip.modules.customs.api;

import org.springframework.modulith.NamedInterface;
