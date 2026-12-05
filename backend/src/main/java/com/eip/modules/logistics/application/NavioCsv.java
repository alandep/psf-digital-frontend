package com.eip.modules.logistics.application;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.eip.modules.logistics.application.NavioApplicationService.NavioAvaliado;
import com.eip.modules.logistics.domain.port.out.NavioPort.NavioLinha;

/**
 * Relatorio CSV da lista de navios: separador ";", UTF-8 com BOM, datas dd/MM/aaaa, numeros pt-BR e protecao
 * contra injecao de planilha (mesmo escritor do CSV de Embarques).
 */
public final class NavioCsv {

    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String[] HEAD = {"Nome", "IMO", "Bandeira", "Tipo", "Capacidade", "Unidade", "Operador",
        "Último porto registrado", "ETA", "Status", "Dias de atraso", "Embarques vinculados"};

    private NavioCsv() {
    }

    public static byte[] render(List<NavioAvaliado> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", HEAD)).append("\r\n");
        for (NavioAvaliado a : rows) {
            NavioLinha n = a.navio();
            String[] cols = {EmbarqueCsv.text(n.name()), EmbarqueCsv.text(n.imo()), EmbarqueCsv.text(n.flagName()),
                EmbarqueCsv.text(n.tipo() == null ? null : n.tipo().name()),
                n.capacidade() == null ? "" : EmbarqueCsv.number(n.capacidade(), 2),
                EmbarqueCsv.text(n.unidade() == null ? null : n.unidade().name()),
                EmbarqueCsv.text(n.operadorNome()), EmbarqueCsv.text(a.localizacao()), date(a.eta()),
                EmbarqueCsv.text(a.status().name()), String.valueOf(a.diasAtraso()),
                String.valueOf(a.embarquesVinculados())};
            sb.append(String.join(";", cols)).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String date(LocalDate d) {
        return d == null ? "" : D.format(d);
    }
}
