package com.eip.modules.compliance.ai;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Cache de insights (V76, licenca_ai_insight) em JDBC. Cada operacao roda em transacao com o tenant definido (RLS FORCE). */
@Repository
class ComplianceInsightStore {

    /** Registro salvo: payload JSON, hash de entrada, modelo e instante (texto ISO). */
    record Saved(String payload, String inputHash, String model, String generatedAt) {
    }

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    ComplianceInsightStore(JdbcTemplate jdbc, PlatformTransactionManager txManager) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
    }

    Optional<Saved> find(UUID org, ComplianceInsightKind kind, UUID subjectId) {
        return inTenant(org, () -> select(org, kind, subjectId));
    }

    Saved save(UUID org, ComplianceInsightKind kind, UUID subjectId, String payloadJson, String inputHash,
            String model) {
        return inTenant(org, () -> {
            jdbc.update("INSERT INTO " + kind.table() + " (" + kind.idColumn() + ", organization_id, payload,"
                    + " input_hash, model, generated_at) VALUES (?, ?, ?::jsonb, ?, ?, now())"
                    + " ON CONFLICT (" + kind.idColumn() + ") DO UPDATE SET payload = EXCLUDED.payload,"
                    + " input_hash = EXCLUDED.input_hash, model = EXCLUDED.model, generated_at = now()"
                    + " WHERE " + kind.table() + ".organization_id = EXCLUDED.organization_id",
                    subjectId, org, payloadJson, inputHash, model);
            return select(org, kind, subjectId).orElseThrow();
        });
    }

    private Optional<Saved> select(UUID org, ComplianceInsightKind kind, UUID subjectId) {
        return jdbc.query("SELECT payload::text, input_hash, model, generated_at::text FROM " + kind.table()
                + " WHERE " + kind.idColumn() + " = ? AND organization_id = ?",
                (rs, i) -> new Saved(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)),
                subjectId, org).stream().findFirst();
    }

    private <T> T inTenant(UUID org, Supplier<T> work) {
        return tx.execute(status -> {
            jdbc.queryForObject("select set_config('app.current_organization', ?, true)", String.class,
                    org.toString());
            return work.get();
        });
    }
}
