package com.eip.modules.customs.application;

import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.eip.modules.customs.domain.model.BlModel.BillOfLading;

/** Relatorio CSV da lista de BLs: reaproveita o formato de {@link PackCsv} (";", BOM, pt-BR, anti-formula). */
public final class BlCsv {

    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String[] HEAD = {"Número", "Tipo", "Status", "Shipper", "Consignee", "Navio", "Viagem",
        "Porto de embarque", "Porto de descarga", "Containers", "Peso bruto (kg)", "Medição (m³)", "Frete",
        "Emissão", "Embarque a bordo", "Score"};

    private BlCsv() {
    }

    public static byte[] render(List<BillOfLading> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", HEAD)).append("\r\n");
        for (BillOfLading b : rows) {
            String[] cols = {PackCsv.text(b.number()), PackCsv.text(b.type().label()),
                PackCsv.text(b.status().label()), PackCsv.text(b.shipper()), PackCsv.text(b.consignee()),
                PackCsv.text(b.vessel()), PackCsv.text(b.voyage()), PackCsv.text(b.portLoading()),
                PackCsv.text(b.portDischarge()), PackCsv.text(String.join(" ", b.containers())),
                PackCsv.number(b.grossWeight(), 3), PackCsv.number(b.measurement(), 3),
                PackCsv.text(b.freightTerms()), date(b.issueDate()), date(b.shippedOnBoard()),
                String.valueOf(b.complianceScore())};
            sb.append(String.join(";", cols)).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String date(java.time.LocalDate d) {
        return d == null ? "" : D.format(d);
    }
}
