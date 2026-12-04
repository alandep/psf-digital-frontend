package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.util.List;

import com.eip.modules.logistics.application.EmbarqueApplicationService.ContainerComando;
import com.eip.modules.logistics.domain.model.Iso6346;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;

/**
 * Regras de container da tarefa 3.14 (docs/embarques-contract.md secao 5.3): numero ISO 6346 e
 * bruto = tara + liquido (tolerancia 0,01) quando os tres pesos foram informados. Erros por
 * container nos campos {@code containers[i].containerNumber} e {@code containers[i].grossWeight}.
 */
final class ContainerPesosValidator {

    static final BigDecimal TOLERANCIA = new BigDecimal("0.01");
    static final String MSG_ISO = "N\u00famero de container fora do padr\u00e3o ISO 6346";
    static final String MSG_PESOS = "Peso bruto deve ser igual a tara + peso l\u00edquido";

    private ContainerPesosValidator() {
    }

    static void validar(List<FieldIssue> erros, List<ContainerComando> containers) {
        if (containers == null) {
            return;
        }
        for (int i = 0; i < containers.size(); i++) {
            ContainerComando k = containers.get(i);
            String base = "containers[" + i + "].";
            String numero = k.containerNumber() == null ? null : k.containerNumber().trim();
            // Vazio/tamanho ja sao reportados pelas regras basicas; aqui so o formato ISO.
            if (numero != null && !numero.isEmpty() && numero.length() <= Iso6346.LENGTH
                    && !Iso6346.isValid(numero)) {
                erros.add(new FieldIssue(base + "containerNumber", MSG_ISO));
            }
            if (!pesosConsistentes(k.tareWeight(), k.netWeight(), k.grossWeight())) {
                erros.add(new FieldIssue(base + "grossWeight", MSG_PESOS));
            }
        }
    }

    /** Verdadeiro se algum peso falta ou se |bruto - (tara + liquido)| &lt;= 0,01. */
    static boolean pesosConsistentes(BigDecimal tara, BigDecimal liquido, BigDecimal bruto) {
        if (tara == null || liquido == null || bruto == null) {
            return true;
        }
        return bruto.subtract(tara.add(liquido)).abs().compareTo(TOLERANCIA) <= 0;
    }
}
