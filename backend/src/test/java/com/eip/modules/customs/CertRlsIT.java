package com.eip.modules.customs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.support.PostgresIT;

/** Org A nao le nem escreve certificados da org B; exigencias globais sao lidas por todas e nao editaveis. */
class CertRlsIT extends PostgresIT {

    private static final String ORG_A = "00000000-0000-0000-0000-0000000045aa";
    private static final String ORG_B = "00000000-0000-0000-0000-0000000045bb";

    @Test
    @DisplayName("export_certificate, documento e evento isolados por organizacao")
    void certificatesAreIsolated() throws SQLException {
        UUID cert = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO export_certificate (id, organization_id, certificate_number, tipo)"
                    + " VALUES (?, ?::uuid, 'CERT-A', 'ORIGEM')", cert, ORG_A);
            exec(c, "INSERT INTO export_certificate_event (id, certificate_id, organization_id, event)"
                    + " VALUES (?, '" + cert + "'::uuid, ?::uuid, 'criado')", event, ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertEquals(0, count(c, "export_certificate", cert), "ORG_B nao pode ler certificado da ORG_A");
            assertEquals(0, count(c, "export_certificate_event", event));
            assertEquals(0, change(c, "UPDATE export_certificate SET notes = 'X' WHERE id = ?", cert));
            assertEquals(0, change(c, "DELETE FROM export_certificate_event WHERE id = ?", event));
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertThrows(SQLException.class, () -> exec(c, "INSERT INTO export_certificate (id, organization_id,"
                    + " certificate_number, tipo) VALUES (?, ?::uuid, 'CERT-X', 'ORIGEM')", UUID.randomUUID(), ORG_A),
                    "WITH CHECK deve barrar organization_id alheio");
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertEquals(1, count(c, "export_certificate", cert));
            assertEquals(1, count(c, "export_certificate_event", event));
            c.commit();
        }
        try (Connection c = appConnection()) { // sem contexto de tenant
            c.setAutoCommit(false);
            assertEquals(0, count(c, "export_certificate", cert));
            c.commit();
        }
    }

    @Test
    @DisplayName("exigencia propria da org A nao aparece para B; globais aparecem para ambas e sao somente leitura")
    void requirementsGlobalAndOwn() throws SQLException {
        UUID own = UUID.randomUUID();
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO certificate_requirement (id, organization_id, country, ncm_prefix, tipo, level)"
                    + " VALUES (?, ?::uuid, 'US', '0901', 'HALAL', 'RECOMENDADO')", own, ORG_A);
            c.commit();
        }
        int globalsA;
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertEquals(1, count(c, "certificate_requirement", own));
            globalsA = scalar(c, "SELECT count(*) FROM certificate_requirement WHERE organization_id IS NULL");
            assertTrue(globalsA > 0, "seed global deve existir");
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertEquals(0, count(c, "certificate_requirement", own), "ORG_B nao ve a exigencia propria da ORG_A");
            assertEquals(globalsA, scalar(c, "SELECT count(*) FROM certificate_requirement WHERE organization_id IS NULL"),
                    "ORG_B ve as mesmas globais");
            assertEquals(0, change(c, "UPDATE certificate_requirement SET notes = 'X' WHERE id = ?", own));
            assertEquals(0, change(c, "DELETE FROM certificate_requirement WHERE id = ?", own));
            assertEquals(0, scalar(c, "SELECT count(*) FROM certificate_requirement WHERE organization_id = '"
                    + ORG_A + "'::uuid"));
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertEquals(0, update(c, "UPDATE certificate_requirement SET notes = 'X' WHERE organization_id IS NULL"),
                    "globais sao somente leitura");
            assertEquals(0, update(c, "DELETE FROM certificate_requirement WHERE organization_id IS NULL"));
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertThrows(SQLException.class, () -> update(c, "INSERT INTO certificate_requirement (id,"
                    + " organization_id, country, ncm_prefix, tipo, level) VALUES (gen_random_uuid(), NULL, 'US',"
                    + " '09', 'ORIGEM', 'OPCIONAL')"), "empresa nao cria exigencia global");
            c.rollback();
        }
    }

    private static void org(Connection c, String org) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT set_config('app.current_organization', ?, true)")) {
            ps.setString(1, org);
            ps.execute();
        }
    }

    private static void exec(Connection c, String sql, UUID id, String org) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            ps.setString(2, org);
            ps.executeUpdate();
        }
    }

    private static int change(Connection c, String sql, UUID id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            return ps.executeUpdate();
        }
    }

    private static int update(Connection c, String sql) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            return ps.executeUpdate();
        }
    }

    private static int scalar(Connection c, String sql) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private static int count(Connection c, String table, UUID id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT count(*) FROM " + table + " WHERE id = ?")) {
            ps.setObject(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}
