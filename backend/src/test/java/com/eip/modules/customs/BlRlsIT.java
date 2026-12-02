package com.eip.modules.customs;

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

/** Org A nao le nem escreve bills of lading e eventos da org B. */
class BlRlsIT extends PostgresIT {

    private static final String ORG_A = "00000000-0000-0000-0000-0000000048aa";
    private static final String ORG_B = "00000000-0000-0000-0000-0000000048bb";

    @Test
    @DisplayName("bill_of_lading e evento isolados por organizacao")
    void billsAreIsolated() throws SQLException {
        UUID bl = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO bill_of_lading (id, organization_id, bl_number, containers) VALUES (?, ?::uuid,"
                    + " 'BL-A', ARRAY['CSQU3054383'])", bl, ORG_A);
            exec(c, "INSERT INTO bill_of_lading_event (id, bill_of_lading_id, organization_id, event) VALUES (?, '"
                    + bl + "'::uuid, ?::uuid, 'criado')", event, ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertEquals(0, count(c, "bill_of_lading", bl), "ORG_B nao pode ler BL da ORG_A");
            assertEquals(0, count(c, "bill_of_lading_event", event));
            assertEquals(0, change(c, "UPDATE bill_of_lading SET observations = 'X' WHERE id = ?", bl));
            assertEquals(0, change(c, "DELETE FROM bill_of_lading_event WHERE id = ?", event));
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertThrows(SQLException.class, () -> exec(c, "INSERT INTO bill_of_lading (id, organization_id,"
                    + " bl_number) VALUES (?, ?::uuid, 'BL-X')", UUID.randomUUID(), ORG_A),
                    "WITH CHECK deve barrar organization_id alheio");
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertEquals(1, count(c, "bill_of_lading", bl));
            assertEquals(1, count(c, "bill_of_lading_event", event));
            c.commit();
        }
        try (Connection c = appConnection()) { // sem contexto de tenant
            c.setAutoCommit(false);
            assertEquals(0, count(c, "bill_of_lading", bl));
            c.commit();
        }
    }

    @Test
    @DisplayName("numero e unico por organizacao, mas repetivel entre organizacoes")
    void numberUniquePerOrganization() throws SQLException {
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO bill_of_lading (id, organization_id, bl_number) VALUES (?, ?::uuid, 'BL-DUP')",
                    UUID.randomUUID(), ORG_A);
            assertThrows(SQLException.class, () -> exec(c, "INSERT INTO bill_of_lading (id, organization_id,"
                    + " bl_number) VALUES (?, ?::uuid, 'BL-DUP')", UUID.randomUUID(), ORG_A));
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO bill_of_lading (id, organization_id, bl_number) VALUES (?, ?::uuid, 'BL-SAME')",
                    UUID.randomUUID(), ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            exec(c, "INSERT INTO bill_of_lading (id, organization_id, bl_number) VALUES (?, ?::uuid, 'BL-SAME')",
                    UUID.randomUUID(), ORG_B);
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

    private static int change(Connection c, String sql, UUID id) throws SQLException {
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
