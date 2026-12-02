package com.eip.modules.customs.domain.model;

import java.util.List;

/** Tipos de certificado de exportacao, com rotulo e orgaos emissores compativeis. */
public enum CertTipo {
    FITOSSANITARIO("Fitossanitário", Authorities.MAPA),
    ORIGEM("Certificado de Origem", Authorities.CAMARA),
    QUALIDADE("Qualidade", Authorities.LAB),
    ANALISE_LABORATORIAL("Análise Laboratorial", Authorities.LAB),
    HALAL("Halal", Authorities.HALAL),
    KOSHER("Kosher", Authorities.KOSHER),
    ORGANICO("Orgânico", Authorities.ORGANICO, Authorities.MAPA),
    SANITARIO("Sanitário (CSI)", Authorities.MAPA),
    FUMIGACAO("Fumigação", Authorities.FUMIGACAO);

    private final String label;
    private final List<String> compatibleAuthorities;

    CertTipo(String label, String... authorities) {
        this.label = label;
        String[] all = java.util.Arrays.copyOf(authorities, authorities.length + 1);
        all[authorities.length] = Authorities.OUTRO;
        this.compatibleAuthorities = List.of(all);
    }

    public String label() {
        return label;
    }

    public boolean compatibleWith(String authority) {
        return authority != null && compatibleAuthorities.stream().anyMatch(a -> a.equalsIgnoreCase(authority.trim()));
    }

    public static CertTipo parse(String value) {
        if (value == null || value.isBlank()) {
            throw DueException.invalid("Tipo de certificado obrigatório.");
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw DueException.invalid("Tipo de certificado inválido: " + value);
        }
    }

    /** Lista de orgaos emissores do backend. */
    public static final class Authorities {
        public static final String MAPA = "MAPA";
        public static final String CAMARA = "Câmaras de comércio/Federações";
        public static final String LAB = "Laboratório credenciado";
        public static final String HALAL = "Certificadora halal";
        public static final String KOSHER = "Certificadora kosher";
        public static final String ORGANICO = "Certificadora orgânica";
        public static final String FUMIGACAO = "Empresa de fumigação credenciada";
        public static final String OUTRO = "Outro";
        public static final List<String> ALL = List.of(MAPA, CAMARA, LAB, HALAL, KOSHER, ORGANICO, FUMIGACAO, OUTRO);

        private Authorities() {
        }
    }
}
