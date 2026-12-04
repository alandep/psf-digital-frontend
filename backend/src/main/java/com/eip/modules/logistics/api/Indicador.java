package com.eip.modules.logistics.api;

/**
 * Indicator result that makes "Sem_Dados" explicit: either a real value or a reason why no
 * value can be computed. A value is never invented.
 *
 * @param valor the computed value, null when {@code semDados}
 * @param semDados true when there is no history, capacity or minimum sample
 * @param motivo reason for Sem_Dados, null when a value exists
 */
public record Indicador<T>(T valor, boolean semDados, String motivo) {

    public static <T> Indicador<T> de(T valor) {
        return new Indicador<>(valor, false, null);
    }

    public static <T> Indicador<T> semDados(String motivo) {
        return new Indicador<>(null, true, motivo);
    }
}
