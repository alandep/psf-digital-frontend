package com.eip.modules.compliance.domain.motor;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.EnumMap;
import java.util.Map;

/**
 * Motor_Screening: pure, deterministic screening functions (Formula R5, Requirement 8). No I/O,
 * no clock, no AI: the query date {@code hoje} and the creation date are always parameters and
 * every input is an immutable value loaded by the application layer. Not a Spring bean on
 * purpose (the domain stays framework free), like {@link MotorCompliance}.
 *
 * <p>The vocabularies below are the engine's own: adapters map the persisted values onto them.
 * This class holds the status, risk, SLA and KPI functions.
 */
public final class MotorScreening {

    // ------------------------------------------------------------ Vocabulary

    /** Screening type (Requirement 8.10). */
    public enum TipoScreening {
        PEP, KYC, AML, SANCOES
    }

    /** Status as persisted: a resolved screening is {@code CONCLUIDO}; EXPIRADO/SINALIZADO are derived. */
    public enum StatusGravado {
        PENDENTE, EM_ANALISE, CONCLUIDO
    }

    /** Effective status on the query date (Formula R5). */
    public enum StatusEfetivo {
        PENDENTE, EM_ANALISE, CONCLUIDO, SINALIZADO, EXPIRADO
    }

    /** Risk level of a screening; ordinal order is the severity order. */
    public enum NivelRisco {
        BAIXO, MEDIO, ALTO, CRITICO
    }

    /** Resolution recorded by the analyst. */
    public enum Resolucao {
        APROVAR, REJEITAR, ESCALAR
    }

    /** Status of a sanctions verification. */
    public enum StatusSancao {
        MATCH_CONFIRMADO, MATCH_POTENCIAL, EM_ANALISE, FALSO_POSITIVO, SEM_MATCH
    }

    /**
     * Result of a registration verification (KYC document, link with the tenant registry, PEP/AML
     * list). {@code NAO_CONFIGURADO} and {@code SEM_DADOS} never raise the risk (Requirements
     * 8.5 and 8.6).
     */
    public enum StatusCadastral {
        CONFORME, PENDENTE, NAO_CONFORME, NAO_CONFIGURADO, SEM_DADOS
    }

    /** Default SLA, in days, for each screening type (documented in the Contrato_DTO). */
    public static final Map<TipoScreening, Integer> SLA_PADRAO_DIAS;

    static {
        Map<TipoScreening, Integer> m = new EnumMap<>(TipoScreening.class);
        m.put(TipoScreening.PEP, 5);
        m.put(TipoScreening.KYC, 10);
        m.put(TipoScreening.AML, 10);
        m.put(TipoScreening.SANCOES, 3);
        SLA_PADRAO_DIAS = Map.copyOf(m);
    }

    // ------------------------------------------------------------ Status

    /**
     * Formula R5. Precedence: CONCLUIDO (a resolution exists, or the persisted status is
     * CONCLUIDO), EXPIRADO (unresolved and {@code prazoSla < hoje}), SINALIZADO (unresolved with a
     * MATCH_POTENCIAL, MATCH_CONFIRMADO or EM_ANALISE sanctions verification, or risk ALTO or
     * CRITICO), EM_ANALISE (persisted as such), otherwise PENDENTE. A null deadline never expires;
     * null collections and a null risk count as empty.
     */
    public StatusEfetivo calcularStatusEfetivo(
            StatusGravado gravado, Resolucao resolucao, LocalDate prazoSla,
            Collection<StatusSancao> verificacoesSancao, NivelRisco risco, LocalDate hoje) {
        if (resolucao != null || gravado == StatusGravado.CONCLUIDO) {
            return StatusEfetivo.CONCLUIDO;
        }
        if (prazoSla != null && hoje != null && prazoSla.isBefore(hoje)) {
            return StatusEfetivo.EXPIRADO;
        }
        if (temSancaoEmAberto(verificacoesSancao) || risco == NivelRisco.ALTO || risco == NivelRisco.CRITICO) {
            return StatusEfetivo.SINALIZADO;
        }
        return gravado == StatusGravado.EM_ANALISE ? StatusEfetivo.EM_ANALISE : StatusEfetivo.PENDENTE;
    }

    // ------------------------------------------------------------ Risk

    /**
     * Risk level: the highest severity among the inputs. A sanctions verification MATCH_CONFIRMADO
     * is CRITICO; MATCH_POTENCIAL or EM_ANALISE is ALTO; a registration verification NAO_CONFORME
     * is ALTO and PENDENTE is MEDIO. FALSO_POSITIVO, SEM_MATCH, CONFORME, NAO_CONFIGURADO and
     * SEM_DADOS add nothing. Without any contribution the level is BAIXO.
     */
    public NivelRisco calcularRisco(
            Collection<StatusSancao> verificacoesSancao, Collection<StatusCadastral> verificacoesCadastrais) {
        NivelRisco r = NivelRisco.BAIXO;
        if (verificacoesSancao != null) {
            for (StatusSancao s : verificacoesSancao) {
                if (s == null) {
                    continue;
                }
                switch (s) {
                    case MATCH_CONFIRMADO -> r = maior(r, NivelRisco.CRITICO);
                    case MATCH_POTENCIAL, EM_ANALISE -> r = maior(r, NivelRisco.ALTO);
                    default -> { }
                }
            }
        }
        if (verificacoesCadastrais != null) {
            for (StatusCadastral s : verificacoesCadastrais) {
                if (s == null) {
                    continue;
                }
                switch (s) {
                    case NAO_CONFORME -> r = maior(r, NivelRisco.ALTO);
                    case PENDENTE -> r = maior(r, NivelRisco.MEDIO);
                    default -> { }
                }
            }
        }
        return r;
    }

