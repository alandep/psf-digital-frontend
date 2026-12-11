package com.eip.platform.validation;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Validacoes e normalizacoes de campos de cadastro reutilizadas pelos modulos (CPF/CNPJ, e-mail, telefone, texto). */
public final class Campos {

    public static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private Campos() {
    }

    /** Texto sem caracteres de controle, aparado e truncado; vazio vira {@code null}. */
    public static String texto(String v, int max) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.replaceAll("[\\p{Cntrl}]", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    public static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    /** Minusculas sem acentos, para busca. */
    public static String norm(String s) {
        return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).trim();
    }

    /** Chave de documento: so letras e digitos, maiusculas. */
    public static String chaveDocumento(String doc) {
        return doc == null ? "" : doc.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
    }

    public static boolean emailValido(String e) {
        return e != null && e.length() <= 200 && EMAIL.matcher(e).matches();
    }

    /** 8 a 15 digitos (E.164 sem o +). */
    public static boolean telefoneValido(String t) {
        String d = t == null ? "" : t.replaceAll("\\D", "");
        return d.length() >= 8 && d.length() <= 15;
    }

    /** Tax ID estrangeiro: 3 a 30 caracteres alfanumericos com . / - e espaco. */
    public static boolean taxIdValido(String t) {
        return t != null && t.matches("[A-Za-z0-9][A-Za-z0-9 ./-]{2,29}");
    }

    public static boolean cpf(String d) {
        if (d == null || d.length() != 11 || !d.chars().allMatch(Character::isDigit) || d.chars().distinct().count() == 1) {
            return false;
        }
        for (int n = 9; n <= 10; n++) {
            int s = 0;
            for (int i = 0; i < n; i++) {
                s += (d.charAt(i) - '0') * (n + 1 - i);
            }
            int r = (s * 10) % 11;
            if ((r == 10 ? 0 : r) != d.charAt(n) - '0') {
                return false;
            }
        }
        return true;
    }

    public static boolean cnpj(String d) {
        if (d == null || d.length() != 14 || !d.chars().allMatch(Character::isDigit) || d.chars().distinct().count() == 1) {
            return false;
        }
        int[] p1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] p2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        return dv(d, p1) == d.charAt(12) - '0' && dv(d, p2) == d.charAt(13) - '0';
    }

    private static int dv(String d, int[] p) {
        int s = 0;
        for (int i = 0; i < p.length; i++) {
            s += (d.charAt(i) - '0') * p[i];
        }
        int r = s % 11;
        return r < 2 ? 0 : 11 - r;
    }

    /** Detecta PDF/PNG/JPEG pelos bytes iniciais; {@code null} se nao for um deles. */
    public static String mimeDocumento(byte[] b) {
        if (b == null || b.length < 4) {
            return null;
        }
        if (b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') {
            return "application/pdf";
        }
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if ((b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        return null;
    }
}
