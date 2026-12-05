package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.ContainerApplicationService.Avaliado;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerLinha;

/**
 * Relatorio CSV da lista de containers (requisito 8.2): separador {@code ;}, UTF-8 com BOM, datas
 * {@code dd/MM/aaaa}, numeros em pt-BR e neutralizacao dos prefixos {@code = + - @} (reaproveita o escritor de
 * campos do relatorio de Embarques).
 */
public final class ContainerCsv {

    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final String[] HEAD = {"N\u00famero", "Tamanho", "Tipo", "Status", "Localiza\u00e7\u00e3o", "Navio",
        "Booking", "BL", "Embarque", "Free Days", "Free Days restantes", "Risco de demurrage",
        "Custo acumulado (USD)", "Atualizado em"};

    private ContainerCsv() {
    }

    static byte[] render(List<Avaliado> itens, MotorIndicadoresService motor, LocalDate hoje) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", HEAD)).append("\r\n");
        for (Avaliado a : itens) {
            ContainerLinha l = a.linha();
            BigDecimal custo = motor.calcularCustos(ContainerApplicationService.movimento(l), hoje).custoAcumulado();
            String[] cols = {text(l.numero()), text(l.tamanho()), text(l.tipoEquipamento()), text(l.status()),
                text(a.localizacao().semDados() ? null : a.localizacao().valor()), text(l.navioNome()),
                text(l.bookingNumber()), text(l.billOfLadingNumero()), text(l.embarqueNumero()),
                String.valueOf(l.freeDays()), String.valueOf(a.dias().freeRestantes()), a.risco() ? "Sim" : "N\u00e3o",
                EmbarqueCsv.number(custo, 2), data(l.updatedAt())};
            sb.append(String.join(";", cols)).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Campo de texto com protecao contra injecao de formula e aspas CSV quando preciso. */
    public static String text(String v) {
        return EmbarqueCsv.text(v);
    }

    private static String data(OffsetDateTime t) {
        return t == null ? "" : D.format(t.atZoneSameInstant(ZONE));
    }
}
