package com.eip.modules.superadmin.adapter.out.persistence;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.eip.modules.superadmin.domain.port.out.DadosDemonstrativosPort;
import com.eip.platform.tenant.TenantScope;

/**
 * Conjunto fictício para Tenants de experimentação. Todos os nomes começam com "[DEMO]" e os ids ficam em
 * {@code trial_invitation_demo}, para a remoção apagar somente o que foi criado aqui. As tabelas do Tenant têm RLS:
 * as gravações rodam no escopo da organização ({@link TenantScope}). Nenhum dado real é usado.
 */
@Component
class DadosDemonstrativosJdbcAdapter implements DadosDemonstrativosPort {

    private static final String DEMO = "[DEMO] ";

    private final JdbcTemplate jdbc;
    private final TenantScope tenantScope;

    DadosDemonstrativosJdbcAdapter(JdbcTemplate jdbc, TenantScope tenantScope) {
        this.jdbc = jdbc;
        this.tenantScope = tenantScope;
    }

    private record Cliente(String nome, String pais, String documento, String endereco, String contato, String email) {
    }

    private record Produto(String codigo, String nome, String ncm, String descricao, BigDecimal preco) {
    }

    private static final List<Cliente> CLIENTES = List.of(
            new Cliente("Atlanta Coffee Importers LLC", "Estados Unidos", "DEMO-US-001",
                    "100 Peachtree St, Atlanta, GA, EUA", "John Demo", "compras@demo-atlanta.example"),
            new Cliente("Hamburg Grain Trading GmbH", "Alemanha", "DEMO-DE-001",
                    "Hafenstraße 1, Hamburgo, Alemanha", "Anna Demo", "einkauf@demo-hamburg.example"),
            new Cliente("Shanghai Soy Foods Co., Ltd.", "China", "DEMO-CN-001",
                    "88 Pudong Ave, Xangai, China", "Li Demo", "purchase@demo-shanghai.example"));

    private static final List<Produto> PRODUTOS = List.of(
            new Produto("DEMO-CAFE", "Café verde arábica", "0901.11.10",
                    "Café não torrado, não descafeinado, em grão (sacas de 60 kg)", new BigDecimal("4200.00")),
            new Produto("DEMO-SOJA", "Soja em grão", "1201.90.00", "Soja em grão, mesmo triturada, a granel",
                    new BigDecimal("410.00")),
            new Produto("DEMO-MILHO", "Milho em grão", "1005.90.10", "Milho em grão, exceto para semeadura",
                    new BigDecimal("215.00")),
            new Produto("DEMO-ACUCAR", "Açúcar VHP", "1701.14.00", "Açúcar de cana em bruto (VHP)",
                    new BigDecimal("480.00")));

