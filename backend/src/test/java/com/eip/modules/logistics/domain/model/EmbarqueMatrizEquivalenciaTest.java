package com.eip.modules.logistics.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import com.eip.platform.error.BusinessRuleException;

/** Os atalhos legados (transito/concluir/cancelar) seguem a mesma matriz de {@link ShipmentStatus}. */
class EmbarqueMatrizEquivalenciaTest {

    private static Embarque embarque(EmbarqueStatus status) {
        return new Embarque(EmbarqueId.novo(), UUID.randomUUID(), UUID.randomUUID(), "R", status, null, null,
                null, null, null, null, "MARITIMO", 0L, null);
    }

    private static void confere(ShipmentStatus destino, Consumer<Embarque> acao) {
        for (EmbarqueStatus origem : EmbarqueStatus.values()) {
            Embarque e = embarque(origem);
            boolean esperado = ShipmentStatus.valueOf(origem.name()).canTransitionTo(destino);
            boolean aplicou;
            try {
                acao.accept(e);
                aplicou = true;
            } catch (BusinessRuleException ex) {
                aplicou = false;
            }
            assertThat(aplicou).as("%s -> %s", origem, destino).isEqualTo(esperado);
            assertThat(e.status().name()).isEqualTo(esperado ? destino.name() : origem.name());
        }
    }

    @Test
    void iniciarTransitoSegueAMatriz() {
        confere(ShipmentStatus.EM_TRANSITO, Embarque::iniciarTransito);
    }

    @Test
    void concluirSegueAMatriz() {
        confere(ShipmentStatus.ENTREGUE, Embarque::concluir);
    }

    @Test
    void cancelarSegueAMatriz() {
        confere(ShipmentStatus.CANCELADO, Embarque::cancelar);
    }
}
