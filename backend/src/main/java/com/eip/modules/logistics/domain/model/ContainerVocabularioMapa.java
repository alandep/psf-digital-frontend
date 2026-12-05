package com.eip.modules.logistics.domain.model;

import java.util.Optional;

/**
 * Mapa entre o vocabulario legado de container do embarque ({@link ContainerType}: 20GP, 40HC,
 * 40HQ, BULK) e o vocabulario da tela Containers (tamanho + tipo de equipamento). Ponto de
 * atencao A2 do design. Funcoes puras e totais.
 *
 * <pre>
 * legado -> tela:  20GP -> 20FT/DRY   40HC -> 40HC/DRY   40HQ -> 40HC/DRY   BULK -> sem dado
 * tela -> legado:  20FT -> 20GP       40FT -> 40HC       40HC -> 40HQ        45HC -> 40HQ
 * </pre>
 */
public final class ContainerVocabularioMapa {

    /** Par tamanho + tipo de equipamento da tela Containers. */
    public record Equipamento(ContainerSize tamanho, EquipmentType tipo) {
    }

    private ContainerVocabularioMapa() {
    }

    /** Legado -> tela. Vazio para {@code BULK} ou {@code null} (Sem_Dados). */
    public static Optional<Equipamento> paraTela(ContainerType legado) {
        if (legado == null) {
            return Optional.empty();
        }
        return switch (legado) {
            case GP20 -> Optional.of(new Equipamento(ContainerSize.FT20, EquipmentType.DRY));
            case HC40, HQ40 -> Optional.of(new Equipamento(ContainerSize.HC40, EquipmentType.DRY));
            case BULK -> Optional.empty();
        };
    }

    /** Tela -> legado, para manter a aba Containers do embarque com um dos quatro valores. */
    public static ContainerType paraLegado(ContainerSize tamanho) {
        return switch (tamanho) {
            case FT20 -> ContainerType.GP20;
            case FT40 -> ContainerType.HC40;
            case HC40, HC45 -> ContainerType.HQ40;
        };
    }
}
