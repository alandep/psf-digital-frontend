package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import com.eip.modules.customs.domain.model.PackModel.PackingList;

/** Relatorio CSV da lista: separador ";", UTF-8 com BOM, numeros pt-BR e protecao contra injecao de planilha. */
public final class PackCsv {

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String[] HEAD = {"Número", "Status", "Invoice", "Exportador", "Comprador", "País",
        "Porto de origem", "Porto de destino", "Volumes", "Peso bruto (kg)", "Peso líquido (kg)", "Volume (m³)",
        "Discrepância (%)", "Completude (%)", "Embarque", "Emissão"};

    private PackCsv() {
    }

    public static byte[] render(List<PackingList> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", HEAD)).append("\r\n");
        for (PackingList p : rows) {
            String[] cols = {text(p.number()), text(p.status().label()), text(p.invoiceNumber()),
                text(p.exporterName()), text(p.buyerName()), text(p.buyerCountry()), text(p.portOrigin()),
                text(p.portDestination()), String.valueOf(p.totalPackages()), number(p.totalGrossWeight(), 3),
                number(p.totalNetWeight(), 3), number(p.totalVolume(), 3), number(p.weightDiscrepancyPercent(), 2),
                String.valueOf(p.completenessScore()), text(p.embarqueNumber()),
                p.issueDate() == null ? "" : D.format(p.issueDate())};
            sb.append(String.join(";", cols)).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Campo de texto: neutraliza formulas (= + - @, tab, CR) com apostrofo e aplica aspas CSV quando preciso. */
    public static String text(String v) {
        if (v == null || v.isEmpty()) {
            return "";
        }
        String s = v;
        char c = s.charAt(0);
        if (c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r') {
            s = "'" + s;
        }
        if (s.indexOf(';') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    static String number(BigDecimal v, int decimals) {
        NumberFormat f = NumberFormat.getNumberInstance(PT_BR);
        f.setMinimumFractionDigits(decimals);
        f.setMaximumFractionDigits(decimals);
        f.setGroupingUsed(true);
        return f.format(v == null ? BigDecimal.ZERO : v);
    }
}
