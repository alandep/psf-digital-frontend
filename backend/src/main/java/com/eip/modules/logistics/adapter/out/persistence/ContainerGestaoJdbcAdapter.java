package com.eip.modules.logistics.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort;

/**
 * Adapter JDBC da tela Containers. Executa na transacao do chamador (RLS FORCE) e filtra
 * {@code organization_id} explicitamente; todos os valores entram como parametros. Navio, booking, BL, commodity,
 * shipper, consignee e portos do container caem no valor do embarque quando o container nao os tem (container
 * criado pela aba do embarque).
 */
@Repository
class ContainerGestaoJdbcAdapter implements ContainerGestaoPort {

    /** Consultas dos combos (constantes internas, nunca entrada do usuario). */
    private static final Map<TipoOpcao, String> OPCOES = Map.of(
            TipoOpcao.EMBARQUE, "SELECT id, COALESCE(NULLIF(shipment_number, ''), reference) AS nome FROM embarque",
            TipoOpcao.NAVIO, "SELECT id, name AS nome FROM navio",
            TipoOpcao.BL, "SELECT id, bl_number AS nome FROM bill_of_lading",
            TipoOpcao.PRODUTO, "SELECT id, COALESCE(NULLIF(name, ''), description) AS nome FROM product",
            TipoOpcao.CLIENTE, "SELECT id, name AS nome FROM customer",
            TipoOpcao.PORTO, "SELECT id, name AS nome FROM porto");

    private static final String SELECT = "SELECT c.id, c.numero, c.tamanho, c.tipo_equipamento, c.status,"
            + " COALESCE(c.navio_id, e.navio_id) AS navio_id, n.name AS navio_nome,"
            + " COALESCE(NULLIF(c.booking_number, ''), e.booking_number) AS booking_number,"
            + " c.embarque_id, COALESCE(NULLIF(e.shipment_number, ''), e.reference) AS shipment_number,"
            + " COALESCE(c.bill_of_lading_id, e.bill_of_lading_id) AS bl_id, bl.bl_number,"
            + " COALESCE(c.commodity_id, e.commodity_id) AS commodity_id,"
            + " COALESCE(NULLIF(p.name, ''), p.description) AS commodity_nome,"
            + " COALESCE(c.shipper_id, e.exporter_id) AS shipper_id, sh.name AS shipper_nome,"
            + " COALESCE(c.consignee_id, e.importer_id) AS consignee_id, co.name AS consignee_nome,"
            + " COALESCE(c.porto_origem_id, e.porto_origem_id) AS porto_origem_id, po.name AS porto_origem_nome,"
            + " COALESCE(c.porto_destino_id, e.porto_destino_id) AS porto_destino_id, pd.name AS porto_destino_nome,"
            + " e.export_id, x.reference AS export_ref,"
            + " c.gross_weight, c.tara, c.net_weight, c.seal_number, c.free_days, c.taxa_demurrage, c.moeda,"
            + " c.free_days_detention, c.taxa_detention,"
            + " c.data_gate_in, c.data_embarque, c.data_descarga, c.data_gate_out, c.data_devolucao,"
            + " c.updated_at, c.version, c.created_by"
            + " FROM container c"
            + " LEFT JOIN embarque e ON e.id = c.embarque_id AND e.organization_id = c.organization_id"
            + " LEFT JOIN navio n ON n.id = COALESCE(c.navio_id, e.navio_id) AND n.organization_id = c.organization_id"
            + " LEFT JOIN bill_of_lading bl ON bl.id = COALESCE(c.bill_of_lading_id, e.bill_of_lading_id)"
            + " AND bl.organization_id = c.organization_id"
            + " LEFT JOIN product p ON p.id = COALESCE(c.commodity_id, e.commodity_id)"
            + " AND p.organization_id = c.organization_id"
            + " LEFT JOIN customer sh ON sh.id = COALESCE(c.shipper_id, e.exporter_id)"
            + " AND sh.organization_id = c.organization_id"
            + " LEFT JOIN customer co ON co.id = COALESCE(c.consignee_id, e.importer_id)"
            + " AND co.organization_id = c.organization_id"
            + " LEFT JOIN porto po ON po.id = COALESCE(c.porto_origem_id, e.porto_origem_id)"
            + " AND po.organization_id = c.organization_id"
            + " LEFT JOIN porto pd ON pd.id = COALESCE(c.porto_destino_id, e.porto_destino_id)"
            + " AND pd.organization_id = c.organization_id"
            + " LEFT JOIN export x ON x.id = e.export_id AND x.organization_id = c.organization_id";

    private final JdbcTemplate jdbc;

    ContainerGestaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<ContainerLinha> listar(UUID org) {
        return jdbc.query(SELECT + " WHERE c.organization_id = ? ORDER BY c.updated_at DESC, c.id", this::map, org);
    }

    @Override
    public Optional<ContainerLinha> buscar(UUID org, UUID id) {
        return jdbc.query(SELECT + " WHERE c.organization_id = ? AND c.id = ?", this::map, org, id).stream()
                .findFirst();
    }

    @Override
    public boolean numeroAtivoExiste(UUID org, String numero, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM container WHERE organization_id = ? AND numero = ?"
                + " AND status <> 'DEVOLVIDO' AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class, org, numero,
                excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public long contarPorEmbarque(UUID org, UUID embarqueId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM container WHERE organization_id = ? AND embarque_id = ?",
                Long.class, org, embarqueId);
        return n == null ? 0 : n;
    }

