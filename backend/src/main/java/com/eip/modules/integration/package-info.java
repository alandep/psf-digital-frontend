/**
 * Integration module: integracoes governamentais (Portal Unico Siscomex, MAPA
 * via Portal Unico e Banco Central PTAX). Contrato em docs/integrations-government.md.
 *
 * <p>Somente leitura nos orgaos: nenhuma operacao de escrita (registrar, retificar,
 * cancelar) e permitida. Credenciais por organizacao, cifradas em repouso, com RLS.
 * Depende apenas de {@code com.eip.platform} (compartilhado).
 */
@ApplicationModule(displayName = "Integration")
package com.eip.modules.integration;

import org.springframework.modulith.ApplicationModule;