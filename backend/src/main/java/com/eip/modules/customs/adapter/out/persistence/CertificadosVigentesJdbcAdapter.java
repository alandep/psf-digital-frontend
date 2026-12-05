package com.eip.modules.customs.adapter.out.persistence;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.customs.api.CertificadosVigentesPort;

/**
 * Adapter JDBC da cobertura de exigencias por certificados vigentes. Consultas fixas com parametros;
 * executa na transacao do chamador (RLS FORCE) e filtra {@code organization_id} explicitamente.
 */
@Repository
class CertificadosVigentesJdbcAdapter implements CertificadosVigentesPort {

    private final JdbcTemplate jdbc;

    CertificadosVigentesJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Cobertura> cobertura(UUID org, UUID exportacaoId, String paisCodigo, String ncm,
            LocalDate consulta) {
        String digits = ncm == null ? "" : ncm.replaceAll("\\D", "");
        String pais = paisCodigo == null ? "" : paisCodigo.trim();
        List<Exigencia> exigencias = jdbc.query(
                "SELECT tipo, level, issuing_authority, estimated_processing_days, validity_months"
                        + " FROM certificate_requirement WHERE (organization_id IS NULL OR organization_id = ?)"
                        + " AND (country = '*' OR country = upper(?)) AND (ncm_prefix = '*' OR ? LIKE ncm_prefix || '%')"
                        + " ORDER BY tipo, ncm_prefix DESC, country DESC",
                (rs, i) -> new Exigencia(rs.getString("tipo"), rs.getString("level"),
                        rs.getString("issuing_authority"),
                        rs.getObject("estimated_processing_days", Integer.class),
                        rs.getObject("validity_months", Integer.class)),
                org, pais, digits);

        // Uma linha por (tipo, nivel); a mais especifica (primeira da ordenacao) prevalece.
        Map<String, Exigencia> unicas = new LinkedHashMap<>();
        for (Exigencia e : exigencias) {
            unicas.putIfAbsent(e.tipoCertificado() + "|" + e.nivel(), e);
        }

        Map<String, CertificadoVigente> vigentes = new LinkedHashMap<>();
        if (exportacaoId != null && !unicas.isEmpty()) {
            jdbc.query("SELECT id, certificate_number, tipo, status, expiry_date FROM export_certificate"
                    + " WHERE organization_id = ? AND export_id = ? AND status IN ('EMITIDO','VALIDO','VINCULADO')"
                    + " AND (expiry_date IS NULL OR expiry_date >= ?) ORDER BY certificate_number",
                    rs -> {
                        vigentes.putIfAbsent(rs.getString("tipo"), new CertificadoVigente(
                                rs.getObject("id", UUID.class), rs.getString("certificate_number"),
                                rs.getString("tipo"), rs.getString("status"),
                                rs.getObject("expiry_date", LocalDate.class)));
                    }, org, exportacaoId, Date.valueOf(consulta));
        }

        List<Cobertura> out = new ArrayList<>();
        for (Exigencia e : unicas.values()) {
            out.add(new Cobertura(e, vigentes.get(e.tipoCertificado())));
        }
        return out;
    }
}
