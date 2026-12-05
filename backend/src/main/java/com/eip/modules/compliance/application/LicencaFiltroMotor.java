package com.eip.modules.compliance.application;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

import com.eip.modules.compliance.domain.motor.MotorCompliance.Risco;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;

/**
 * Filtros da lista de licencas (docs/licencas-contract.md, secao 3): combinados com E logico. Funcoes puras,
 * sem I/O nem relogio, para teste de propriedade. O status filtrado e o efetivo (Formula F6) e a validade usa os
 * dois limites incluidos.
 */
public final class LicencaFiltroMotor {

    public static final String MSG_INTERVALO = "Data in\u00edcio deve ser menor ou igual \u00e0 data fim";

    private LicencaFiltroMotor() {
    }

    /** Filtros informados; qualquer campo nulo ou em branco nao filtra. */
    public record Filtro(String q, String tipo, StatusLicenca status, UUID orgaoId, String pais, Risco risco,
            LocalDate validadeInicio, LocalDate validadeFim) {

        public static Filtro vazio() {
            return new Filtro(null, null, null, null, null, null, null, null);
        }
    }

    /** Dados de uma licenca ja avaliados (status efetivo e risco calculados) para o filtro. */
    public record Candidata(String textoBusca, String tipo, StatusLicenca efetivo, UUID orgaoId, String pais,
            Risco risco, LocalDate validade) {
    }

    /** Intervalo invertido: inicio e fim informados com inicio depois do fim. */
    public static boolean intervaloInvalido(Filtro f) {
        return f.validadeInicio() != null && f.validadeFim() != null && f.validadeInicio().isAfter(f.validadeFim());
    }

    /** Todos os criterios informados precisam ser atendidos. */
    public static boolean atende(Filtro f, Candidata c) {
        if (f.q() != null && !f.q().isBlank()) {
            String busca = normalizar(f.q());
            if (c.textoBusca() == null || !normalizar(c.textoBusca()).contains(busca)) {
                return false;
            }
        }
        if (f.tipo() != null && !f.tipo().isBlank() && !f.tipo().trim().equalsIgnoreCase(c.tipo())) {
            return false;
        }
        if (f.status() != null && f.status() != c.efetivo()) {
            return false;
        }
        if (f.orgaoId() != null && !f.orgaoId().equals(c.orgaoId())) {
            return false;
        }
        if (f.pais() != null && !f.pais().isBlank()
                && (c.pais() == null || !f.pais().trim().equalsIgnoreCase(c.pais().trim()))) {
            return false;
        }
        if (f.risco() != null && f.risco() != c.risco()) {
            return false;
        }
        if (f.validadeInicio() != null && (c.validade() == null || c.validade().isBefore(f.validadeInicio()))) {
            return false;
        }
        return f.validadeFim() == null || (c.validade() != null && !c.validade().isAfter(f.validadeFim()));
    }

    /** Minusculas e sem acentos (busca sem caixa e sem acento). */
    public static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }
}
