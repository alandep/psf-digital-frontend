package com.eip.modules.lotes.adapter.out.persistence;

import com.eip.modules.lotes.domain.LotesPort;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** Lotes e cadeia de rastreabilidade (RLS por organizacao + filtro explicito por {@code organization_id}). */
@Component
public class LotesJdbcAdapter implements LotesPort {

    private static final String LOTE = """
            SELECT l.*, COALESCE(p.name, p.description) AS produto_nome, p.dados::text AS produto_dados, a.nome AS armazem_nome,
                   c.name AS cliente_nome, e.reference AS export_ref
              FROM lote l JOIN product p ON p.id = l.product_id JOIN armazem a ON a.id = l.armazem_id
              LEFT JOIN customer c ON c.id = COALESCE(l.cliente_id, (SELECT customer_id FROM export x WHERE x.id = l.export_id))
              LEFT JOIN export e ON e.id = l.export_id
             WHERE l.organization_id = :org""";

    private final NamedParameterJdbcTemplate jdbc;

    public LotesJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    private static MapSqlParameterSource org(UUID org) {
        return new MapSqlParameterSource("org", org);
    }

    private static Lote lote(ResultSet rs, int i) throws SQLException {
        return new Lote(rs.getObject("id", UUID.class), rs.getString("numero"), rs.getObject("product_id", UUID.class),
                rs.getString("produto_nome"), rs.getString("produto_dados"), rs.getString("safra"), rs.getObject("armazem_id", UUID.class),
                rs.getString("armazem_nome"), rs.getString("status"), rs.getBigDecimal("quantidade"), rs.getBigDecimal("reservado"),
                rs.getBigDecimal("exportado"), rs.getString("unidade"), rs.getObject("vencimento", LocalDate.class), rs.getString("pais_destino"),
                rs.getString("secao"), rs.getString("fileira"), rs.getString("posicao"), rs.getString("fazenda"), rs.getString("talhao"),
                rs.getString("produtor"), rs.getObject("data_producao", LocalDate.class), rs.getObject("cliente_id", UUID.class),
                rs.getString("cliente_nome"), rs.getObject("export_id", UUID.class), rs.getString("export_ref"), rs.getLong("version"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class));
    }

    private static MapSqlParameterSource dados(MapSqlParameterSource p, Dados d) {
        return p.addValue("prod", d.produtoId()).addValue("safra", d.safra()).addValue("arm", d.armazemId()).addValue("qtd", d.quantidade())
                .addValue("venc", d.vencimento()).addValue("pais", d.paisDestino()).addValue("sec", d.secao()).addValue("fil", d.fileira())
                .addValue("pos", d.posicao()).addValue("faz", d.fazenda()).addValue("tal", d.talhao()).addValue("prd", d.produtor())
                .addValue("dprod", d.dataProducao());
    }

    @Override
    public List<Lote> listar(UUID org) {
        return jdbc.query(LOTE + " ORDER BY l.created_at DESC LIMIT 5000", org(org), LotesJdbcAdapter::lote);
    }

    @Override
    public Optional<Lote> porId(UUID org, UUID id) {
        return jdbc.query(LOTE + " AND l.id = :id", org(org).addValue("id", id), LotesJdbcAdapter::lote).stream().findFirst();
    }

    @Override
    public String proximoNumero(UUID org, int ano) {
        Integer n = jdbc.queryForObject("""
                SELECT COALESCE(max(CAST(substring(numero FROM '(\\d+)$') AS int)), 0) + 1 FROM lote
                 WHERE organization_id = :org AND numero LIKE :prefixo""", org(org).addValue("prefixo", "LT-" + ano + "-%"), Integer.class);
        return "LT-%d-%04d".formatted(ano, n == null ? 1 : n);
    }

    @Override
    public void inserir(UUID org, UUID id, String numero, Dados d, String unidade, UUID usuario) {
        jdbc.update("""
                INSERT INTO lote (id, organization_id, numero, product_id, safra, armazem_id, status, quantidade, unidade, vencimento,
                       pais_destino, secao, fileira, posicao, fazenda, talhao, produtor, data_producao, created_by)
                VALUES (:id, :org, :num, :prod, :safra, :arm, 'DISPONIVEL', :qtd, :un, :venc, :pais, :sec, :fil, :pos, :faz, :tal, :prd,
                        :dprod, :usr)""", dados(org(org).addValue("id", id).addValue("num", numero).addValue("un", unidade)
                .addValue("usr", usuario), d));
    }

