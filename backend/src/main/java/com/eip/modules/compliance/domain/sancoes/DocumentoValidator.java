package com.eip.modules.compliance.domain.sancoes;

/** Validacao pura de CPF e CNPJ (digitos verificadores) usada por Due Diligence e Sancoes. */
public final class DocumentoValidator {

    private DocumentoValidator() {
    }

    public static String digitos(String v) {
        return v == null ? "" : v.replaceAll("\\D", "");
    }

    public static boolean cpfValido(String raw) {
        String d = digitos(raw);
        if (d.length() != 11 || d.chars().distinct().count() == 1) {
            return false;
        }
        return dv(d, 9, 10) == d.charAt(9) - '0' && dv(d, 10, 11) == d.charAt(10) - '0';
    }

    public static boolean cnpjValido(String raw) {
        String d = digitos(raw);
        if (d.length() != 14 || d.chars().distinct().count() == 1) {
            return false;
        }
        int[] p1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] p2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        return dvCnpj(d, p1) == d.charAt(12) - '0' && dvCnpj(d, p2) == d.charAt(13) - '0';
    }

    /** Tax ID estrangeiro: 3 a 30 caracteres alfanumericos (aceita - . / e espaco). */
    public static boolean taxIdValido(String raw) {
        return raw != null && raw.trim().matches("[A-Za-z0-9][A-Za-z0-9 ./-]{2,29}");
    }

    private static int dv(String d, int n, int peso) {
        int s = 0;
        for (int i = 0; i < n; i++) {
            s += (d.charAt(i) - '0') * (peso - i);
        }
        int r = (s * 10) % 11;
        return r == 10 ? 0 : r;
    }

    private static int dvCnpj(String d, int[] pesos) {
        int s = 0;
        for (int i = 0; i < pesos.length; i++) {
            s += (d.charAt(i) - '0') * pesos[i];
        }
        int r = s % 11;
        return r < 2 ? 0 : 11 - r;
    }
}
