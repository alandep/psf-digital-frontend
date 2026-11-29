package com.eip.modules.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.eip.support.PostgresIT;

/** Org A cannot read or write the credential / check results of org B (FORCE RLS, role eip_app). */
class IntegrationRlsIT extends PostgresIT {

    private static final String ORG_A = "00000000-0000-0000-0000-0000000001aa";
    private static final String ORG_B = "00000000-0000-0000-0000-0000000001bb";

    @Test
    @DisplayName("integration_credential e integration_check_result isolados por organizacao")
    void tenantsAreIsolated() throws SQLException {
        UUID credA = UUID.randomUUID();
        UUID resultA = UUID.randomUUID();
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO integration_credential (id, organization_id, environment, role_type, client_id_enc,"
                    + " client_secret_enc, client_id_masked) VALUES (?, ?::uuid, 'VALIDATION', 'IMPEXP', 'v1:x',"
                    + " 'v1:y', 'ab••••yz')", credA, ORG_A);
            exec(c, "INSERT INTO integration_check_result (id, organization_id, provider, status)"
                    + " VALUES (?, ?::uuid, 'SISCOMEX', 'CONNECTED')", resultA, ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertEquals(0, count(c, "integration_credential", credA), "ORG_B nao pode ler credencial da ORG_A");
            assertEquals(0, count(c, "integration_check_result", resultA), "ORG_B nao pode ler resultado da ORG_A");
            assertEquals(0, update(c, "UPDATE integration_credential SET role_type = 'X' WHERE id = ?", credA));
            assertEquals(0, update(c, "DELETE FROM integration_check_result WHERE id = ?", resultA));
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertThrows(SQLException.class, () -> exec(c, "INSERT INTO integration_check_result"
                    + " (id, organization_id, provider, status) VALUES (?, ?::uuid, 'BACEN', 'CONNECTED')",
                    UUID.randomUUID(), ORG_A), "WITH CHECK deve barrar escrita com organization_id alheio");
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertEquals(1, count(c, "integration_credential", credA));
            assertEquals(1, count(c, "integration_check_result", resultA));
            c.commit();
        }
        try (Connection c = appConnection()) { // sem contexto de tenant: nada visivel
            c.setAutoCommit(false);
            assertEquals(0, count(c, "integration_credential", credA));
            c.commit();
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

    private static int update(Connection c, String sql, UUID id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, id);
            return ps.executeUpdate();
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