    @Override
    public void atualizarDados(UUID org, UUID id, Dados d) {
        jdbc.update("""
                UPDATE lote SET product_id = :prod, safra = :safra, armazem_id = :arm, vencimento = :venc, pais_destino = :pais,
                       secao = :sec, fileira = :fil, posicao = :pos, fazenda = :faz, talhao = :tal, produtor = :prd, data_producao = :dprod,
                       version = version + 1, updated_at = now() WHERE organization_id = :org AND id = :id""",
                dados(org(org).addValue("id", id), d));
    }

    @Override
    public int atualizarEstoque(UUID org, UUID id, long versao, String status, BigDecimal reservado, BigDecimal exportado) {
        return jdbc.update("""
                UPDATE lote SET status = :st, reservado = :res, exportado = :exp, version = version + 1, updated_at = now()
                 WHERE organization_id = :org AND id = :id AND version = :v""", org(org).addValue("id", id).addValue("v", versao)
                .addValue("st", status).addValue("res", reservado).addValue("exp", exportado));
    }

    @Override
    public void vincularExportacao(UUID org, UUID id, UUID exportId, UUID clienteId, String paisDestino) {
        jdbc.update("""
                UPDATE lote SET export_id = :exp, cliente_id = :cli, pais_destino = COALESCE(:pais, pais_destino), version = version + 1,
                       updated_at = now() WHERE organization_id = :org AND id = :id""",
                org(org).addValue("id", id).addValue("exp", exportId).addValue("cli", clienteId).addValue("pais", paisDestino));
    }

    @Override
    public void registrarMovimento(UUID org, UUID lote, String tipo, String de, String para, BigDecimal qtd, UUID usuario, String nome,
            String notas) {
        jdbc.update("""
                INSERT INTO lote_movimento (id, organization_id, lote_id, tipo, de_status, para_status, quantidade, usuario_id, usuario_nome, notas)
                VALUES (:id, :org, :lote, :tipo, :de, :para, :qtd, :u, :n, :notas)""", org(org).addValue("id", UUID.randomUUID())
                .addValue("lote", lote).addValue("tipo", tipo).addValue("de", de).addValue("para", para)
                .addValue("qtd", qtd == null ? BigDecimal.ZERO : qtd).addValue("u", usuario).addValue("n", nome).addValue("notas", notas));
    }

    @Override
    public List<Movimento> movimentos(UUID org, UUID lote) {
        return jdbc.query("SELECT * FROM lote_movimento WHERE organization_id = :org AND lote_id = :l ORDER BY created_at DESC",
                org(org).addValue("l", lote), (rs, i) -> new Movimento(rs.getObject("id", UUID.class), lote, rs.getString("tipo"),
                        rs.getString("de_status"), rs.getString("para_status"), rs.getBigDecimal("quantidade"),
                        rs.getObject("usuario_id", UUID.class), rs.getString("usuario_nome"), rs.getString("notas"),
                        rs.getObject("created_at", OffsetDateTime.class)));
    }

    private static Inspecao inspecao(ResultSet rs, int i) throws SQLException {
        return new Inspecao(rs.getObject("id", UUID.class), rs.getObject("lote_id", UUID.class), rs.getBigDecimal("umidade"),
                rs.getBigDecimal("impureza"), rs.getBigDecimal("proteina"), rs.getBigDecimal("ph"), rs.getBigDecimal("peso_hl"),
                rs.getBigDecimal("temperatura"), rs.getString("cor"), rs.getString("odor"), rs.getBoolean("pragas"), rs.getString("laudo"),
                rs.getString("inspetor"), rs.getObject("inspecionado_em", OffsetDateTime.class));
    }

    @Override
    public List<Inspecao> inspecoes(UUID org, UUID lote) {
        return jdbc.query("SELECT * FROM lote_inspecao WHERE organization_id = :org AND lote_id = :l ORDER BY inspecionado_em DESC",
                org(org).addValue("l", lote), LotesJdbcAdapter::inspecao);
    }

    @Override
    public Map<UUID, Inspecao> ultimasInspecoes(UUID org) {
        Map<UUID, Inspecao> m = new HashMap<>();
        jdbc.query("SELECT DISTINCT ON (lote_id) * FROM lote_inspecao WHERE organization_id = :org ORDER BY lote_id, inspecionado_em DESC",
                org(org), rs -> {
                    Inspecao i = inspecao(rs, 0);
                    m.put(i.loteId(), i);
                });
        return m;
    }

