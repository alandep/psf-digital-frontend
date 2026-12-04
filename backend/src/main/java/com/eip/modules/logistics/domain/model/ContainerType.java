package com.eip.modules.logistics.domain.model;

import java.util.Arrays;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Allowed container types. The serialized form is exactly {@code 20GP}, {@code 40HC},
 * {@code 40HQ} and {@code BULK}.
 */
public enum ContainerType {
    GP20("20GP"),
    HC40("40HC"),
    HQ40("40HQ"),
    BULK("BULK");

    private final String code;

    ContainerType(String code) {
        this.code = code;
    }

    /** Exact string used in the API and database. */
    @JsonValue
    public String code() {
        return code;
    }

    /** Parses an exact code; returns empty for {@code null} or any other value. */
    public static Optional<ContainerType> fromCode(String value) {
        return Arrays.stream(values()).filter(t -> t.code.equals(value)).findFirst();
    }

    @JsonCreator
    static ContainerType fromJson(String value) {
        return fromCode(value)
                .orElseThrow(() -> new IllegalArgumentException("Tipo de container invalido: " + value));
    }

    @Override
    public String toString() {
        return code;
    }
}
