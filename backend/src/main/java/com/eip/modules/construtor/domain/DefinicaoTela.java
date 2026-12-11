package com.eip.modules.construtor.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Esquema fechado de uma tela gerada (Requisito 32): tipos de campo, mascaras e fontes de combo permitidos. A IA e o
 * usuario so produzem valores deste vocabulario; nada vira codigo, SQL ou HTML. Dominio puro, sem framework.
 */
public final class DefinicaoTela {

    /** Tipos de campo. Os mascarados validam o formato no servidor; REFERENCIA aponta para um cadastro do EIP. */
    public enum TipoCampo {
        TEXTO, TEXTO_LONGO, NUMERO, MOEDA, PERCENTUAL, DATA, BOOLEANO, SELECAO, EMAIL, TELEFONE, CPF, CNPJ, CPF_CNPJ,
        CEP, NCM, REFERENCIA
    }

    /** Cadastros do EIP que podem alimentar um combo (nunca campo digitavel). */
    public enum FonteReferencia {
        PAIS, PORTO, CLIENTE, PRODUTO, EXPORTACAO, TRANSPORTADORA, INCOTERM, MOEDA, UNIDADE
    }

    public static final int MAX_CAMPOS = 40;
    public static final int MAX_COLUNAS = 8;
    public static final int MAX_OPCOES = 30;
    private static final Pattern CHAVE = Pattern.compile("[a-z][a-zA-Z0-9]{1,39}");
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    public record Campo(String chave, String rotulo, TipoCampo tipo, boolean obrigatorio, int largura,
            FonteReferencia fonte, List<String> opcoes, String secao, String ajuda) {
    }

    public record Definicao(List<Campo> campos, List<String> colunas) {
    }

    /** Resultado de uma normalizacao: definicao valida e avisos dos itens descartados ou corrigidos. */
    public record Normalizada(Definicao definicao, List<String> avisos) {
    }

    public static final class DefinicaoInvalidaException extends RuntimeException {
        private final String campo;

        public DefinicaoInvalidaException(String campo, String mensagem) {
            super(mensagem);
            this.campo = campo;
        }

        public String campo() {
            return campo;
        }
    }

    private DefinicaoTela() {
    }

    /** Valor bruto de um campo antes da normalizacao (vindo da IA, de um modelo ou do editor). */
    public record CampoBruto(String chave, String rotulo, String tipo, Boolean obrigatorio, Integer largura,
            String fonte, List<String> opcoes, String secao, String ajuda) {
    }

    /**
     * Normaliza e valida: chaves unicas no formato camelCase, tipo e fonte do vocabulario, SELECAO com opcoes, largura
     * 1 ou 2, colunas que existem. Itens invalidos sao descartados com aviso; sem nenhum campo valido, erro.
     */
    public static Normalizada normalizar(List<CampoBruto> brutos, List<String> colunas) {
        List<String> avisos = new ArrayList<>();
        List<Campo> campos = new ArrayList<>();
        Set<String> chaves = new HashSet<>();
        for (CampoBruto b : brutos == null ? List.<CampoBruto>of() : brutos) {
            if (b == null) {
                continue;
            }
            if (campos.size() >= MAX_CAMPOS) {
                avisos.add("Limite de " + MAX_CAMPOS + " campos atingido.");
                break;
            }
            String rotulo = limpar(b.rotulo(), 60);
            String chave = b.chave() == null || b.chave().isBlank() ? chaveDe(rotulo) : b.chave().trim();
            if (!CHAVE.matcher(chave).matches()) {
                chave = chaveDe(chave);
            }
            if (rotulo.isEmpty() || !CHAVE.matcher(chave).matches()) {
                avisos.add("Campo ignorado: identificador ou r\u00f3tulo inv\u00e1lido.");
                continue;
            }
            String base = chave;
            for (int i = 2; chaves.contains(chave); i++) {
                chave = base + i;
            }
            TipoCampo tipo;
            try {
                tipo = TipoCampo.valueOf(b.tipo() == null ? "" : b.tipo().trim().toUpperCase());
            } catch (IllegalArgumentException e) {
                avisos.add("Tipo desconhecido em \"" + rotulo + "\"; usado Texto.");
                tipo = TipoCampo.TEXTO;
            }
            FonteReferencia fonte = null;
            if (tipo == TipoCampo.REFERENCIA) {
                try {
                    fonte = FonteReferencia.valueOf(b.fonte() == null ? "" : b.fonte().trim().toUpperCase());
                } catch (IllegalArgumentException e) {
                    avisos.add("Cadastro desconhecido em \"" + rotulo + "\"; campo ignorado.");
                    continue;
                }
            }
            List<String> opcoes = List.of();
            if (tipo == TipoCampo.SELECAO) {
                List<String> l = new ArrayList<>();
                for (String o : b.opcoes() == null ? List.<String>of() : b.opcoes()) {
                    String v = limpar(o, 60);
                    if (!v.isEmpty() && !l.contains(v) && l.size() < MAX_OPCOES) {
                        l.add(v);
                    }
                }
                if (l.size() < 2) {
                    avisos.add("Sele\u00e7\u00e3o \"" + rotulo + "\" sem op\u00e7\u00f5es suficientes; usado Texto.");
                    tipo = TipoCampo.TEXTO;
                } else {
                    opcoes = List.copyOf(l);
                }
            }
            int largura = b.largura() != null && b.largura() == 2 || tipo == TipoCampo.TEXTO_LONGO ? 2 : 1;
            chaves.add(chave);
            campos.add(new Campo(chave, rotulo, tipo, Boolean.TRUE.equals(b.obrigatorio()), largura, fonte, opcoes,
                    blank(limpar(b.secao(), 40)), blank(limpar(b.ajuda(), 160))));
        }
        if (campos.isEmpty()) {
            throw new DefinicaoInvalidaException("campos", "A tela precisa de ao menos um campo v\u00e1lido");
        }
        List<String> cols = new ArrayList<>();
        for (String c : colunas == null ? List.<String>of() : colunas) {
            if (c != null && chaves.contains(c.trim()) && !cols.contains(c.trim()) && cols.size() < MAX_COLUNAS) {
                cols.add(c.trim());
            }
        }
        if (cols.isEmpty()) {
            campos.stream().filter(c -> c.tipo() != TipoCampo.TEXTO_LONGO).limit(5).forEach(c -> cols.add(c.chave()));
        }
        return new Normalizada(new Definicao(List.copyOf(campos), List.copyOf(cols)), List.copyOf(avisos));
    }

