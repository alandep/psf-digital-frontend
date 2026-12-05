package com.eip.modules.compliance.ai;

/** Tipos de insight de IA do modulo compliance e sua tabela de cache (V76). Valores fixos, nunca vindos do usuario. */
public enum ComplianceInsightKind {
    LICENCA("licenca_ai_insight", "licenca_id", "licença");

    private final String table;
    private final String idColumn;
    private final String label;

    ComplianceInsightKind(String table, String idColumn, String label) {
        this.table = table;
        this.idColumn = idColumn;
        this.label = label;
    }

    String table() {
        return table;
    }

    String idColumn() {
        return idColumn;
    }

    String label() {
        return label;
    }
}