    @Override
    public void inserirInspecao(UUID org, Inspecao i) {
        jdbc.update("""
                INSERT INTO lote_inspecao (id, organization_id, lote_id, umidade, impureza, proteina, ph, peso_hl, temperatura, cor, odor,
                       pragas, laudo, inspetor, inspecionado_em)
                VALUES (:id, :org, :l, :u, :imp, :prot, :ph, :peso, :temp, :cor, :odor, :pragas, :laudo, :insp, :em)""",
                org(org).addValue("id", i.id()).addValue("l", i.loteId()).addValue("u", i.umidade()).addValue("imp", i.impureza())
                        .addValue("prot", i.proteina()).addValue("ph", i.ph()).addValue("peso", i.pesoHl()).addValue("temp", i.temperatura())
                        .addValue("cor", i.cor()).addValue("odor", i.odor()).addValue("pragas", i.pragas()).addValue("laudo", i.laudo())
                        .addValue("insp", i.inspetor()).addValue("em", i.em()));
    }

    @Override
    public List<Evento> eventos(UUID org, UUID lote) {
        return jdbc.query("SELECT * FROM lote_evento WHERE organization_id = :org AND lote_id = :l ORDER BY data",
                org(org).addValue("l", lote), (rs, i) -> new Evento(rs.getObject("id", UUID.class), lote, rs.getString("tipo"),
                        rs.getString("titulo"), rs.getString("descricao"), rs.getObject("data", OffsetDateTime.class), rs.getString("local"),
                        rs.getString("responsavel"), rs.getString("observacoes")));
    }

    @Override
    public void inserirEvento(UUID org, Evento e, UUID usuario) {
        jdbc.update("""
                INSERT INTO lote_evento (id, organization_id, lote_id, tipo, titulo, descricao, data, local, responsavel, observacoes, created_by)
                VALUES (:id, :org, :l, :tipo, :tit, :desc, :data, :local, :resp, :obs, :u)""", org(org).addValue("id", e.id())
                .addValue("l", e.loteId()).addValue("tipo", e.tipo()).addValue("tit", e.titulo()).addValue("desc", e.descricao())
                .addValue("data", e.data()).addValue("local", e.local()).addValue("resp", e.responsavel()).addValue("obs", e.observacoes())
                .addValue("u", usuario));
    }

    @Override
    public List<Armazem> armazens(UUID org) {
        return jdbc.query("SELECT * FROM armazem WHERE organization_id = :org ORDER BY ativo DESC, nome", org(org),
                (rs, i) -> new Armazem(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("cidade"), rs.getString("uf"),
                        rs.getBigDecimal("capacidade_t"), rs.getBoolean("ativo")));
    }

    @Override
    public Optional<Armazem> armazem(UUID org, UUID id) {
        return armazens(org).stream().filter(a -> a.id().equals(id)).findFirst();
    }

