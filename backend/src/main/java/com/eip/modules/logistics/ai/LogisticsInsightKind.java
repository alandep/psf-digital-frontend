package com.eip.modules.logistics.ai;

/** Tipos de insight de IA do modulo logistics e sua tabela de cache (V54). Valores fixos, nunca vindos do usuario. */
public enum LogisticsInsightKind {
    EMBARQUE("embarque_ai_insight", "embarque_id", "embarque"),
    PORTO("porto_ai_insight", "porto_id", "porto"),
    TRANSPORTADORA("transportadora_ai_insight", "transportadora_id", "transportadora"),
    NAVIO("navio_ai_insight", "navio_id", "navio"),
    CONTAINER("container_ai_insight", "container_id", "container");

    private final String table;
    private final String idColumn;
    private final String label;

    LogisticsInsightKind(String table, String idColumn, String label) {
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