    // ------------------------------------------------------------ SLA

    /**
     * Deadline = creation date + SLA days of the type. {@code diasPorTipo} is the tenant
     * configuration; a null map or a missing type falls back to {@link #SLA_PADRAO_DIAS}.
     *
     * @throws IllegalArgumentException for a null creation date or type, or a negative SLA
     */
    public LocalDate calcularSla(LocalDate criadoEm, TipoScreening tipo, Map<TipoScreening, Integer> diasPorTipo) {
        if (criadoEm == null || tipo == null) {
            throw new IllegalArgumentException("criadoEm e tipo sao obrigatorios");
        }
        Integer dias = diasPorTipo == null ? null : diasPorTipo.get(tipo);
        if (dias == null) {
            dias = SLA_PADRAO_DIAS.get(tipo);
        }
        if (dias < 0) {
            throw new IllegalArgumentException("SLA em dias nao pode ser negativo");
        }
        return criadoEm.plusDays(dias);
    }

    // ------------------------------------------------------------ KPIs

    /** Motivo exibido quando nao ha screening concluido para o tempo medio de resolucao. */
    public static final String MOTIVO_SEM_CONCLUIDOS = "Sem screening concluido";

    /**
     * One screening as seen by the KPI computation: the same inputs of {@link #calcularStatusEfetivo}
     * plus the creation and resolution dates used for the average resolution time.
     */
    public record EntradaKpi(
            StatusGravado gravado, Resolucao resolucao, LocalDate prazoSla,
            Collection<StatusSancao> verificacoesSancao, NivelRisco risco,
            LocalDate criadoEm, LocalDate resolvidoEm) {
    }

    /**
     * KPIs of the screening list. {@code pendentes} includes EM_ANALISE, so
     * {@code pendentes + sinalizados + concluidos + expirados == total}. {@code tempoMedioResolucaoDias}
     * is null (Sem_Dados, with {@code semDadosMotivo}) when no concluded screening has both dates.
     */
    public record Kpis(
            int total, int pendentes, int sinalizados, int concluidos, int expirados,
            BigDecimal tempoMedioResolucaoDias, String semDadosMotivo) {
    }

    /**
     * Requirement 6.1 to 6.3. Each item is classified by {@link #calcularStatusEfetivo} on
     * {@code hoje}. Mean resolution time = average of (resolvidoEm - criadoEm) in days over the
     * concluded items having both dates, one decimal, HALF_UP.
     */
    public Kpis calcularKpis(Collection<EntradaKpi> screenings, LocalDate hoje) {
        int total = 0;
        int pendentes = 0;
        int sinalizados = 0;
        int concluidos = 0;
        int expirados = 0;
        long somaDias = 0;
        int comTempo = 0;
        if (screenings != null) {
            for (EntradaKpi e : screenings) {
                if (e == null) {
                    continue;
                }
                total++;
                StatusEfetivo s = calcularStatusEfetivo(
                        e.gravado(), e.resolucao(), e.prazoSla(), e.verificacoesSancao(), e.risco(), hoje);
                switch (s) {
                    case CONCLUIDO -> {
                        concluidos++;
                        if (e.criadoEm() != null && e.resolvidoEm() != null) {
                            somaDias += ChronoUnit.DAYS.between(e.criadoEm(), e.resolvidoEm());
                            comTempo++;
                        }
                    }
                    case EXPIRADO -> expirados++;
                    case SINALIZADO -> sinalizados++;
                    case EM_ANALISE, PENDENTE -> pendentes++;
                }
            }
        }
        if (comTempo == 0) {
            return new Kpis(total, pendentes, sinalizados, concluidos, expirados, null, MOTIVO_SEM_CONCLUIDOS);
        }
        BigDecimal media = BigDecimal.valueOf(somaDias).divide(BigDecimal.valueOf(comTempo), 1, RoundingMode.HALF_UP);
        return new Kpis(total, pendentes, sinalizados, concluidos, expirados, media, null);
    }

    // ------------------------------------------------------------ Helpers

    private static boolean temSancaoEmAberto(Collection<StatusSancao> verificacoes) {
        if (verificacoes == null) {
            return false;
        }
        for (StatusSancao s : verificacoes) {
            if (s == StatusSancao.MATCH_POTENCIAL || s == StatusSancao.MATCH_CONFIRMADO
                    || s == StatusSancao.EM_ANALISE) {
                return true;
            }
        }
        return false;
    }

    private static NivelRisco maior(NivelRisco a, NivelRisco b) {
        return b.ordinal() > a.ordinal() ? b : a;
    }
}
