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

/** Org A nao le nem escreve packing lists, itens e eventos da org B. */
class PackRlsIT extends PostgresIT {

    private static final String ORG_A = "00000000-0000-0000-0000-0000000047aa";
    private static final String ORG_B = "00000000-0000-0000-0000-0000000047bb";

    @Test
    @DisplayName("packing_list, item e evento isolados por organizacao")
    void packingListsAreIsolated() throws SQLException {
        UUID pl = UUID.randomUUID();
        UUID item = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO packing_list (id, organization_id, packing_list_number) VALUES (?, ?::uuid,"
                    + " 'PL-A')", pl, ORG_A);
            exec(c, "INSERT INTO packing_list_item (id, packing_list_id, organization_id) VALUES (?, '" + pl
                    + "'::uuid, ?::uuid)", item, ORG_A);
            exec(c, "INSERT INTO packing_list_event (id, packing_list_id, organization_id, event) VALUES (?, '"
                    + pl + "'::uuid, ?::uuid, 'criada')", event, ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertEquals(0, count(c, "packing_list", pl), "ORG_B nao pode ler packing list da ORG_A");
            assertEquals(0, count(c, "packing_list_item", item));
            assertEquals(0, count(c, "packing_list_event", event));
            assertEquals(0, change(c, "UPDATE packing_list SET observations = 'X' WHERE id = ?", pl));
            assertEquals(0, change(c, "DELETE FROM packing_list_event WHERE id = ?", event));
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertThrows(SQLException.class, () -> exec(c, "INSERT INTO packing_list (id, organization_id,"
                    + " packing_list_number) VALUES (?, ?::uuid, 'PL-X')", UUID.randomUUID(), ORG_A),
                    "WITH CHECK deve barrar organization_id alheio");
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertEquals(1, count(c, "packing_list", pl));
            assertEquals(1, count(c, "packing_list_item", item));
            assertEquals(1, count(c, "packing_list_event", event));
            c.commit();
        }
        try (Connection c = appConnection()) { // sem contexto de tenant
            c.setAutoCommit(false);
            assertEquals(0, count(c, "packing_list", pl));
            c.commit();
        }
    }

    @Test
    @DisplayName("numero e unico por organizacao, mas repetivel entre organizacoes")
    void numberUniquePerOrganization() throws SQLException {
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO packing_list (id, organization_id, packing_list_number) VALUES (?, ?::uuid,"
                    + " 'PL-DUP')", UUID.randomUUID(), ORG_A);
            assertThrows(SQLException.class, () -> exec(c, "INSERT INTO packing_list (id, organization_id,"
                    + " packing_list_number) VALUES (?, ?::uuid, 'PL-DUP')", UUID.randomUUID(), ORG_A));
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO packing_list (id, organization_id, packing_list_number) VALUES (?, ?::uuid,"
                    + " 'PL-SAME')", UUID.randomUUID(), ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            exec(c, "INSERT INTO packing_list (id, organization_id, packing_list_number) VALUES (?, ?::uuid,"
                    + " 'PL-SAME')", UUID.randomUUID(), ORG_B);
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
