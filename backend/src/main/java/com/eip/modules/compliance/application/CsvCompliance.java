package com.eip.modules.compliance.application;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * CSV gerado no servidor (Requisito 29): separador ";" (Excel pt-BR), UTF-8 com BOM, aspas quando necessario e
 * neutralizacao de injecao de formula (valores iniciados por = + - @ tab ou CR recebem apostrofo).
 */
public final class CsvCompliance {

    private CsvCompliance() {
    }

    public static byte[] gerar(List<String> cabecalho, List<List<String>> linhas) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        linha(sb, cabecalho);
        for (List<String> l : linhas) {
            linha(sb, l);
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void linha(StringBuilder sb, List<String> campos) {
        for (int i = 0; i < campos.size(); i++) {
            if (i > 0) {
                sb.append(';');
            }
            sb.append(escapar(campos.get(i)));
        }
        sb.append("\r\n");
    }

    static String escapar(String v) {
        if (v == null) {
            return "";
        }
        String s = v;
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.contains(";") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }
}
