package com.eip.modules.compliance.application;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort.Restricao;

/**
 * Regras puras do painel "Restricoes e Embargos Ativos": vigencia na data de consulta (inicio &lt;= hoje e fim nulo
 * ou hoje &lt;= fim) e ordenacao por severidade decrescente e inicio decrescente. Sem I/O nem relogio.
 */
public final class RestricoesPainel {

    private RestricoesPainel() {
    }

    /** Vigente em {@code hoje}: os dois limites incluidos. */
    public static boolean vigente(Restricao r, LocalDate hoje) {
        return r.inicio() != null && !r.inicio().isAfter(hoje) && (r.fim() == null || !hoje.isAfter(r.fim()));
    }

    /** Posicao da severidade (maior = mais grave); valor desconhecido fica abaixo de BAIXA. */
    public static int pesoSeveridade(String severidade) {
        if (severidade == null) {
            return 0;
        }
        return switch (severidade) {
            case "BAIXA" -> 1;
            case "MEDIA" -> 2;
            case "ALTA" -> 3;
            case "CRITICA" -> 4;
            default -> 0;
        };
    }

    /** Vigentes ordenadas por severidade e data de inicio decrescentes (desempate estavel por id). */
    public static List<Restricao> vigentes(List<Restricao> todas, LocalDate hoje) {
        return todas.stream().filter(r -> vigente(r, hoje))
                .sorted(Comparator.comparingInt((Restricao r) -> pesoSeveridade(r.severidade())).reversed()
                        .thenComparing(Restricao::inicio, Comparator.reverseOrder())
                        .thenComparing(r -> r.id().toString()))
                .toList();
    }
}
