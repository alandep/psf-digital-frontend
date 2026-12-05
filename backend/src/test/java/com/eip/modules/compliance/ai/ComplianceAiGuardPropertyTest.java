package com.eip.modules.compliance.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 13: Descarte de alucinação numérica no
 * texto de IA.
 *
 * <p><b>Validates: Requirements 26.6</b>
 */
class ComplianceAiGuardPropertyTest {

    /** Trecho do texto: palavras simples (sem digitos) com um token opcional; flag indica se o token consta da entrada. */
    record Seg(String words, String token, boolean inInput) {
        String render() {
            return token == null ? words : words + " " + token;
        }
    }

    @Provide
    Arbitrary<List<String>> uniqueTokens() {
        Arbitrary<String> numbers = Arbitraries.strings().numeric().ofMinLength(3).ofMaxLength(8)
                .map(s -> "1" + s);
        Arbitrary<String> codes = Combinators.combine(
                Arbitraries.strings().withCharRange('A', 'Z').ofLength(4),
                Arbitraries.strings().numeric().ofLength(7)).as((a, b) -> a + b);
        Arbitrary<String> dates = Combinators.combine(
                Arbitraries.integers().between(2020, 2030),
                Arbitraries.integers().between(1, 12),
                Arbitraries.integers().between(1, 28))
                .as((y, m, d) -> String.format("%04d-%02d-%02d", y, m, d));
        return Arbitraries.oneOf(numbers, codes, dates).list().ofMinSize(1).ofMaxSize(12).uniqueElements();
    }

    @Provide
    Arbitrary<List<Seg>> segments() {
        Arbitrary<String> words = Arbitraries.strings().withCharRange('a', 'z').ofMinLength(2).ofMaxLength(8)
                .list().ofMinSize(1).ofMaxSize(5).map(l -> String.join(" ", l));
        return uniqueTokens().flatMap(tokens -> {
            Arbitrary<Seg> seg = Combinators.combine(words, Arbitraries.of(tokens), Arbitraries.of(true, false),
                    Arbitraries.of(true, false)).as((w, t, withToken, present) ->
                            withToken ? new Seg(w, t, present) : new Seg(w, null, true));
            return seg.list().ofMinSize(1).ofMaxSize(10).map(segs -> {
                // um token e "presente" ou "ausente" de forma consistente em todo o texto
                Set<String> present = new LinkedHashSet<>();
                Set<String> absent = new LinkedHashSet<>();
                List<Seg> out = new ArrayList<>();
                for (Seg s : segs) {
                    if (s.token() == null) {
                        out.add(s);
                        continue;
                    }
                    boolean in = present.contains(s.token()) || (!absent.contains(s.token()) && s.inInput());
                    (in ? present : absent).add(s.token());
                    out.add(new Seg(s.words(), s.token(), in));
                }
                return out;
            });
        });
    }

    @Property(tries = 200)
    void onlySegmentsWithTokensAbsentFromInputAreDiscarded(@ForAll("segments") List<Seg> segs) {
        StringBuilder input = new StringBuilder("dados de entrada:");
        for (Seg s : segs) {
            if (s.token() != null && s.inInput()) {
                input.append(' ').append(s.token());
            }
        }
        String text = String.join("\n", segs.stream().map(Seg::render).toList());

        ComplianceAiGuard.Result r = ComplianceAiGuard.sanitize(text, input.toString());

        List<String> expectedKept = segs.stream().filter(s -> s.token() == null || s.inInput())
                .map(Seg::render).toList();
        long expectedDiscarded = segs.stream().filter(s -> s.token() != null && !s.inInput()).count();
        String expectedText = expectedKept.isEmpty() ? ComplianceAiGuard.NO_INFO : String.join(" ", expectedKept);

        assertThat(r.discardedSegments()).isEqualTo((int) expectedDiscarded);
        assertThat(r.text()).isEqualTo(expectedText);
        // (a igualdade exata do texto acima ja garante que nenhum trecho com token ausente sobrevive; checar por
        // substring gera falso positivo quando um token ausente e substring de outro token mantido)
    }
}
