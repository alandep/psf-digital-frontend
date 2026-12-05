package com.eip.modules.logistics.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Outbound port da tela Containers: leitura e escrita da tabela {@code container} (a mesma da aba Containers do
 * embarque). Toda operacao e restrita ao Tenant. Os campos de navio, booking, BL, commodity, shipper, consignee e
 * portos devolvidos em {@link ContainerLinha} ja resolvem o valor do container e, na ausencia dele, o do embarque.
 */
public interface ContainerGestaoPort {

    /** Linha lida, com os nomes dos cadastros referenciados. {@code version} vem da coluna da V65. */
    record ContainerLinha(
            UUID id,
            String numero,
            String tamanho,
            String tipoEquipamento,
            String status,
            UUID navioId,
            String navioNome,
            String bookingNumber,
            UUID embarqueId,
            String embarqueNumero,
            UUID billOfLadingId,
            String billOfLadingNumero,
            UUID commodityId,
            String commodityNome,
            UUID shipperId,
            String shipperNome,
            UUID consigneeId,
            String consigneeNome,
            UUID portoOrigemId,
            String portoOrigemNome,
            UUID portoDestinoId,
            String portoDestinoNome,
            UUID exportId,
            String exportReferencia,
            BigDecimal grossWeight,
            BigDecimal tara,
            BigDecimal netWeight,
            String sealNumber,
            int freeDays,
            BigDecimal taxaDemurrage,
            String moeda,
            Integer freeDaysDetention,
            BigDecimal taxaDetention,
            LocalDate gateIn,
            LocalDate embarque,
            LocalDate descarga,
            LocalDate gateOut,
            LocalDate devolucao,
            OffsetDateTime updatedAt,
            long version,
            UUID createdBy) {
    }

    /** Dados gravados (cadastro e edicao). */
    record ContainerGravacao(
            UUID id,
            String numero,
            String tamanho,
            String tipoEquipamento,
            String tipoLegado,
            String status,
            UUID embarqueId,
            UUID navioId,
            String bookingNumber,
            UUID billOfLadingId,
            UUID commodityId,
            UUID shipperId,
            UUID consigneeId,
            UUID portoOrigemId,
            UUID portoDestinoId,
            BigDecimal grossWeight,
            String sealNumber,
            int freeDays,
            BigDecimal taxaDemurrage,
            Integer freeDaysDetention,
            BigDecimal taxaDetention,
            LocalDate gateIn,
            LocalDate embarque,
            LocalDate descarga,
            LocalDate gateOut,
            LocalDate devolucao) {
    }

    /** Cadastros usados nos combos da tela. */
    enum TipoOpcao { EMBARQUE, NAVIO, BL, PRODUTO, CLIENTE, PORTO }

    /** Opcao de combo (id e nome de exibicao). */
    record Opcao(UUID id, String nome) {
    }

    /** Todos os containers do Tenant, do mais recentemente atualizado para o menos. */
    List<ContainerLinha> listar(UUID org);

    Optional<ContainerLinha> buscar(UUID org, UUID id);

    /** Existe container do Tenant, diferente de {@code excetoId}, com o numero e status diferente de DEVOLVIDO. */
    boolean numeroAtivoExiste(UUID org, String numero, UUID excetoId);

    /** Quantidade de containers vinculados ao embarque (fonte do {@code containerCount}). */
    long contarPorEmbarque(UUID org, UUID embarqueId);

    void inserir(UUID org, UUID userId, ContainerGravacao dados);

    /** Atualiza com {@code WHERE version = ?}; falso quando a versao difere (409). */
    boolean atualizar(UUID org, ContainerGravacao dados, long versaoEsperada);

    List<Opcao> opcoes(UUID org, TipoOpcao tipo);
}
