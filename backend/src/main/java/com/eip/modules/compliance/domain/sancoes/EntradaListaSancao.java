package com.eip.modules.compliance.domain.sancoes;

import com.eip.modules.compliance.domain.model.TipoEntidadeSancao;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Entrada_Lista: registro de uma entidade sancionada dentro de uma Lista_Sancoes (Requisito 10).
 *
 * <p>Valor imutavel e canonico: textos aparados, aliases/identificadores sem vazios, pais em
 * maiusculas, campos opcionais vazios viram {@code null}. A canonicalizacao e idempotente, o que
 * sustenta o round-trip parse -> print -> parse do {@link ImportadorSancoes}/{@link PrinterSancoes}.
 * Textos livres (nome, alias, identificador, motivo) nao podem conter {@code |} (separador de
 * multiplos valores no CSV) nos campos de lista.
 */
public record EntradaListaSancao(
        String nome,
        List<String> aliases,
        TipoEntidadeSancao tipo,
        String paisCodigo,
        List<String> identificadores,
        String motivo,
        LocalDate dataInclusao) {

    private static final Pattern PAIS = Pattern.compile("[A-Z]{2,3}");

    public EntradaListaSancao {
        nome = nome == null ? "" : nome.strip();
        if (nome.isEmpty()) {
            throw new IllegalArgumentException("nome vazio");
        }
        Objects.requireNonNull(tipo, "tipo");
        aliases = limparLista(aliases, "alias");
        identificadores = limparLista(identificadores, "identificador");
        paisCodigo = vazioParaNulo(paisCodigo);
        if (paisCodigo != null) {
            paisCodigo = paisCodigo.toUpperCase(java.util.Locale.ROOT);
            if (!PAIS.matcher(paisCodigo).matches()) {
                throw new IllegalArgumentException("pais invalido: " + paisCodigo);
            }
        }
        motivo = vazioParaNulo(motivo);
        if (contemSubstituto(nome) || contemSubstituto(motivo) || aliases.stream().anyMatch(EntradaListaSancao::contemSubstituto)
                || identificadores.stream().anyMatch(EntradaListaSancao::contemSubstituto)) {
            throw new IllegalArgumentException("codificacao invalida");
        }
    }

    /** U+FFFD indica byte malformado na decodificacao UTF-8. */
    private static boolean contemSubstituto(String texto) {
        return texto != null && texto.indexOf('\uFFFD') >= 0;
    }

    private static String vazioParaNulo(String valor) {
        if (valor == null) {
            return null;
        }
        String aparado = valor.strip();
        return aparado.isEmpty() ? null : aparado;
    }

    private static List<String> limparLista(List<String> valores, String rotulo) {
        if (valores == null) {
            return List.of();
        }
        return valores.stream()
                .filter(Objects::nonNull)
                .map(String::strip)
                .filter(v -> !v.isEmpty())
                .peek(v -> {
                    if (v.indexOf(ImportadorSancoes.SEPARADOR_MULTIPLOS) >= 0) {
                        throw new IllegalArgumentException(
                                rotulo + " nao pode conter '" + ImportadorSancoes.SEPARADOR_MULTIPLOS + "': " + v);
                    }
                })
                .toList();
    }
}
