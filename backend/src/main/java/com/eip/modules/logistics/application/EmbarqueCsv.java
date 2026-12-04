package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import com.eip.modules.logistics.application.EmbarqueQueryService.ItemLista;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;

/** Relatorio CSV da lista de embarques: separador ";", UTF-8 com BOM, numeros pt-BR e protecao contra injecao de planilha. */
public final class EmbarqueCsv {

    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String[] HEAD = {"Número", "Status", "Tracking", "Exportador", "Importador", "Commodity",
        "Quantidade", "Unidade", "Modal", "Navio", "Transportadora", "Porto de origem", "Porto de destino", "ETD",
        "ETA", "ATA", "Dias de atraso", "Score de risco", "Containers"};

    private EmbarqueCsv() {
    }

    public static byte[] render(List<ItemLista> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", HEAD)).append("\r\n");
        for (ItemLista item : rows) {
            EmbarqueLinha l = item.linha();
            String[] cols = {text(l.shipmentNumber()), text(l.status() == null ? null : l.status().name()),
                text(item.avaliado().tracking() == null ? null : item.avaliado().tracking().label()),
                text(l.exporterName()), text(l.importerName()), text(l.commodity()), number(l.quantity(), 3),
                text(l.unit()), text(l.modal()), text(l.navioNome()), text(l.shippingCompany()),
                text(l.portoOrigemNome()), text(l.portoDestinoNome()), date(l.etd()), date(l.eta()), date(l.ata()),
                String.valueOf(item.avaliado().diasAtraso()), String.valueOf(item.avaliado().scoreRisco()),
                text(containers(item.containers()))};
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

    /** Numero em pt-BR com separador de milhar; nulo vira zero. */
    public static String number(BigDecimal v, int decimals) {
        NumberFormat f = NumberFormat.getNumberInstance(PT_BR);
        f.setMinimumFractionDigits(decimals);
        f.setMaximumFractionDigits(decimals);
        f.setGroupingUsed(true);
        return f.format(v == null ? BigDecimal.ZERO : v);
    }

    private static String containers(List<ContainerLinha> list) {
        if (list == null) {
            return "";
        }
        return list.stream().map(ContainerLinha::numero).filter(n -> n != null && !n.isBlank())
                .collect(java.util.stream.Collectors.joining(" "));
    }

    private static String date(LocalDate d) {
        return d == null ? "" : D.format(d);
    }
}
