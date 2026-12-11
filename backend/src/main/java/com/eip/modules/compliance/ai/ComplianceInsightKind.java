package com.eip.modules.compliance.ai;

/**
 * Tipos de insight de IA do modulo compliance e sua tabela de cache (V76, V82). Valores fixos, nunca vindos do usuario.
 * A tabela de SANCAO ainda nao existe: sera criada junto com o resumo de matches (tarefa 7.20).
 */
public enum ComplianceInsightKind {
    LICENCA("licenca_ai_insight", "licenca_id", "licença"),
    REGULAMENTACAO("regulamentacao_ai_insight", "regulamentacao_id", "regulamentação"),
    SANCAO("verificacao_sancao_ai_insight", "verificacao_sancao_id", "verificação de sanções");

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
