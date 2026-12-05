package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.eip.modules.logistics.domain.model.ContainerStatus;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;

/**
 * Regras de movimentacao do container da tela Containers (Formula F5; requisitos 7.8, 7.9, 6.6 e 6.9): ordem das
 * datas {@code gate-in <= embarque <= descarga <= gate-out <= devolucao} comparando apenas as datas informadas, data
 * exigida por status e consistencia de pesos (reaproveita {@link ContainerPesosValidator}). Funcoes puras.
 */
final class ContainerMovimentoValidator {

    static final String MSG_DATAS_FORA_DE_ORDEM = "Datas fora de ordem";

    /** Nomes de campo do contrato (aba Datas) por posicao da cadeia de datas. */
    static final String[] CAMPOS = {"gateInDate", "loadDate", "dischargeDate", "gateOutDate", "returnDate"};

    private ContainerMovimentoValidator() {
    }

    /** Verdadeiro se as datas informadas (nao nulas) seguem a ordem da cadeia. */
    static boolean ordemValida(LocalDate gateIn, LocalDate embarque, LocalDate descarga, LocalDate gateOut,
            LocalDate devolucao) {
        return primeiraForaDeOrdem(gateIn, embarque, descarga, gateOut, devolucao) < 0;
    }

    /** Indice (em {@link #CAMPOS}) da primeira data que viola a ordem; -1 quando a ordem e valida. */
    static int primeiraForaDeOrdem(LocalDate gateIn, LocalDate embarque, LocalDate descarga, LocalDate gateOut,
            LocalDate devolucao) {
        LocalDate[] datas = {gateIn, embarque, descarga, gateOut, devolucao};
        LocalDate anterior = null;
        for (int i = 0; i < datas.length; i++) {
            if (datas[i] == null) {
                continue;
            }
            if (anterior != null && datas[i].isBefore(anterior)) {
                return i;
            }
            anterior = datas[i];
        }
        return -1;
    }

    /** Posicao em {@link #CAMPOS} da data exigida pelo status, ou -1 quando o status nao exige data. */
    static int campoExigido(ContainerStatus status) {
        return switch (status) {
            case GATE_IN -> 0;
            case CARREGADO -> 1;
            case CHEGOU -> 2;
            case GATE_OUT -> 3;
            case DEVOLVIDO -> 4;
            case RESERVADO, EM_TRANSITO, RETIDO -> -1;
        };
    }

    /** Erro de campo ausente (422) quando o status exige uma data que nao veio; lista vazia caso contrario. */
    static List<FieldIssue> exigirData(ContainerStatus status, LocalDate informada) {
        int i = campoExigido(status);
        if (i < 0 || informada != null) {
            return List.of();
        }
        return List.of(new FieldIssue("date", "Informe a data correspondente ao status " + status.name()
                + " (" + CAMPOS[i] + ")"));
    }

    /**
     * Consistencia de pesos: o bruto nao pode ser menor que a tara e, com tara e liquido conhecidos, deve ser
     * igual a tara + liquido (tolerancia de {@link ContainerPesosValidator#TOLERANCIA}).
     */
    static boolean pesosValidos(BigDecimal tara, BigDecimal liquido, BigDecimal bruto) {
        if (bruto == null) {
            return true;
        }
        if (bruto.signum() < 0) {
            return false;
        }
        if (tara != null && bruto.compareTo(tara) < 0) {
            return false;
        }
        return ContainerPesosValidator.pesosConsistentes(tara, liquido, bruto);
    }
}
