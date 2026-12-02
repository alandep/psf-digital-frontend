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

/** Org A nao le nem escreve invoices, itens e eventos da org B. */
class InvRlsIT extends PostgresIT {

    private static final String ORG_A = "00000000-0000-0000-0000-0000000046aa";
    private static final String ORG_B = "00000000-0000-0000-0000-0000000046bb";

    @Test
    @DisplayName("commercial_invoice, item, evento e sequencia isolados por organizacao")
    void invoicesAreIsolated() throws SQLException {
        UUID inv = UUID.randomUUID();
        UUID item = UUID.randomUUID();
        UUID event = UUID.randomUUID();
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO commercial_invoice (id, organization_id, invoice_number) VALUES (?, ?::uuid,"
                    + " 'INV-A')", inv, ORG_A);
            exec(c, "INSERT INTO commercial_invoice_item (id, invoice_id, organization_id) VALUES (?, '" + inv
                    + "'::uuid, ?::uuid)", item, ORG_A);
            exec(c, "INSERT INTO commercial_invoice_event (id, invoice_id, organization_id, event) VALUES (?, '"
                    + inv + "'::uuid, ?::uuid, 'criada')", event, ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertEquals(0, count(c, "commercial_invoice", inv), "ORG_B nao pode ler invoice da ORG_A");
            assertEquals(0, count(c, "commercial_invoice_item", item));
            assertEquals(0, count(c, "commercial_invoice_event", event));
            assertEquals(0, change(c, "UPDATE commercial_invoice SET contract_number = 'X' WHERE id = ?", inv));
            assertEquals(0, change(c, "DELETE FROM commercial_invoice_event WHERE id = ?", event));
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            assertThrows(SQLException.class, () -> exec(c, "INSERT INTO commercial_invoice (id, organization_id,"
                    + " invoice_number) VALUES (?, ?::uuid, 'INV-X')", UUID.randomUUID(), ORG_A),
                    "WITH CHECK deve barrar organization_id alheio");
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            assertEquals(1, count(c, "commercial_invoice", inv));
            assertEquals(1, count(c, "commercial_invoice_item", item));
            assertEquals(1, count(c, "commercial_invoice_event", event));
            c.commit();
        }
        try (Connection c = appConnection()) { // sem contexto de tenant
            c.setAutoCommit(false);
            assertEquals(0, count(c, "commercial_invoice", inv));
            c.commit();
        }
    }

    @Test
    @DisplayName("numero de invoice e unico por organizacao, mas repetivel entre organizacoes")
    void numberUniquePerOrganization() throws SQLException {
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO commercial_invoice (id, organization_id, invoice_number) VALUES (?, ?::uuid,"
                    + " 'INV-DUP')", UUID.randomUUID(), ORG_A);
            assertThrows(SQLException.class, () -> exec(c, "INSERT INTO commercial_invoice (id, organization_id,"
                    + " invoice_number) VALUES (?, ?::uuid, 'INV-DUP')", UUID.randomUUID(), ORG_A));
            c.rollback();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_A);
            exec(c, "INSERT INTO commercial_invoice (id, organization_id, invoice_number) VALUES (?, ?::uuid,"
                    + " 'INV-SAME')", UUID.randomUUID(), ORG_A);
            c.commit();
        }
        try (Connection c = appConnection()) {
            c.setAutoCommit(false);
            org(c, ORG_B);
            exec(c, "INSERT INTO commercial_invoice (id, organization_id, invoice_number) VALUES (?, ?::uuid,"
                    + " 'INV-SAME')", UUID.randomUUID(), ORG_B);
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
