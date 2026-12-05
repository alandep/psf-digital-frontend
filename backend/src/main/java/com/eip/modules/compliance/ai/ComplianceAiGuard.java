package com.eip.modules.compliance.ai;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Guarda anti-alucinacao (Req. 26.6): descarta trechos do texto da IA que contem numero, data ou codigo que
 * nao consta da entrada enviada. Pura e deterministica (sem I/O).
 */
public final class ComplianceAiGuard {

    public static final String NO_INFO = "Sem informação";

    /** Token com digito (numero, data, codigo alfanumerico), p.ex. 1.234,50 / 2025-01-31 / 31/01/2025 / MSKU1234567. */
    private static final Pattern TOKEN = Pattern.compile("\\p{L}*\\d[\\p{L}\\d]*(?:[.,/:\\-]\\d[\\p{L}\\d]*)*");
    /** Codigo UN/LOCODE (5 letras maiusculas), p.ex. BRSSZ. */
    private static final Pattern LOCODE = Pattern.compile("(?<![\\p{L}\\d])[A-Z]{5}(?![\\p{L}\\d])");
    private static final Pattern SEGMENT = Pattern.compile("(?<=[.!?;])\\s+(?=[\\p{Lu}\\d])|\\R+");
    private static final Pattern DMY = Pattern.compile("(\\d{1,2})/(\\d{1,2})/(\\d{4})");
    private static final Pattern ISO = Pattern.compile("(\\d{4})-(\\d{2})-(\\d{2})");
    private static final Pattern NUMERIC = Pattern.compile("\\d[\\d.,]*");

    private ComplianceAiGuard() {
    }

    /** Resultado: texto filtrado (ou "Sem informação") e os tokens que causaram descarte. */
    public record Result(String text, int discardedSegments, List<String> offendingTokens) {
        public boolean changed() {
            return discardedSegments > 0;
        }
    }

    public static Result sanitize(String text, String input) {
        if (text == null || text.isBlank()) {
            return new Result(NO_INFO, 0, List.of());
        }
        Set<String> allowed = allowedTokens(input == null ? "" : input);
        String inputUpper = (input == null ? "" : input).toUpperCase(Locale.ROOT);
        List<String> kept = new ArrayList<>();
        Set<String> offending = new LinkedHashSet<>();
        int discarded = 0;
        for (String seg : SEGMENT.split(text.trim())) {
            if (seg.isBlank()) {
                continue;
            }
            List<String> bad = unknownTokens(seg, allowed, inputUpper);
            if (bad.isEmpty()) {
                kept.add(seg.trim());
            } else {
                discarded++;
                offending.addAll(bad);
            }
        }
        String out = kept.isEmpty() ? NO_INFO : String.join(" ", kept);
        return new Result(out, discarded, List.copyOf(offending));
    }

    private static List<String> unknownTokens(String seg, Set<String> allowed, String inputUpper) {
        List<String> bad = new ArrayList<>();
        Matcher m = TOKEN.matcher(seg);
        while (m.find()) {
            String t = trimEnd(m.group());
            if (!matchesAny(t, allowed)) {
                bad.add(t);
            }
        }
        Matcher l = LOCODE.matcher(seg);
        while (l.find()) {
            if (!inputUpper.contains(l.group())) {
                bad.add(l.group());
            }
        }
        return bad;
    }

    private static Set<String> allowedTokens(String input) {
        Set<String> set = new LinkedHashSet<>();
        Matcher m = TOKEN.matcher(input);
        while (m.find()) {
            set.addAll(candidates(trimEnd(m.group())));
        }
        return set;
    }

    private static boolean matchesAny(String token, Set<String> allowed) {
        for (String c : candidates(token)) {
            if (allowed.contains(c)) {
                return true;
            }
        }
        return false;
    }

    /** Formas equivalentes de um token (decimal, so digitos, data ISO/BR). */
    static Set<String> candidates(String token) {
        Set<String> c = new LinkedHashSet<>();
        String t = token.toLowerCase(Locale.ROOT);
        c.add(t);
        Matcher d = DMY.matcher(t);
        if (d.matches()) {
            c.add(String.format("%s-%02d-%02d", d.group(3), Integer.parseInt(d.group(2)), Integer.parseInt(d.group(1))));
        }
        Matcher i = ISO.matcher(t);
        if (i.matches()) {
            c.add(String.format("%02d/%02d/%s", Integer.parseInt(i.group(3)), Integer.parseInt(i.group(2)),
                    i.group(1)));
        } else if (NUMERIC.matcher(t).matches()) {
            c.add(t.replaceAll("[.,]", ""));
            BigDecimal v = decimal(t);
            if (v != null) {
                c.add(v.stripTrailingZeros().toPlainString());
            }
        }
        return c;
    }

    private static BigDecimal decimal(String t) {
        int dot = t.lastIndexOf('.');
        int comma = t.lastIndexOf(',');
        int dec = Math.max(dot, comma);
        String s;
        if (dec < 0) {
            s = t;
        } else {
            boolean mixedOrSingle = (dot >= 0 && comma >= 0) || count(t, t.charAt(dec)) == 1;
            s = mixedOrSingle ? t.substring(0, dec).replaceAll("[.,]", "") + "." + t.substring(dec + 1)
                    : t.replaceAll("[.,]", "");
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int count(String s, char ch) {
        int n = 0;
        for (int k = 0; k < s.length(); k++) {
            if (s.charAt(k) == ch) {
                n++;
            }
        }
        return n;
    }

    private static String trimEnd(String s) {
        int e = s.length();
        while (e > 0 && ".,/:-".indexOf(s.charAt(e - 1)) >= 0) {
            e--;
        }
        return s.substring(0, e);
    }
}
