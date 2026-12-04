package com.eip.modules.logistics.domain.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Single source of truth for the shipment lifecycle vocabulary
 * (same values as V9 {@code embarque.status} and {@link EmbarqueStatus}).
 */
public enum ShipmentStatus {
    PLANEJADO,
    EM_TRANSITO,
    ENTREGUE,
    CANCELADO;

    private static final Map<ShipmentStatus, Set<ShipmentStatus>> TRANSITIONS =
            new EnumMap<>(ShipmentStatus.class);

    static {
        TRANSITIONS.put(PLANEJADO, EnumSet.of(EM_TRANSITO, CANCELADO));
        TRANSITIONS.put(EM_TRANSITO, EnumSet.of(ENTREGUE, CANCELADO));
        TRANSITIONS.put(ENTREGUE, EnumSet.noneOf(ShipmentStatus.class));
        TRANSITIONS.put(CANCELADO, EnumSet.noneOf(ShipmentStatus.class));
    }

    /** Wire value, exactly the constant name. */
    @JsonValue
    public String wireValue() {
        return name();
    }

    @JsonCreator
    public static ShipmentStatus fromWire(String value) {
        return ShipmentStatus.valueOf(value);
    }

    /** Targets reachable from this status. */
    public Set<ShipmentStatus> allowedTargets() {
        return EnumSet.copyOf(TRANSITIONS.get(this));
    }

    public boolean canTransitionTo(ShipmentStatus target) {
        return target != null && TRANSITIONS.get(this).contains(target);
    }
}
