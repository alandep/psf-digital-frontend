package com.eip.modules.compliance.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Leitura (somente consulta) de exportacoes para outros modulos (Compliance). Exportacoes de outro
 * Tenant ou inexistentes nao retornam (RLS + filtro de organizacao).
 *
 * <p>Status do modulo: {@code RASCUNHO}, {@code CONFIRMADA}, {@code CANCELADA}. Exportacao nao
 * concluida = {@code embarcada = false} e status diferente de {@code CANCELADA}
 * (Ponto de atencao A6 do design).
 */
public interface ExportacaoLeituraPort {

    /** Item da exportacao com o produto e o NCM do catalogo (nulos se o produto nao existe mais). */
    record Item(UUID produtoId, String produto, String ncm) {
    }

    /**
     * Exportacao. {@code paisDestino} e o texto gravado na exportacao; {@code embarcada} e o flag
     * {@code shipped}.
     */
    record Exportacao(UUID id, String referencia, String paisDestino, UUID clienteId, String clienteNome,
            String status, boolean embarcada, List<Item> itens) {

        /** Nao concluida: ainda nao embarcada e nao cancelada. */
        public boolean naoConcluida() {
            return !embarcada && !"CANCELADA".equals(status);
        }
    }

    /** Opcao de combo de exportacao. */
    record Opcao(UUID id, String referencia, String clienteNome) {
    }

    Optional<Exportacao> porId(UUID org, UUID id);

    /** Exportacoes do Tenant para combos, mais recentes primeiro. */
    List<Opcao> opcoes(UUID org);

    /** Exportacoes nao concluidas do Tenant (base do KPI Exportacoes Bloqueadas). */
    List<Exportacao> naoConcluidas(UUID org);
}
