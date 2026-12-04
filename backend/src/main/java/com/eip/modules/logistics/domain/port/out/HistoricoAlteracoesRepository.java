package com.eip.modules.logistics.domain.port.out;

import java.util.UUID;

import com.eip.modules.logistics.domain.model.HistoricoAlteracao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Pagina;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;

/**
 * Outbound port do historico de alteracoes (append-only): somente insercao e
 * leitura paginada. Nao existe update nem delete.
 */
public interface HistoricoAlteracoesRepository {

    void inserir(HistoricoAlteracao registro);

    /** Leitura paginada (page base 0), mais recentes primeiro, restrita ao tenant. */
    Pagina listar(UUID organizationId, Tipo entityType, UUID entityId, int page, int size);
}
