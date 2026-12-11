/**
 * Lotes de exportacao (estoque por armazem, reservas, bloqueios, inspecoes de qualidade) e Rastreabilidade farm-to-port.
 * Tabelas por Tenant com RLS ({@code lote}, {@code lote_movimento}, {@code lote_inspecao}, {@code lote_evento},
 * {@code armazem}); a cadeia logistica e documental e lida das exportacoes, embarques e documentos aduaneiros.
 */
@ApplicationModule(displayName = "Lotes")
package com.eip.modules.lotes;

import org.springframework.modulith.ApplicationModule;
