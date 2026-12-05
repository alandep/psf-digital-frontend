package com.eip.modules.logistics.domain.model;

/**
 * Validador puro do numero IMO de navio (Formula F3): exatamente 7 digitos ASCII e
 * {@code (d1*7 + d2*6 + d3*5 + d4*4 + d5*3 + d6*2) mod 10 = d7}. Sem normalizacao: espacos,
 * prefixo "IMO" e digitos nao ASCII tornam o numero invalido.
 */
public final class ImoValidator {

    public static final int LENGTH = 7;

    private ImoValidator() {
    }

    /** {@code true} se o texto e um numero IMO com digito verificador correto. */
    public static boolean isValid(String imo) {
        if (imo == null || imo.length() != LENGTH) {
            return false;
        }
        for (int i = 0; i < LENGTH; i++) {
            char c = imo.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return checkDigit(imo.substring(0, LENGTH - 1)) == imo.charAt(LENGTH - 1) - '0';
    }

    /** Digito verificador dos 6 primeiros digitos (os 6 caracteres devem ser digitos ASCII). */
    public static int checkDigit(String first6) {
        int sum = 0;
        for (int i = 0; i < LENGTH - 1; i++) {
            sum += (first6.charAt(i) - '0') * (LENGTH - i);
        }
        return sum % 10;
    }
}
