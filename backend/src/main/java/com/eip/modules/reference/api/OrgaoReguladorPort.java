package com.eip.modules.reference.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Leitura (somente consulta) do catalogo de orgaos reguladores: linhas globais
 * ({@code organization_id} nulo) mais as do Tenant informado. Orgaos de outro Tenant nunca
 * retornam (RLS + filtro explicito de organizacao).
 */
public interface OrgaoReguladorPort {

    /** Integracao regulatoria disponivel para o orgao. */
    enum Integracao { SISCOMEX, MAPA, NENHUMA }

    /** Orgao regulador; {@code global} e verdadeiro para linhas do catalogo de referencia. */
    record Orgao(UUID id, String sigla, String nome, String paisCodigo, String tipo,
            Integracao integracao, boolean global) {
    }

    /** Orgaos visiveis ao Tenant (globais e proprios), ordenados por sigla. */
    List<Orgao> listar(UUID org);

    /** Orgao por id, se global ou do Tenant. */
    Optional<Orgao> porId(UUID org, UUID id);
}
