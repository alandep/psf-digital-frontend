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

/** Org A cannot read or write the RE rows of org B (FORCE RLS, role eip_app). */
class ReRlsIT extends PostgresIT {

    private static final String ORG_A = "00000000-0000-0000-0000-0000000044aa";
    private static final String ORG_B = "00000000-0000-0000-0000-0000000044bb";

    @Test
    @DisplayName("re_record, re_item e re_event isolados por organizacao")
    void tenantsAreIsolated() throws SQLException {
        UUID reA = UUID.randomUUID();
        UUID itemA = UUID.randomUUID();
        UUID eventA = UUID.randomUUID();
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            run(c, "INSERT INTO re_record (id, organization_id, re_number) VALUES (?, ?::uuid, 'RE1')",
                    reA, ORG_A);
            run(c, "INSERT INTO re_item (id, re_id, organization_id, product_name) VALUES (?, '" + reA
                    + "'::uuid, ?::uuid, 'Cafe')", itemA, ORG_A);
            run(c, "INSERT INTO re_event (id, re_id, organization_id, event) VALUES (?, '" + reA
                    + "'::uuid, ?::uuid, 'criada')", eventA, ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertEquals(0, count(c, "re_record", reA), "ORG_B nao pode ler RE da ORG_A");
            assertEquals(0, count(c, "re_item", itemA));
            assertEquals(0, count(c, "re_event", eventA));
            assertEquals(0, update(c, "UPDATE re_record SET exporter_name = 'X' WHERE id = ?", reA));
            assertEquals(0, update(c, "DELETE FROM re_event WHERE id = ?", eventA));
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertThrows(SQLException.class, () -> run(c, "INSERT INTO re_record (id, organization_id, re_number) VALUES (?, ?::uuid, 'RE2')", UUID.randomUUID(), ORG_A),
                    "WITH CHECK deve barrar escrita com organization_id alheio");
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertEquals(1, count(c, "re_record", reA));
            assertEquals(1, count(c, "re_item", itemA));
            assertEquals(1, count(c, "re_event", eventA));
            c.commit();
        }
        try (Connection c = appConnection()) { // sem contexto de tenant: nada visivel
            c.setAutoCommit(false);
            assertEquals(0, count(c, "re_record", reA));
            c.commit();
        }
    }

    private static void org(Connection c, String org) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT set_config('app.current_organization', ?, true)")) {
            ps.setString(1, org);
            ps.execute();
        }
    }

    private static void run(Connection c, String sql, UUID id, String org) throws SQLException {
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

