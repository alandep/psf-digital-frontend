package com.eip.modules.compliance.domain.sancoes;

import com.eip.modules.compliance.domain.model.StatusVerificacaoSancao;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Motor_Correspondencia: pure, deterministic sanctions matching (Formula R6). No I/O, no clock,
 * no AI. Names are normalized (lower case, no accents, no punctuation, collapsed spaces, legal
 * forms removed) and compared with Jaro-Winkler similarity. Not a Spring bean on purpose; the
 * domain stays framework free and application services instantiate it.
 *
 * <p>Provides {@link #normalizar}, {@link #similaridade} and {@link #verificar}.
 */
public final class MotorCorrespondencia {

    private static final Pattern MARCAS_DIACRITICAS = Pattern.compile("\\p{M}+");
    private static final Pattern NAO_ALFANUMERICO = Pattern.compile("[^\\p{L}\\p{N}]+");

    /** Winkler scaling factor and the maximum common prefix length that receives the boost. */
    private static final double FATOR_WINKLER = 0.1;
    private static final int PREFIXO_MAXIMO = 4;
    /** Winkler boost is only applied when the Jaro similarity exceeds this value. */
    private static final double LIMITE_BOOST = 0.7;

    /**
     * Legal forms removed from names, already in normalized form (lower case, no accents or
     * punctuation). Single-token forms are matched as whole tokens, never as substrings.
     */
    static final Set<String> FORMAS_JURIDICAS_TOKEN = Set.of(
            "ltda", "sa", "eireli", "epp", "inc", "incorporated", "corp", "corporation", "llc", "llp",
            "ltd", "limited", "plc", "gmbh", "ag", "bv", "nv", "sarl", "srl", "spa", "sas", "co",
            "company", "oy", "kg");

    /** Two-token legal forms such as "S.A." and "S.L." once punctuation became spaces. */
    private static final List<List<String>> FORMAS_JURIDICAS_SEQUENCIA = List.of(
            List.of("s", "a"), List.of("s", "l"), List.of("s", "r", "l"), List.of("l", "l", "c"),
            List.of("l", "t", "d", "a"), List.of("p", "l", "c"));

    private MotorCorrespondencia() {
    }

    // --------------------------------------------------------------- verificar

    /** Entity being verified. {@code documento} may be {@code null} or blank. */
    public record EntidadeVerificada(String nome, String documento) {
    }

    /** A persisted Entrada_Lista together with its id; matches never exist without one (Req 11.12). */
    public record EntradaPersistida(long id, EntradaListaSancao entrada) {
        public EntradaPersistida {
            java.util.Objects.requireNonNull(entrada, "entrada");
        }
    }

    /**
     * Previous analyst decision for the pair (entity, Entrada_Lista), with the Entrada_Lista as it
     * was when the decision was taken. A {@code FALSO_POSITIVO} persists only while the entry is
     * unchanged (Req 11.11).
     */
    public record DecisaoAnterior(long entradaId, StatusVerificacaoSancao status, EntradaListaSancao entradaNaDecisao) {
    }

    /**
     * Result of one verification. {@code entradaId} is {@code null} only for the single
     * {@code SEM_MATCH} result; {@code similaridade} is in [0, 1] and {@code confianca} is the
     * rounded percentage (0 for {@code SEM_MATCH}).
     */
    public record Resultado(Long entradaId, StatusVerificacaoSancao status, double similaridade, int confianca) {
    }

    /**
     * Verifies an entity against persisted list entries (Formula R6). An entry matches
     * ({@code MATCH_POTENCIAL}) when the best similarity among its name and aliases is at least
     * {@code limiar}, or when the unmasked document equals one of its identifiers (confidence
     * 100). A match whose pair has a previous {@code FALSO_POSITIVO} decision on an unchanged
     * entry stays {@code FALSO_POSITIVO}. When no entry matches, a single {@code SEM_MATCH}
     * result is returned. Results follow the order of {@code entradas}; the method is
     * deterministic and has no I/O.
     *
     * @param limiar similarity threshold in [0, 1] (default configured per tenant: 0.85)
     * @param decisoesAnteriores previous decisions; may be {@code null}
     */
    public static List<Resultado> verificar(EntidadeVerificada entidade, List<EntradaPersistida> entradas,
            double limiar, List<DecisaoAnterior> decisoesAnteriores) {
        java.util.Objects.requireNonNull(entidade, "entidade");
        if (Double.isNaN(limiar) || limiar < 0.0 || limiar > 1.0) {
            throw new IllegalArgumentException("limiar fora de [0, 1]: " + limiar);
        }
        String nomeNormalizado = normalizar(entidade.nome());
        String documento = normalizarDocumento(entidade.documento());
        List<Resultado> resultados = new ArrayList<>();
        if (entradas != null) {
            for (EntradaPersistida persistida : entradas) {
                EntradaListaSancao entrada = persistida.entrada();
                boolean porDocumento = !documento.isEmpty() && entrada.identificadores().stream()
                        .anyMatch(id -> documento.equals(normalizarDocumento(id)));
                double similaridade = porDocumento ? 1.0 : melhorSimilaridade(nomeNormalizado, entrada);
                if (!porDocumento && similaridade < limiar) {
                    continue;
                }
                StatusVerificacaoSancao status = foiFalsoPositivo(persistida, decisoesAnteriores)
                        ? StatusVerificacaoSancao.FALSO_POSITIVO
                        : StatusVerificacaoSancao.MATCH_POTENCIAL;
                int confianca = porDocumento ? 100 : (int) Math.round(similaridade * 100.0);
                resultados.add(new Resultado(persistida.id(), status, similaridade, confianca));
            }
        }
        if (resultados.isEmpty()) {
            resultados.add(new Resultado(null, StatusVerificacaoSancao.SEM_MATCH, 0.0, 0));
        }
        return List.copyOf(resultados);
    }

    private static double melhorSimilaridade(String nomeNormalizado, EntradaListaSancao entrada) {
        if (nomeNormalizado.isEmpty()) {
            return 0.0;
        }
        double melhor = 0.0;
        List<String> nomes = new ArrayList<>(entrada.aliases().size() + 1);
        nomes.add(entrada.nome());
        nomes.addAll(entrada.aliases());
        for (String nome : nomes) {
            if (normalizar(nome).isEmpty()) {
                continue;
            }
            melhor = Math.max(melhor, similaridade(nomeNormalizado, nome));
        }
        return melhor;
    }

    private static boolean foiFalsoPositivo(EntradaPersistida persistida, List<DecisaoAnterior> decisoes) {
        if (decisoes == null) {
            return false;
        }
        return decisoes.stream().anyMatch(d -> d != null
                && d.entradaId() == persistida.id()
                && d.status() == StatusVerificacaoSancao.FALSO_POSITIVO
                && persistida.entrada().equals(d.entradaNaDecisao()));
    }

    /** Removes mask characters (anything not letter or digit) and upper-cases. */
    private static String normalizarDocumento(String documento) {
        if (documento == null) {
            return "";
        }
        return NAO_ALFANUMERICO.matcher(documento).replaceAll("").toUpperCase(Locale.ROOT);
    }

    // --------------------------------------------------------------- normalizar

    /**
     * Normalizes a name: lower case, accents removed, punctuation removed, spaces collapsed and
     * legal forms removed. When removing the legal forms would leave nothing, the name without
     * the removal is returned, so a non-blank name never normalizes to an empty text. The result
     * is idempotent: {@code normalizar(normalizar(x)).equals(normalizar(x))}.
     *
     * @param nome raw name; {@code null} is treated as empty
     * @return the normalized name, possibly empty when the input has no letters or digits
     */
    public static String normalizar(String nome) {
        if (nome == null) {
            return "";
        }
        String decomposto = Normalizer.normalize(nome, Normalizer.Form.NFD);
        String semAcento = MARCAS_DIACRITICAS.matcher(decomposto).replaceAll("");
        String minusculo = semAcento.toLowerCase(Locale.ROOT);
        String base = NAO_ALFANUMERICO.matcher(minusculo).replaceAll(" ").trim();
        if (base.isEmpty()) {
            return "";
        }
        List<String> tokens = new ArrayList<>(List.of(base.split(" ")));
        boolean alterou = true;
        while (alterou) {
            alterou = removerUmaForma(tokens);
        }
        return tokens.isEmpty() ? base : String.join(" ", tokens);
    }

    /** Removes the first legal form found; returns whether something was removed. */
    private static boolean removerUmaForma(List<String> tokens) {
        for (int i = 0; i < tokens.size(); i++) {
            if (FORMAS_JURIDICAS_TOKEN.contains(tokens.get(i))) {
                tokens.remove(i);
                return true;
            }
        }
        for (List<String> sequencia : FORMAS_JURIDICAS_SEQUENCIA) {
            int n = sequencia.size();
            for (int i = 0; i + n <= tokens.size(); i++) {
                if (tokens.subList(i, i + n).equals(sequencia)) {
                    tokens.subList(i, i + n).clear();
                    return true;
                }
            }
        }
        return false;
    }

    // --------------------------------------------------------------- similaridade

    /**
     * Jaro-Winkler similarity between two names, after {@link #normalizar normalization}. The
     * value is in {@code [0, 1]}, symmetric ({@code similaridade(a, b) == similaridade(b, a)})
     * and equals 1 when both names have the same normalized text. When exactly one normalized
     * name is empty the similarity is 0; when both are empty it is 1 (same normalized text).
     */
    public static double similaridade(String a, String b) {
        String na = normalizar(a);
        String nb = normalizar(b);
        if (na.equals(nb)) {
            return 1.0;
        }
        if (na.isEmpty() || nb.isEmpty()) {
            return 0.0;
        }
        // Canonical operand order makes the greedy matching below symmetric by construction.
        if (na.compareTo(nb) > 0) {
            String tmp = na;
            na = nb;
            nb = tmp;
        }
        return jaroWinkler(na.codePoints().toArray(), nb.codePoints().toArray());
    }

    private static double jaroWinkler(int[] s1, int[] s2) {
        double jaro = jaro(s1, s2);
        if (jaro <= LIMITE_BOOST) {
            return jaro;
        }
        int limite = Math.min(PREFIXO_MAXIMO, Math.min(s1.length, s2.length));
        int prefixo = 0;
        while (prefixo < limite && s1[prefixo] == s2[prefixo]) {
            prefixo++;
        }
        double resultado = jaro + prefixo * FATOR_WINKLER * (1.0 - jaro);
        return Math.min(1.0, Math.max(0.0, resultado));
    }

    private static double jaro(int[] s1, int[] s2) {
        int janela = Math.max(0, Math.max(s1.length, s2.length) / 2 - 1);
        boolean[] usado1 = new boolean[s1.length];
        boolean[] usado2 = new boolean[s2.length];
        int correspondencias = 0;
        for (int i = 0; i < s1.length; i++) {
            int inicio = Math.max(0, i - janela);
            int fim = Math.min(s2.length - 1, i + janela);
            for (int j = inicio; j <= fim; j++) {
                if (!usado2[j] && s1[i] == s2[j]) {
                    usado1[i] = true;
                    usado2[j] = true;
                    correspondencias++;
                    break;
                }
            }
        }
        if (correspondencias == 0) {
            return 0.0;
        }
        int transposicoes = 0;
        int k = 0;
        for (int i = 0; i < s1.length; i++) {
            if (usado1[i]) {
                while (!usado2[k]) {
                    k++;
                }
                if (s1[i] != s2[k]) {
                    transposicoes++;
                }
                k++;
            }
        }
        double m = correspondencias;
        double t = transposicoes / 2.0;
        return (m / s1.length + m / s2.length + (m - t) / m) / 3.0;
    }
}