    /**
     * Valida um registro contra a definicao. Devolve os valores normalizados (documentos so digitos, datas ISO,
     * numeros como texto canonico) ou os erros por campo. Chaves fora da definicao sao ignoradas.
     */
    public static Map<String, Object> validarRegistro(Definicao d, Map<String, Object> dados, Map<String, String> erros) {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> in = dados == null ? Map.of() : dados;
        for (Campo c : d.campos()) {
            Object bruto = in.get(c.chave());
            String v = bruto == null ? "" : String.valueOf(bruto).trim();
            if (c.tipo() == TipoCampo.BOOLEANO) {
                out.put(c.chave(), Boolean.parseBoolean(v));
                continue;
            }
            if (v.isEmpty()) {
                if (c.obrigatorio()) {
                    erros.put(c.chave(), "Campo obrigat\u00f3rio");
                }
                continue;
            }
            String erro = null;
            Object valor = v;
            String dig = v.replaceAll("\\D", "");
            switch (c.tipo()) {
                case TEXTO -> erro = v.length() > 300 ? "M\u00e1ximo de 300 caracteres" : null;
                case TEXTO_LONGO -> erro = v.length() > 4000 ? "M\u00e1ximo de 4000 caracteres" : null;
                case NUMERO, MOEDA, PERCENTUAL -> {
                    try {
                        valor = new BigDecimal(v.replace(".", "").replace(',', '.')).stripTrailingZeros().toPlainString();
                        if (v.matches("-?\\d+(\\.\\d+)?")) {
                            valor = new BigDecimal(v).stripTrailingZeros().toPlainString();
                        }
                    } catch (NumberFormatException e) {
                        erro = "N\u00famero inv\u00e1lido";
                    }
                }
                case DATA -> {
                    try {
                        valor = LocalDate.parse(v.length() > 10 ? v.substring(0, 10) : v).toString();
                    } catch (DateTimeParseException e) {
                        erro = "Data inv\u00e1lida";
                    }
                }
                case SELECAO -> erro = c.opcoes().contains(v) ? null : "Op\u00e7\u00e3o inv\u00e1lida";
                case EMAIL -> erro = EMAIL.matcher(v).matches() ? null : "E-mail inv\u00e1lido";
                case TELEFONE -> {
                    erro = dig.length() >= 10 && dig.length() <= 13 ? null : "Telefone inv\u00e1lido";
                    valor = dig;
                }
                case CEP -> {
                    erro = dig.length() == 8 ? null : "CEP inv\u00e1lido";
                    valor = dig;
                }
                case NCM -> {
                    erro = dig.length() == 8 ? null : "NCM deve ter 8 d\u00edgitos";
                    valor = dig;
                }
                case CPF -> {
                    erro = cpf(dig) ? null : "CPF inv\u00e1lido";
                    valor = dig;
                }
                case CNPJ -> {
                    erro = cnpj(dig) ? null : "CNPJ inv\u00e1lido";
                    valor = dig;
                }
                case CPF_CNPJ -> {
                    erro = dig.length() == 11 ? (cpf(dig) ? null : "CPF inv\u00e1lido")
                            : dig.length() == 14 ? (cnpj(dig) ? null : "CNPJ inv\u00e1lido") : "CPF/CNPJ inv\u00e1lido";
                    valor = dig;
                }
                case REFERENCIA -> erro = v.length() > 80 ? "Valor inv\u00e1lido" : null;
                default -> {
                }
            }
            if (erro != null) {
                erros.put(c.chave(), erro);
            } else {
                out.put(c.chave(), valor);
            }
        }
        return out;
    }

    static String chaveDe(String texto) {
        String s = java.text.Normalizer.normalize(texto == null ? "" : texto, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9 ]", " ").trim();
        StringBuilder sb = new StringBuilder();
        for (String p : s.split("\\s+")) {
            if (p.isEmpty()) {
                continue;
            }
            sb.append(sb.length() == 0 ? p.toLowerCase() : Character.toUpperCase(p.charAt(0)) + p.substring(1).toLowerCase());
        }
        String k = sb.toString();
        if (k.isEmpty() || !Character.isLetter(k.charAt(0))) {
            k = "campo" + k;
        }
        return k.length() > 40 ? k.substring(0, 40) : k;
    }

    private static String limpar(String s, int max) {
        if (s == null) {
            return "";
        }
        String v = s.replaceAll("[\\p{Cntrl}<>]", " ").trim();
        return v.length() > max ? v.substring(0, max) : v;
    }

    private static String blank(String s) {
        return s == null || s.isEmpty() ? null : s;
    }

    static boolean cpf(String d) {
        if (d.length() != 11 || d.chars().distinct().count() == 1) {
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

    static boolean cnpj(String d) {
        if (d.length() != 14 || d.chars().distinct().count() == 1) {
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
}
