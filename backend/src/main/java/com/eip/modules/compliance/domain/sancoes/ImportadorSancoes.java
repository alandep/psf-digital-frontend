package com.eip.modules.compliance.domain.sancoes;

import com.eip.modules.compliance.domain.model.TipoEntidadeSancao;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.UnaryOperator;

/**
 * Importador_Sancoes: parser puro do CSV de lista de sancoes (Requisitos 10.2, 10.6, 10.8, 10.9).
 *
 * <p>Layout documentado (UTF-8, separador {@code ;}, aspas {@code "} no padrao RFC 4180, primeira
 * linha de cabecalho obrigatoria e nesta ordem):
 *
 * <pre>
 * nome;aliases;tipo;pais;identificadores;motivo;dataInclusao
 * </pre>
 *
 * <ul>
 *   <li>{@code nome}: obrigatorio.
 *   <li>{@code aliases} e {@code identificadores}: varios valores separados por {@code |}.
 *   <li>{@code tipo}: PESSOA_FISICA, PESSOA_JURIDICA, EMBARCACAO ou AERONAVE.
 *   <li>{@code pais}: codigo ISO de 2 ou 3 letras (opcional).
 *   <li>{@code dataInclusao}: {@code yyyy-MM-dd} (opcional).
 * </ul>
 *
 * Linhas invalidas (nome vazio, codificacao invalida, colunas ausentes/excedentes, tipo, pais ou data
 * invalidos) sao rejeitadas com numero e motivo; as demais sao devolvidas, e o chamador so as persiste
 * quando o usuario confirma a importacao parcial. Entradas repetidas no arquivo (mesmo nome
 * normalizado, tipo e identificadores) sao fundidas: a ultima ocorrencia substitui a anterior.
 */
public final class ImportadorSancoes {

    public static final List<String> COLUNAS =
            List.of("nome", "aliases", "tipo", "pais", "identificadores", "motivo", "dataInclusao");
    public static final char SEPARADOR_CAMPOS = ';';
    public static final char SEPARADOR_MULTIPLOS = '|';
    public static final char ASPAS = '"';

    /** Linha rejeitada: numero da linha fisica onde o registro comeca (cabecalho = 1) e motivo. */
    public record LinhaRejeitada(int numeroLinha, String motivo) {}

    /**
     * Resultado da importacao.
     *
     * @param entradas entradas validas, sem duplicatas, na ordem da primeira ocorrencia
     * @param rejeitadas linhas rejeitadas
     * @param duplicadasFundidas quantidade de linhas validas que repetiam uma entrada anterior
     */
    public record Resultado(
            List<EntradaListaSancao> entradas, List<LinhaRejeitada> rejeitadas, int duplicadasFundidas) {
        public boolean temRejeicoes() {
            return !rejeitadas.isEmpty();
        }
    }

    private record Registro(int linha, List<String> campos, String erroSintaxe) {}

    private ImportadorSancoes() {}

    /** Importa bytes UTF-8 usando a normalizacao basica de nome para detectar duplicatas. */
    public static Resultado importar(byte[] conteudo) {
        return importar(conteudo, ImportadorSancoes::normalizarBasico);
    }

    /**
     * Importa bytes UTF-8. Bytes malformados nao derrubam o arquivo: somente as linhas afetadas sao
     * rejeitadas com "codificacao invalida".
     *
     * @param normalizador normalizacao de nome usada na deduplicacao (o servico passa a do
     *     Motor_Correspondencia para coincidir com a UNIQUE da V86)
     */
    public static Resultado importar(byte[] conteudo, UnaryOperator<String> normalizador) {
        return importar(decodificar(conteudo), normalizador);
    }

    public static Resultado importar(String texto) {
        return importar(texto, ImportadorSancoes::normalizarBasico);
    }

    public static Resultado importar(String texto, UnaryOperator<String> normalizador) {
        String corpo = texto == null ? "" : texto;
        if (!corpo.isEmpty() && corpo.charAt(0) == '\uFEFF') {
            corpo = corpo.substring(1);
        }
        List<Registro> registros = dividirRegistros(corpo);
        if (registros.isEmpty()) {
            throw new ArquivoSancoesInvalidoException("Arquivo vazio: cabecalho ausente");
        }
        validarCabecalho(registros.get(0));

        Map<String, EntradaListaSancao> porChave = new LinkedHashMap<>();
        List<LinhaRejeitada> rejeitadas = new ArrayList<>();
        int fundidas = 0;
        for (Registro registro : registros.subList(1, registros.size())) {
            try {
                EntradaListaSancao entrada = converter(registro);
                String chave = chave(entrada, normalizador);
                if (porChave.put(chave, entrada) != null) {
                    fundidas++;
                }
            } catch (IllegalArgumentException e) {
                rejeitadas.add(new LinhaRejeitada(registro.linha(), e.getMessage()));
            }
        }
        return new Resultado(List.copyOf(porChave.values()), List.copyOf(rejeitadas), fundidas);
    }

