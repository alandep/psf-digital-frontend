package com.eip.modules.compliance.domain.sancoes;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Printer_Sancoes: formata {@link EntradaListaSancao} no layout CSV documentado em
 * {@link ImportadorSancoes} (Requisito 10.7). Saida em UTF-8 sem BOM, separador {@code ;}, fim de linha
 * {@code \n}; campos com {@code ;}, aspas ou quebra de linha saem entre aspas. Nao aplica prefixo
 * anti-injecao de formula: este e o formato de intercambio da lista (round-trip), nao um relatorio.
 */
public final class PrinterSancoes {

    private PrinterSancoes() {}

    public static String formatar(List<EntradaListaSancao> entradas) {
        StringBuilder sb = new StringBuilder();
        sb.append(String.join(String.valueOf(ImportadorSancoes.SEPARADOR_CAMPOS), ImportadorSancoes.COLUNAS))
                .append('\n');
        for (EntradaListaSancao e : entradas) {
            String[] campos = {
                e.nome(),
                String.join(String.valueOf(ImportadorSancoes.SEPARADOR_MULTIPLOS), e.aliases()),
                e.tipo().name(),
                e.paisCodigo() == null ? "" : e.paisCodigo(),
                String.join(String.valueOf(ImportadorSancoes.SEPARADOR_MULTIPLOS), e.identificadores()),
                e.motivo() == null ? "" : e.motivo(),
                e.dataInclusao() == null ? "" : e.dataInclusao().toString()
            };
            for (int i = 0; i < campos.length; i++) {
                if (i > 0) {
                    sb.append(ImportadorSancoes.SEPARADOR_CAMPOS);
                }
                sb.append(escapar(campos[i]));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    public static byte[] formatarBytes(List<EntradaListaSancao> entradas) {
        return formatar(entradas).getBytes(StandardCharsets.UTF_8);
    }

    private static String escapar(String valor) {
        boolean precisaAspas = valor.indexOf(ImportadorSancoes.SEPARADOR_CAMPOS) >= 0
                || valor.indexOf(ImportadorSancoes.ASPAS) >= 0
                || valor.indexOf('\n') >= 0
                || valor.indexOf('\r') >= 0;
        if (!precisaAspas) {
            return valor;
        }
        return ImportadorSancoes.ASPAS
                + valor.replace("\"", "\"\"")
                + ImportadorSancoes.ASPAS;
    }
}