    @Override
    public int contar(UUID organizationId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM trial_invitation_demo WHERE organization_id = ?",
                Integer.class, organizationId);
        return n == null ? 0 : n;
    }

    @Override
    public int gerar(UUID org, UUID userId) {
        if (contar(org) > 0) {
            return 0;
        }
        return tenantScope.runAs(org, userId, () -> {
            int n = 0;
            UUID[] clientes = new UUID[CLIENTES.size()];
            for (int i = 0; i < CLIENTES.size(); i++) {
                Cliente c = CLIENTES.get(i);
                clientes[i] = UUID.randomUUID();
                jdbc.update("INSERT INTO customer (id, organization_id, name, country, document, address, contact,"
                        + " contato_nome, contato_email, segmento, status, observacoes, created_by)"
                        + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", clientes[i], org, DEMO + c.nome(), c.pais(),
                        c.documento(), c.endereco(), c.contato(), c.contato(), c.email(), "DISTRIBUIDOR", "ATIVO",
                        "Cliente fictício para demonstração do EIP.", userId);
                n += rastrear(org, "customer", clientes[i]);
            }
            UUID[] produtos = new UUID[PRODUTOS.size()];
            for (int i = 0; i < PRODUTOS.size(); i++) {
                Produto p = PRODUTOS.get(i);
                produtos[i] = UUID.randomUUID();
                jdbc.update("INSERT INTO product (id, organization_id, code, name, ncm, description, unit, standard_price,"
                        + " currency, origin_country, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?)", produtos[i], org,
                        p.codigo(), DEMO + p.nome(), p.ncm(), p.descricao(), "MT", p.preco(), "USD", "Brasil", userId);
                n += rastrear(org, "product", produtos[i]);
            }
            UUID legal = jdbc.query("SELECT id FROM legal_entity WHERE organization_id = ? ORDER BY created_at LIMIT 1",
                    (rs, i) -> rs.getObject(1, UUID.class), org).stream().findFirst().orElse(null);
            // Exportações: rascunho (café -> EUA), confirmada (soja -> China) e embarcada (milho -> Alemanha).
            n += exportacao(org, userId, legal, "DEMO-0001", "RASCUNHO", false, clientes[0], "US", "FOB",
                    produtos[0], PRODUTOS.get(0), new BigDecimal("19.2"), null);
            n += exportacao(org, userId, legal, "DEMO-0002", "CONFIRMADA", false, clientes[2], "CN", "CFR",
                    produtos[1], PRODUTOS.get(1), new BigDecimal("500"), null);
            UUID embarcada = UUID.randomUUID();
            n += exportacao(org, userId, legal, "DEMO-0003", "CONFIRMADA", true, clientes[1], "DE", "FOB",
                    produtos[2], PRODUTOS.get(2), new BigDecimal("1000"), embarcada);
            UUID embarque = UUID.randomUUID();
            LocalDate etd = LocalDate.now().minusDays(5);
            jdbc.update("INSERT INTO embarque (id, organization_id, export_id, reference, shipment_number, status, etd, eta,"
                    + " eta_original, modal, importer_id, commodity_id, commodity, quantity, unit, incoterm, currency,"
                    + " route_description, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", embarque, org,
                    embarcada, "DEMO-EMB-0001", "DEMO-EMB-0001", "EM_TRANSITO", etd, etd.plusDays(24), etd.plusDays(24),
                    "MARITIMO", clientes[1], produtos[2], DEMO + PRODUTOS.get(2).nome(), new BigDecimal("1000"), "MT",
                    "FOB", "USD", "[DEMO] Santos (BR) -> Hamburgo (DE)", userId);
            n += rastrear(org, "embarque", embarque);
            return n;
        });
    }

    private int exportacao(UUID org, UUID userId, UUID legal, String ref, String status, boolean embarcada,
            UUID cliente, String pais, String incoterm, UUID produtoId, Produto p, BigDecimal quantidade, UUID idFixo) {
        UUID id = idFixo != null ? idFixo : UUID.randomUUID();
        BigDecimal total = quantidade.multiply(p.preco());
        jdbc.update("INSERT INTO export (id, organization_id, legal_entity_id, customer_id, reference, status,"
                + " destination_country, incoterm, total_amount, currency, total_cost, shipped, shipped_at)"
                + " VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)", id, org, legal, cliente, ref, status, pais, incoterm, total, "USD",
                total.multiply(new BigDecimal("0.78")), embarcada, embarcada ? OffsetDateTime.now().minusDays(5) : null);
        int n = rastrear(org, "export", id);
        UUID item = UUID.randomUUID();
        jdbc.update("INSERT INTO export_item (id, export_id, organization_id, product_id, description, quantity, unit_price)"
                + " VALUES (?,?,?,?,?,?,?)", item, id, org, produtoId, DEMO + p.nome(), quantidade, p.preco());
        return n + rastrear(org, "export_item", item);
    }

    private int rastrear(UUID org, String tabela, UUID id) {
        jdbc.update("INSERT INTO trial_invitation_demo (organization_id, tabela, registro_id) VALUES (?,?,?)", org, tabela,
                id);
        return 1;
    }

    @Override
    public int remover(UUID org, UUID userId) {
        return tenantScope.runAs(org, userId, () -> {
            int n = 0;
            for (String tabela : List.of("embarque", "export_item", "export", "product", "customer")) {
                n += jdbc.update("DELETE FROM " + tabela + " WHERE organization_id = ? AND id IN (SELECT registro_id"
                        + " FROM trial_invitation_demo WHERE organization_id = ? AND tabela = ?)", org, org, tabela);
            }
            jdbc.update("DELETE FROM trial_invitation_demo WHERE organization_id = ?", org);
            return n;
        });
    }
}