    /** Normalizacao minima (minusculas, sem acento, sem pontuacao, espacos colapsados). */
    static String normalizarBasico(String nome) {
        String semAcento = Normalizer.normalize(nome, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return semAcento
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^\\p{L}\\p{N}\\s]", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }

    private static String chave(EntradaListaSancao entrada, UnaryOperator<String> normalizador) {
        List<String> ids = entrada.identificadores().stream().sorted().toList();
        return normalizador.apply(entrada.nome()) + '\u0000' + entrada.tipo() + '\u0000' + String.join("\u0001", ids);
    }

    private static String decodificar(byte[] conteudo) {
        byte[] bytes = conteudo == null ? new byte[0] : conteudo;
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            // Bytes invalidos viram U+FFFD; converter() rejeita apenas as linhas afetadas.
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    private static void validarCabecalho(Registro cabecalho) {
        List<String> encontrado = cabecalho.campos().stream().map(String::strip).toList();
        if (cabecalho.erroSintaxe() != null || !encontrado.equals(COLUNAS)) {
            throw new ArquivoSancoesInvalidoException(
                    "Cabecalho invalido: esperado '" + String.join(String.valueOf(SEPARADOR_CAMPOS), COLUNAS) + "'");
        }
    }

    private static EntradaListaSancao converter(Registro registro) {
        if (registro.erroSintaxe() != null) {
            throw new IllegalArgumentException(registro.erroSintaxe());
        }
        List<String> c = registro.campos();
        if (c.size() < COLUNAS.size()) {
            throw new IllegalArgumentException(
                    "colunas ausentes: esperado " + COLUNAS.size() + ", encontrado " + c.size());
        }
        if (c.size() > COLUNAS.size()) {
            throw new IllegalArgumentException(
                    "colunas excedentes: esperado " + COLUNAS.size() + ", encontrado " + c.size());
        }
        for (String campo : c) {
            if (campo.indexOf('\uFFFD') >= 0) {
                throw new IllegalArgumentException("codificacao invalida");
            }
        }
        TipoEntidadeSancao tipo;
        try {
            tipo = TipoEntidadeSancao.valueOf(c.get(2).strip());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("tipo invalido: '" + c.get(2).strip() + "'");
        }
        LocalDate data = null;
        String dataTexto = c.get(6).strip();
        if (!dataTexto.isEmpty()) {
            try {
                data = LocalDate.parse(dataTexto);
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("dataInclusao invalida (use yyyy-MM-dd): '" + dataTexto + "'");
            }
        }
        return new EntradaListaSancao(
                c.get(0), dividirMultiplos(c.get(1)), tipo, c.get(3), dividirMultiplos(c.get(4)), c.get(5), data);
    }

    private static List<String> dividirMultiplos(String valor) {
        if (valor.isBlank()) {
            return List.of();
        }
        return List.of(valor.split("\\" + SEPARADOR_MULTIPLOS, -1));
    }

    /** Divide o texto em registros CSV (RFC 4180), tolerando CRLF/LF e quebras de linha entre aspas. */
    private static List<Registro> dividirRegistros(String texto) {
        List<Registro> registros = new ArrayList<>();
        List<String> campos = new ArrayList<>();
        StringBuilder campo = new StringBuilder();
        boolean entreAspas = false;
        boolean campoComAspas = false;
        boolean aspasFechadas = false;
        String erro = null;
        int linhaAtual = 1;
        int linhaInicio = 1;
        int n = texto.length();

        for (int i = 0; i < n; i++) {
            char ch = texto.charAt(i);
            if (entreAspas) {
                if (ch == ASPAS) {
                    if (i + 1 < n && texto.charAt(i + 1) == ASPAS) {
                        campo.append(ASPAS);
                        i++;
                    } else {
                        entreAspas = false;
                        aspasFechadas = true;
                    }
                } else {
                    if (ch == '\n') {
                        linhaAtual++;
                    }
                    campo.append(ch);
                }
                continue;
            }
            if (ch == ASPAS) {
                if (campo.length() == 0 && !campoComAspas) {
                    entreAspas = true;
                    campoComAspas = true;
                } else if (erro == null) {
                    erro = "aspas inesperadas no meio do campo";
                }
            } else if (ch == SEPARADOR_CAMPOS) {
                campos.add(campo.toString());
                campo.setLength(0);
                campoComAspas = false;
                aspasFechadas = false;
            } else if (ch == '\n' || ch == '\r') {
                if (ch == '\r' && i + 1 < n && texto.charAt(i + 1) == '\n') {
                    i++;
                }
                campos.add(campo.toString());
                adicionar(registros, linhaInicio, campos, erro, campoComAspas);
                campos = new ArrayList<>();
                campo.setLength(0);
                campoComAspas = false;
                aspasFechadas = false;
                erro = null;
                linhaAtual++;
                linhaInicio = linhaAtual;
            } else {
                if (aspasFechadas && erro == null) {
                    erro = "texto apos aspas de fechamento";
                }
                campo.append(ch);
            }
        }
        if (entreAspas && erro == null) {
            erro = "aspas nao fechadas";
        }
        if (campo.length() > 0 || !campos.isEmpty() || campoComAspas) {
            campos.add(campo.toString());
            adicionar(registros, linhaInicio, campos, erro, campoComAspas);
        }
        return registros;
    }

    private static void adicionar(
            List<Registro> registros, int linha, List<String> campos, String erro, boolean teveAspas) {
        boolean emBranco = campos.size() == 1 && campos.get(0).isBlank() && !teveAspas;
        if (!emBranco) {
            registros.add(new Registro(linha, List.copyOf(campos), erro));
        }
    }
}
