package com.eip.modules.logistics.domain.model;

/**
 * Validador puro do numero de container ISO 6346: 4 letras maiusculas, 6 digitos de serie e 1
 * digito verificador. As letras valem 10..38 pulando os multiplos de 11 (A=10, B=12, ... L=23,
 * ... V=34 ... Z=38); cada um dos 10 primeiros caracteres e multiplicado por 2^posicao, a soma
 * tomada mod 11 e o resto 10 vira 0.
 */
public final class Iso6346 {

    public static final int LENGTH = 11;

    private Iso6346() {
    }

    /** {@code true} se o texto (sem normalizacao) e um numero ISO 6346 com digito verificador correto. */
    public static boolean isValid(String number) {
        if (number == null || number.length() != LENGTH) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            char c = number.charAt(i);
            if (c < 'A' || c > 'Z') {
                return false;
            }
        }
        for (int i = 4; i < LENGTH; i++) {
            char c = number.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return checkDigit(number.substring(0, 10)) == number.charAt(10) - '0';
    }

    /** Digito verificador dos 10 primeiros caracteres (4 letras maiusculas + 6 digitos). */
    public static int checkDigit(String first10) {
        int sum = 0;
        for (int i = 0; i < 10; i++) {
            sum += charValue(first10.charAt(i)) * (1 << i);
        }
        return (sum % 11) % 10;
    }

    private static int charValue(char c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        int value = 10;
        for (char letra = 'A'; letra < c; letra++) {
            value++;
            if (value % 11 == 0) {
                value++;
            }
        }
        return value;
    }
}
