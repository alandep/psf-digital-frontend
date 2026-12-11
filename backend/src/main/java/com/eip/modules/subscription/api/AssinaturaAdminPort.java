package com.eip.modules.subscription.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Operacoes de Super Admin sobre a assinatura de um Tenant. Cada chamada executa no escopo RLS da
 * organizacao alvo; a troca de plano reaproveita o fluxo do proprio Tenant (gateway, franquias, outbox).
 */
public interface AssinaturaAdminPort {

    record Fatura(String numero, String periodo, BigDecimal valor, BigDecimal valorLiquido, String status, LocalDate vencimento,
            OffsetDateTime pagaEm, String formaPagamento, String url) {
    }

    record Resumo(String status, String planCode, String planName, String intervalo, BigDecimal valor, BigDecimal valorCobrado,
            OffsetDateTime inicioPeriodo, OffsetDateTime fimPeriodo, OffsetDateTime fimTrial, LocalDate proximaCobranca,
            String formaPagamento, String cartao, boolean gatewayVinculado, boolean cancelarNoFimDoPeriodo, String cupom,
            String motivoSuspensao, OffsetDateTime suspensaEm, List<Fatura> faturas) {
    }

    record Plano(String code, String name, BigDecimal mensal, BigDecimal anual) {
    }

    /** Assinatura mais recente e ultimas 12 faturas; vazio quando o Tenant nao tem assinatura. */
    java.util.Optional<Resumo> resumo(UUID organizationId);

    List<Plano> planos();

    void alterarPlano(UUID organizationId, String planCode, String intervalo);

    /** Suspende o acesso (licenca BILLING_ONLY) guardando o status anterior. */
    void suspender(UUID organizationId, String motivo);

    /** Restaura o status anterior a suspensao. */
    void reativar(UUID organizationId);

    /**
     * Prorroga a experimentação (assinatura TRIALING) em {@code dias}, a partir do fim atual ou de hoje, o que for
     * maior. Não gera cobrança.
     *
     * @return o novo fim da experimentação
     */
    java.time.OffsetDateTime prorrogarTrial(UUID organizationId, int dias);
}
