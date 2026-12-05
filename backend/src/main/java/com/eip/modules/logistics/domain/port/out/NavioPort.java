package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;

/**
 * Outbound port do cadastro de navios (tabela {@code navio}, V9 + V62) e das leituras auxiliares da tela
 * Navios. Todas as operacoes sao restritas ao Tenant.
 */
public interface NavioPort {

    /** Navio com bandeira (codigo e nome) e operador resolvidos. */
    record NavioLinha(
            UUID id,
            String name,
            String imo,
            String flagCode,
            String flagName,
            String bandeiraLegado,
            NavioTipo tipo,
            BigDecimal capacidade,
            UnidadeCapacidade unidade,
            UUID operadorId,
            String operadorNome,
            String proprietario,
            Integer anoConstrucao,
            BigDecimal comprimento,
            BigDecimal boca,
            BigDecimal calado,
            BigDecimal arqueacaoBruta,
            BigDecimal porteBruto,
            String numeroViagem,
            long version,
            Instant updatedAt) {
    }

    /** Dados a gravar; campos de especificacao nulos preservam o valor atual na edicao. */
    record Gravar(
            UUID id,
            UUID organizationId,
            String name,
            String imo,
            String flagCode,
            NavioTipo tipo,
            BigDecimal capacidade,
            UnidadeCapacidade unidade,
            UUID operadorId,
            String numeroViagem,
            String proprietario,
            Integer anoConstrucao,
            BigDecimal comprimento,
            BigDecimal boca,
            BigDecimal calado,
            BigDecimal arqueacaoBruta,
            BigDecimal porteBruto) {
    }

    /** Container de um embarque do navio (numero, tamanho e status do cadastro de containers). */
    record ContainerVinculado(UUID id, UUID embarqueId, String numero, String tamanho, String status) {
    }

    List<NavioLinha> listar(UUID org);

    Optional<NavioLinha> porId(UUID org, UUID id);

    boolean existeImo(UUID org, String imo, UUID excluirId);

    /** {@code true} quando o codigo alpha-2 existe no cadastro de paises. */
    boolean paisExiste(String alpha2);

    boolean operadorExiste(UUID org, UUID transportadoraId);

    void criar(Gravar dados);

    /** Atualiza com controle por {@code version}; versao divergente ou IMO duplicado viram erro 409. */
    void atualizar(Gravar dados, long versaoEsperada);

    /** ETA original (V63) dos embarques informados; ausente quando nao persistido. */
    Map<UUID, LocalDate> etaOriginal(UUID org, Collection<UUID> embarqueIds);

    /** Nome do porto por id (portos do Tenant). */
    Map<UUID, String> nomesPortos(UUID org, Collection<UUID> portoIds);

    /** Pais (nome em pt-BR) do porto por nome do porto em minusculas; usado no historico de escalas. */
    Map<String, String> paisPorNomeDePorto(UUID org);

    /** Containers dos embarques informados, agrupados por embarque, ordenados por numero. */
    Map<UUID, List<ContainerVinculado>> containersPorEmbarque(UUID org, Collection<UUID> embarqueIds);
}
