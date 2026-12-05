package com.eip.modules.logistics.domain.model;

import java.util.Arrays;
import java.util.Optional;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Tamanho do container da tela Containers. O valor de fio e exatamente {@code 20FT}, {@code 40FT},
 * {@code 40HC} ou {@code 45HC}. Nao confundir com {@link ContainerType} (vocabulario legado do
 * embarque); a conversao esta em {@link ContainerVocabularioMapa}.
 */
public enum ContainerSize {
    FT20("20FT"),
    FT40("40FT"),
    HC40("40HC"),
    HC45("45HC");

    private final String code;

    ContainerSize(String code) {
        this.code = code;
    }

    /** Valor de fio e de banco. */
    @JsonValue
    public String code() {
        return code;
    }

    /** Interpreta um codigo exato; vazio para {@code null} ou qualquer outro valor. */
    public static Optional<ContainerSize> fromCode(String value) {
        return Arrays.stream(values()).filter(s -> s.code.equals(value)).findFirst();
    }

    @JsonCreator
    static ContainerSize fromJson(String value) {
        return fromCode(value)
                .orElseThrow(() -> new IllegalArgumentException("Tamanho de container invalido: " + value));
    }

    @Override
    public String toString() {
        return code;
    }
}