    @Override
    public void inserir(UUID org, UUID userId, ContainerGravacao d) {
        jdbc.update("INSERT INTO container (id, organization_id, embarque_id, numero, tipo, tamanho,"
                + " tipo_equipamento, status, navio_id, booking_number, bill_of_lading_id, commodity_id, shipper_id,"
                + " consignee_id, porto_origem_id, porto_destino_id, gross_weight, seal_number, free_days,"
                + " taxa_demurrage, free_days_detention, taxa_detention, data_gate_in, data_embarque, data_descarga,"
                + " data_gate_out, data_devolucao, created_by)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                d.id(), org, d.embarqueId(), d.numero(), d.tipoLegado(), d.tamanho(), d.tipoEquipamento(),
                d.status(), d.navioId(), d.bookingNumber(), d.billOfLadingId(), d.commodityId(), d.shipperId(),
                d.consigneeId(), d.portoOrigemId(), d.portoDestinoId(), d.grossWeight(), d.sealNumber(),
                d.freeDays(), d.taxaDemurrage(), d.freeDaysDetention(), d.taxaDetention(), data(d.gateIn()),
                data(d.embarque()), data(d.descarga()), data(d.gateOut()), data(d.devolucao()), userId);
    }

    @Override
    public boolean atualizar(UUID org, ContainerGravacao d, long versaoEsperada) {
        int n = jdbc.update("UPDATE container SET embarque_id = ?, numero = ?, tipo = ?, tamanho = ?,"
                + " tipo_equipamento = ?, status = ?, navio_id = ?, booking_number = ?, bill_of_lading_id = ?,"
                + " commodity_id = ?, shipper_id = ?, consignee_id = ?, porto_origem_id = ?, porto_destino_id = ?,"
                + " gross_weight = ?, seal_number = ?, free_days = ?, taxa_demurrage = ?, free_days_detention = ?,"
                + " taxa_detention = ?, data_gate_in = ?, data_embarque = ?, data_descarga = ?, data_gate_out = ?,"
                + " data_devolucao = ? WHERE organization_id = ? AND id = ? AND version = ?",
                d.embarqueId(), d.numero(), d.tipoLegado(), d.tamanho(), d.tipoEquipamento(), d.status(),
                d.navioId(), d.bookingNumber(), d.billOfLadingId(), d.commodityId(), d.shipperId(),
                d.consigneeId(), d.portoOrigemId(), d.portoDestinoId(), d.grossWeight(), d.sealNumber(),
                d.freeDays(), d.taxaDemurrage(), d.freeDaysDetention(), d.taxaDetention(), data(d.gateIn()),
                data(d.embarque()), data(d.descarga()), data(d.gateOut()), data(d.devolucao()), org, d.id(),
                versaoEsperada);
        return n == 1;
    }

    @Override
    public List<Opcao> opcoes(UUID org, TipoOpcao tipo) {
        return jdbc.query(OPCOES.get(tipo) + " WHERE organization_id = ? ORDER BY 2, 1",
                (rs, i) -> new Opcao(rs.getObject("id", UUID.class), rs.getString("nome")), org).stream()
                .filter(o -> o.nome() != null && !o.nome().isBlank()).toList();
    }

    private ContainerLinha map(ResultSet rs, int row) throws SQLException {
        return new ContainerLinha(rs.getObject("id", UUID.class), rs.getString("numero"), rs.getString("tamanho"),
                rs.getString("tipo_equipamento"), rs.getString("status"), rs.getObject("navio_id", UUID.class),
                rs.getString("navio_nome"), rs.getString("booking_number"), rs.getObject("embarque_id", UUID.class),
                rs.getString("shipment_number"), rs.getObject("bl_id", UUID.class), rs.getString("bl_number"),
                rs.getObject("commodity_id", UUID.class), rs.getString("commodity_nome"),
                rs.getObject("shipper_id", UUID.class), rs.getString("shipper_nome"),
                rs.getObject("consignee_id", UUID.class), rs.getString("consignee_nome"),
                rs.getObject("porto_origem_id", UUID.class), rs.getString("porto_origem_nome"),
                rs.getObject("porto_destino_id", UUID.class), rs.getString("porto_destino_nome"),
                rs.getObject("export_id", UUID.class), rs.getString("export_ref"), rs.getBigDecimal("gross_weight"),
                rs.getBigDecimal("tara"), rs.getBigDecimal("net_weight"), rs.getString("seal_number"),
                rs.getInt("free_days"), rs.getBigDecimal("taxa_demurrage"), rs.getString("moeda"),
                (Integer) rs.getObject("free_days_detention"), rs.getBigDecimal("taxa_detention"),
                data(rs, "data_gate_in"), data(rs, "data_embarque"), data(rs, "data_descarga"),
                data(rs, "data_gate_out"), data(rs, "data_devolucao"), rs.getObject("updated_at", OffsetDateTime.class),
                rs.getLong("version"), rs.getObject("created_by", UUID.class));
    }

    private static LocalDate data(ResultSet rs, String col) throws SQLException {
        java.sql.Date d = rs.getDate(col);
        return d == null ? null : d.toLocalDate();
    }

    private static java.sql.Date data(LocalDate d) {
        return d == null ? null : java.sql.Date.valueOf(d);
    }
}
