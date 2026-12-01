/**
 * Customs module: DU-E (Declaracao Unica de Exportacao). Contrato em docs/due-contract.md.
 *
 * <p>O EIP mantem a DU-E como rascunho e nao registra nada no Portal Unico (somente leitura
 * nos orgaos). Score de conformidade e completude sao deterministicos. Depende apenas de
 * {@code com.eip.platform} (compartilhado).
 */
@ApplicationModule(displayName = "Customs")
package com.eip.modules.customs;

import org.springframework.modulith.ApplicationModule;
