package com.eip.modules.integration.domain.model;

/** Capacidade oferecida (ou nao) por uma integracao. */
public record Capability(String name, boolean available, String note) {
}
