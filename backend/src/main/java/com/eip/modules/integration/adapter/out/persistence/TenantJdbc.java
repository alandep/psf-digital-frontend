package com.eip.modules.integration.adapter.out.persistence;

import java.util.UUID;
import java.util.function.Function;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Executa SQL numa transacao curta com {@code app.current_organization} definido
 * explicitamente, de modo que as policies RLS (FORCE) valem tambem fora de uma
 * requisicao com contexto de tenant (ex.: threads de teste). Mesmo padrao do
 * AccessPolicyService.
 */
@Component
class TenantJdbc {

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    TenantJdbc(JdbcTemplate jdbc, PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
    }

    <T> T inTenant(UUID organizationId, Function<JdbcTemplate, T> work) {
        return tx.execute(status -> {
            jdbc.queryForObject("select set_config('app.current_organization', ?, true)", String.class,
                    organizationId.toString());
            return work.apply(jdbc);
        });
    }
}