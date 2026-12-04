package com.eip.modules.logistics.domain.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Tracking status vocabulary, serialized exactly as "On Time", "Risk", "Delayed".
 */
public enum TrackingStatus {
    ON_TIME("On Time"),
    RISK("Risk"),
    DELAYED("Delayed");

    private final String label;

    TrackingStatus(String label) {
        this.label = label;
    }

    @JsonValue
    public String label() {
        return label;
    }

    @JsonCreator
    public static TrackingStatus fromLabel(String value) {
        for (TrackingStatus s : values()) {
            if (s.label.equals(value)) {
                return s;
            }
        }
        throw new IllegalArgumentException("Unknown tracking status: " + value);
    }

    @Override
    public String toString() {
        return label;
    }
}