    @Override
    public UUID inserirArmazem(UUID org, String nome, String cidade, String uf, BigDecimal capacidade) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO armazem (id, organization_id, nome, cidade, uf, capacidade_t) VALUES (:id, :org, :n, :c, :uf, :cap)",
                org(org).addValue("id", id).addValue("n", nome).addValue("c", cidade).addValue("uf", uf).addValue("cap", capacidade));
        return id;
    }

    @Override
    public void ativarArmazem(UUID org, UUID id, boolean ativo) {
        jdbc.update("UPDATE armazem SET ativo = :a WHERE organization_id = :org AND id = :id", org(org).addValue("id", id).addValue("a", ativo));
    }

    @Override
    public List<Produto> produtos(UUID org) {
        return jdbc.query("""
                SELECT id, COALESCE(name, description) AS nome, dados::text AS dados FROM product
                 WHERE organization_id = :org AND deleted_at IS NULL AND status = 'ACTIVE' ORDER BY 2""", org(org),
                (rs, i) -> new Produto(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)));
    }

    @Override
    public Optional<Produto> produto(UUID org, UUID id) {
        return jdbc.query("""
                SELECT id, COALESCE(name, description) AS nome, dados::text AS dados FROM product
                 WHERE organization_id = :org AND id = :id AND deleted_at IS NULL""", org(org).addValue("id", id),
                (rs, i) -> new Produto(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3))).stream().findFirst();
    }

    @Override
    public Optional<Cadeia> cadeia(UUID org, UUID exportId, String numeroLote) {
        var p = org(org).addValue("exp", exportId).addValue("lote", numeroLote);
        List<Map<String, Object>> certs = jdbc.queryForList("""
                SELECT tipo, certificate_number, issue_date, expiry_date, status FROM export_certificate
                 WHERE organization_id = :org AND (export_id = :exp OR lot_number = :lote) ORDER BY issue_date NULLS LAST""", p);
        if (exportId == null) {
            return certs.isEmpty() ? Optional.empty() : Optional.of(new Cadeia(null, null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null, null, null, null, null, null, null, null, certs));
        }
        return jdbc.query("""
                SELECT b.status AS emb_status, b.booking_number, b.etd, b.eta, b.ata, po.name AS porto_origem, pd.name AS porto_destino,
                       COALESCE(n.name, n2.name) AS navio, ct.numero AS container,
                       ci.invoice_number, ci.issue_date AS ci_data, ci.status AS ci_status,
                       pl.packing_list_number, pl.issue_date AS pl_data, pl.status AS pl_status,
                       COALESCE(d.numero_oficial, d.reference) AS due, d.created_at::date AS due_data, d.status AS due_status,
                       bl.bl_number, bl.issue_date AS bl_data, bl.status AS bl_status, e.shipped_at
                  FROM export e
                  LEFT JOIN LATERAL (SELECT * FROM embarque x WHERE x.organization_id = :org AND x.export_id = e.id
                                      ORDER BY x.created_at DESC LIMIT 1) b ON true
                  LEFT JOIN porto po ON po.id = b.porto_origem_id
                  LEFT JOIN porto pd ON pd.id = b.porto_destino_id
                  LEFT JOIN navio n ON n.id = b.navio_id
                  LEFT JOIN LATERAL (SELECT * FROM container c WHERE c.embarque_id = b.id ORDER BY c.created_at LIMIT 1) ct ON true
                  LEFT JOIN navio n2 ON n2.id = ct.navio_id
                  LEFT JOIN LATERAL (SELECT * FROM commercial_invoice i WHERE i.organization_id = :org AND i.export_id = e.id
                                      ORDER BY i.created_at DESC LIMIT 1) ci ON true
                  LEFT JOIN LATERAL (SELECT * FROM packing_list k WHERE k.organization_id = :org AND k.embarque_id = b.id
                                      ORDER BY k.created_at DESC LIMIT 1) pl ON true
                  LEFT JOIN LATERAL (SELECT * FROM due_declaration u WHERE u.organization_id = :org AND u.export_id = e.id
                                      ORDER BY u.created_at DESC LIMIT 1) d ON true
                  LEFT JOIN LATERAL (SELECT * FROM bill_of_lading y WHERE y.organization_id = :org AND y.export_id = e.id
                                      ORDER BY y.created_at DESC LIMIT 1) bl ON true
                 WHERE e.organization_id = :org AND e.id = :exp""", p, (rs, i) -> new Cadeia(rs.getString("emb_status"),
                rs.getString("booking_number"), rs.getObject("etd", LocalDate.class), rs.getObject("eta", LocalDate.class),
                rs.getObject("ata", LocalDate.class), rs.getString("porto_origem"), rs.getString("porto_destino"), rs.getString("navio"),
                rs.getString("container"), rs.getString("invoice_number"), rs.getObject("ci_data", LocalDate.class), rs.getString("ci_status"),
                rs.getString("packing_list_number"), rs.getObject("pl_data", LocalDate.class), rs.getString("pl_status"), rs.getString("due"),
                rs.getObject("due_data", LocalDate.class), rs.getString("due_status"), rs.getString("bl_number"),
                rs.getObject("bl_data", LocalDate.class), rs.getString("bl_status"), rs.getObject("shipped_at", OffsetDateTime.class),
                certs)).stream().findFirst();
    }

    @Override
    public Optional<Map<String, Object>> exportacao(UUID org, UUID exportId) {
        return jdbc.queryForList("SELECT id, reference, customer_id, destination_country, status FROM export WHERE organization_id = :org AND id = :id",
                org(org).addValue("id", exportId)).stream().findFirst();
    }

    @Override
    public Map<String, Long> destinosDoProduto(UUID org, UUID produtoId) {
        Map<String, Long> m = new LinkedHashMap<>();
        jdbc.query("""
                SELECT e.destination_country, count(DISTINCT e.id) FROM export_item i JOIN export e ON e.id = i.export_id
                 WHERE i.organization_id = :org AND i.product_id = :p AND e.destination_country IS NOT NULL
                 GROUP BY 1 ORDER BY 2 DESC LIMIT 5""", org(org).addValue("p", produtoId), rs -> {
                    m.put(rs.getString(1), rs.getLong(2));
                });
        return m;
    }
}
