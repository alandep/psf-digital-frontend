package com.eip.modules.logistics.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Teste de migracao da V65 (requisitos 6.10 e 29.9): carrega linhas de {@code container} no esquema anterior a V65 e
 * confere que nenhuma se perde, que {@code status}, {@code tamanho} e {@code tipo_equipamento} sao preenchidos pelo
 * mapa legado, que o numero repetido entre embarques e sufixado e que o indice unico parcial passa a valer.
 * Exige Docker (Testcontainers); nao roda no ambiente sem Docker.
 */
@Testcontainers
class ContainerMigrationIT {

    @Container
    static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16")
            .withDatabaseName("eip").withUsername("test").withPassword("test");

    @Test
    void v65NaoPerdeLinhasEPreencheOsCamposNovosPeloMapaLegado() throws Exception {
        Flyway.configure().dataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword())
                .target("64").outOfOrder(true).load().migrate();

        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
                Statement st = c.createStatement()) {
            st.execute("INSERT INTO embarque (id, organization_id, status) VALUES"
                    + " ('00000000-0000-0000-0000-0000000000a1', '00000000-0000-0000-0000-0000000000f1', 'EM_TRANSITO'),"
                    + " ('00000000-0000-0000-0000-0000000000a2', '00000000-0000-0000-0000-0000000000f1', 'ENTREGUE'),"
                    + " ('00000000-0000-0000-0000-0000000000a3', '00000000-0000-0000-0000-0000000000f1', 'PLANEJADO')");
            st.execute("INSERT INTO container (id, organization_id, embarque_id, numero, tipo) VALUES"
                    + " ('00000000-0000-0000-0000-0000000000c1', '00000000-0000-0000-0000-0000000000f1',"
                    + "  '00000000-0000-0000-0000-0000000000a1', 'MSCU1234567', '20GP'),"
                    + " ('00000000-0000-0000-0000-0000000000c2', '00000000-0000-0000-0000-0000000000f1',"
                    + "  '00000000-0000-0000-0000-0000000000a2', 'MSCU1234567', '40HQ'),"
                    + " ('00000000-0000-0000-0000-0000000000c3', '00000000-0000-0000-0000-0000000000f1',"
                    + "  '00000000-0000-0000-0000-0000000000a3', 'TEMU7654321', 'BULK'),"
                    + " ('00000000-0000-0000-0000-0000000000c4', '00000000-0000-0000-0000-0000000000f1', NULL, NULL, NULL)");
        }

        Flyway.configure().dataSource(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword())
                .outOfOrder(true).load().migrate();

        try (Connection c = DriverManager.getConnection(PG.getJdbcUrl(), PG.getUsername(), PG.getPassword());
                Statement st = c.createStatement()) {
            assertThat(count(st, "SELECT count(*) FROM container")).isEqualTo(4);
            assertThat(texto(st, "SELECT status FROM container WHERE id = '00000000-0000-0000-0000-0000000000c1'"))
                    .isEqualTo("EM_TRANSITO");
            assertThat(texto(st, "SELECT status FROM container WHERE id = '00000000-0000-0000-0000-0000000000c2'"))
                    .isEqualTo("CHEGOU");
            assertThat(texto(st, "SELECT status FROM container WHERE id = '00000000-0000-0000-0000-0000000000c3'"))
                    .isEqualTo("RESERVADO");
            assertThat(texto(st, "SELECT tamanho || '/' || tipo_equipamento FROM container"
                    + " WHERE id = '00000000-0000-0000-0000-0000000000c1'")).isEqualTo("20FT/DRY");
            assertThat(texto(st, "SELECT tamanho || '/' || tipo_equipamento FROM container"
                    + " WHERE id = '00000000-0000-0000-0000-0000000000c2'")).isEqualTo("40HC/DRY");
            assertThat(texto(st, "SELECT coalesce(tamanho, 'nulo') FROM container"
                    + " WHERE id = '00000000-0000-0000-0000-0000000000c3'")).isEqualTo("nulo");
            // Numero repetido entre embarques: o segundo e sufixado, nenhuma linha some.
            assertThat(count(st, "SELECT count(DISTINCT numero) FROM container WHERE numero IS NOT NULL"))
                    .isEqualTo(count(st, "SELECT count(numero) FROM container"));
            // Indice unico parcial: nao aceita o mesmo numero ativo no Tenant.
            org.junit.jupiter.api.Assertions.assertThrows(java.sql.SQLException.class, () -> st.execute(
                    "INSERT INTO container (id, organization_id, numero) VALUES"
                            + " ('00000000-0000-0000-0000-0000000000c9', '00000000-0000-0000-0000-0000000000f1',"
                            + " 'TEMU7654321')"));
        }
    }

    private static long count(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static String texto(Statement st, String sql) throws Exception {
        try (ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }
}
