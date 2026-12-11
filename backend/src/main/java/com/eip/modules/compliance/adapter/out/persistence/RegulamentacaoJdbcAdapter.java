package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.port.out.RegulamentacaoPort;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.DadosOperacionais;
import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.RegistroOperacional;

/**
 * Adapter JDBC das regulamentacoes (V78 a V81). Consultas fixas com parametros; executa na transacao do chamador
 * (RLS FORCE) e filtra {@code organization_id} explicitamente.
 */
@Repository
class RegulamentacaoJdbcAdapter implements RegulamentacaoPort {

    private static final String SELECT = "SELECT r.id, r.numero_oficial, r.titulo, r.descricao, r.pais_codigo,"
            + " c.name_pt AS pais_nome, r.orgao_regulador_id, o.sigla AS orgao_sigla, o.nome AS orgao_nome,"
            + " r.categoria, r.tipo, r.status, r.criticidade, r.data_publicacao, r.vigencia_inicio, r.vigencia_fim,"
            + " r.fonte_oficial, r.url_oficial, r.version,"
            + " ARRAY(SELECT rp.product_id FROM regulamentacao_produto rp WHERE rp.regulamentacao_id = r.id"
            + "   ORDER BY rp.product_id) AS produtos,"
            + " ARRAY(SELECT rn.ncm_prefix FROM regulamentacao_ncm rn WHERE rn.regulamentacao_id = r.id"
            + "   ORDER BY rn.ncm_prefix) AS ncms"
            + " FROM regulamentacao r"
            + " LEFT JOIN country c ON c.alpha2 = r.pais_codigo"
            + " LEFT JOIN orgao_regulador o ON o.id = r.orgao_regulador_id"
            + " WHERE r.organization_id = ?";

    private final JdbcTemplate jdbc;

    RegulamentacaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY r.vigencia_inicio DESC, r.id", (rs, i) -> linha(rs), org);
    }

    @Override
    public Optional<Linha> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND r.id = ?", (rs, i) -> linha(rs), org, id).stream().findFirst();
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO regulamentacao (id, organization_id, numero_oficial, titulo, descricao, pais_codigo,"
                + " orgao_regulador_id, categoria, tipo, status, criticidade, data_publicacao, vigencia_inicio,"
                + " vigencia_fim, fonte_oficial, url_oficial, version, created_by, created_at, updated_at)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, now(), now())",
                id, org, g.numeroOficial(), g.titulo(), g.descricao(), g.paisCodigo(), g.orgaoId(), g.categoria(),
                g.tipo(), g.status(), g.criticidade(), g.dataPublicacao(), g.vigenciaInicio(), g.vigenciaFim(),
                g.fonteOficial(), g.urlOficial(), usuario);
        gravarFilhos(org, id, g);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versaoEsperada) {
        int n = jdbc.update("UPDATE regulamentacao SET numero_oficial = ?, titulo = ?, descricao = ?,"
                + " pais_codigo = ?, orgao_regulador_id = ?, categoria = ?, tipo = ?, status = ?, criticidade = ?,"
                + " data_publicacao = ?, vigencia_inicio = ?, vigencia_fim = ?, fonte_oficial = ?, url_oficial = ?,"
                + " version = version + 1, updated_at = now()"
                + " WHERE organization_id = ? AND id = ? AND version = ?",
                g.numeroOficial(), g.titulo(), g.descricao(), g.paisCodigo(), g.orgaoId(), g.categoria(), g.tipo(),
                g.status(), g.criticidade(), g.dataPublicacao(), g.vigenciaInicio(), g.vigenciaFim(),
                g.fonteOficial(), g.urlOficial(), org, id, versaoEsperada);
        if (n != 1) {
            return false;
        }
        jdbc.update("DELETE FROM regulamentacao_produto WHERE organization_id = ? AND regulamentacao_id = ?", org, id);
        jdbc.update("DELETE FROM regulamentacao_ncm WHERE organization_id = ? AND regulamentacao_id = ?", org, id);
        gravarFilhos(org, id, g);
        return true;
    }

    private void gravarFilhos(UUID org, UUID id, Gravacao g) {
        for (UUID p : g.produtos()) {
            jdbc.update("INSERT INTO regulamentacao_produto (organization_id, regulamentacao_id, product_id)"
                    + " VALUES (?, ?, ?) ON CONFLICT DO NOTHING", org, id, p);
        }
        for (String n : g.ncms()) {
            jdbc.update("INSERT INTO regulamentacao_ncm (organization_id, regulamentacao_id, ncm_prefix)"
                    + " VALUES (?, ?, ?) ON CONFLICT DO NOTHING", org, id, n);
        }
    }

    @Override
    public boolean numeroExiste(UUID org, String paisCodigo, UUID orgaoId, String numeroOficial, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM regulamentacao WHERE organization_id = ?"
                + " AND pais_codigo = ? AND orgao_regulador_id = ? AND upper(btrim(numero_oficial)) = upper(btrim(?))"
                + " AND (?::uuid IS NULL OR id <> ?::uuid)",
                Integer.class, org, paisCodigo, orgaoId, numeroOficial, excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public Map<UUID, List<LocalDate>> datasHistorico(UUID org) {
        Map<UUID, List<LocalDate>> out = new HashMap<>();
        jdbc.query("SELECT regulamentacao_id, (ocorrido_em AT TIME ZONE 'America/Sao_Paulo')::date AS d"
                + " FROM regulamentacao_historico WHERE organization_id = ? AND evento <> 'Análise de impacto'",
                rs -> {
                    out.computeIfAbsent(rs.getObject("regulamentacao_id", UUID.class), k -> new ArrayList<>())
                            .add(rs.getObject("d", LocalDate.class));
                }, org);
        return out;
    }

    @Override
    public void registrarEvento(UUID org, UUID regulamentacaoId, UUID usuario, String evento, String campo,
            String valorAnterior, String valorNovo, String detalhesJson) {
        jdbc.update("INSERT INTO regulamentacao_historico (id, organization_id, regulamentacao_id, evento, campo,"
                + " valor_anterior, valor_novo, usuario_id, ocorrido_em, detalhes)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, now(), COALESCE(?::jsonb, '{}'::jsonb))",
                UUID.randomUUID(), org, regulamentacaoId, evento, campo, valorAnterior, valorNovo, usuario,
                detalhesJson);
    }

    @Override
    public List<Evento> historico(UUID org, UUID regulamentacaoId) {
        return jdbc.query("SELECT h.id, h.evento, h.campo, h.valor_anterior, h.valor_novo, h.usuario_id,"
                + " u.name AS usuario_nome, h.ocorrido_em, h.detalhes::text AS detalhes"
                + " FROM regulamentacao_historico h LEFT JOIN app_user u ON u.id = h.usuario_id"
                + " WHERE h.organization_id = ? AND h.regulamentacao_id = ? ORDER BY h.ocorrido_em DESC, h.id",
                (rs, i) -> new Evento(rs.getObject("id", UUID.class), rs.getString("evento"), rs.getString("campo"),
                        rs.getString("valor_anterior"), rs.getString("valor_novo"),
                        rs.getObject("usuario_id", UUID.class), rs.getString("usuario_nome"),
                        rs.getTimestamp("ocorrido_em").toInstant(), rs.getString("detalhes")),
                org, regulamentacaoId);
    }

    @Override
    public void inserirArquivo(UUID org, Arquivo a) {
        jdbc.update("INSERT INTO regulamentacao_arquivo (id, organization_id, regulamentacao_id, storage_key,"
                + " storage_uri, nome, content_type, tamanho_bytes, ocr_status, enviado_por, enviado_em)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                a.id(), org, a.regulamentacaoId(), a.storageKey(), a.storageUri(), a.nome(), a.contentType(),
                a.tamanhoBytes(), a.ocrStatus(), a.enviadoPor(), Timestamp.from(a.enviadoEm()));
    }

    private static final String SELECT_ARQ = "SELECT id, regulamentacao_id, storage_key, storage_uri, nome,"
            + " content_type, tamanho_bytes, ocr_status, ocr_sugestoes::text AS ocr_sugestoes, enviado_por,"
            + " enviado_em FROM regulamentacao_arquivo WHERE organization_id = ? AND regulamentacao_id = ?";

    @Override
    public List<Arquivo> arquivos(UUID org, UUID regulamentacaoId) {
        return jdbc.query(SELECT_ARQ + " ORDER BY enviado_em, id", (rs, i) -> arquivo(rs), org, regulamentacaoId);
    }

    @Override
    public Optional<Arquivo> arquivo(UUID org, UUID regulamentacaoId, UUID arquivoId) {
        return jdbc.query(SELECT_ARQ + " AND id = ?", (rs, i) -> arquivo(rs), org, regulamentacaoId, arquivoId)
                .stream().findFirst();
    }

    @Override
    public void atualizarOcr(UUID org, UUID arquivoId, String ocrStatus, String ocrSugestoes) {
        jdbc.update("UPDATE regulamentacao_arquivo SET ocr_status = ?, ocr_sugestoes = ?::jsonb"
                + " WHERE organization_id = ? AND id = ?", ocrStatus, ocrSugestoes, org, arquivoId);
    }

    @Override
    public DadosOperacionais dadosOperacionais(UUID org) {
        List<RegistroOperacional> exportacoes = jdbc.query("SELECT DISTINCT e.id::text || ':' || COALESCE(i.product_id::text, '') AS k,"
                + " e.id, COALESCE(e.reference, e.id::text) AS rotulo, upper(btrim(e.destination_country)) AS pais,"
                + " p.ncm, i.product_id FROM export e"
                + " LEFT JOIN export_item i ON i.export_id = e.id AND i.organization_id = e.organization_id"
                + " LEFT JOIN product p ON p.id = i.product_id AND p.organization_id = e.organization_id"
                + " WHERE e.organization_id = ? AND e.shipped = false AND e.status <> 'CANCELADA'"
                + " ORDER BY e.id, i.product_id",
                (rs, i) -> registro(rs), org);
        List<RegistroOperacional> embarques = jdbc.query("SELECT b.id, COALESCE(b.shipment_number, b.reference,"
                + " b.id::text) AS rotulo, upper(btrim(e.destination_country)) AS pais, p.ncm,"
                + " b.commodity_id AS product_id FROM embarque b"
                + " LEFT JOIN export e ON e.id = b.export_id AND e.organization_id = b.organization_id"
                + " LEFT JOIN product p ON p.id = b.commodity_id AND p.organization_id = b.organization_id"
                + " WHERE b.organization_id = ? AND b.status NOT IN ('ENTREGUE', 'CANCELADO')"
                + " ORDER BY b.created_at, b.id",
                (rs, i) -> registro(rs), org);
        List<RegistroOperacional> licencas = jdbc.query("SELECT l.id, COALESCE(l.numero_oficial, l.numero,"
                + " l.id::text) AS rotulo, upper(btrim(l.pais_destino)) AS pais, p.ncm, l.product_id"
                + " FROM licenca l LEFT JOIN product p ON p.id = l.product_id AND p.organization_id = l.organization_id"
                + " WHERE l.organization_id = ? AND l.status NOT IN ('CANCELADA') ORDER BY l.id",
                (rs, i) -> registro(rs), org);
        List<RegistroOperacional> certificados = jdbc.query("SELECT x.id, x.tipo || ' ' || x.certificate_number"
                + " AS rotulo, upper(btrim(x.destination_country)) AS pais, x.ncm, x.product_id"
                + " FROM export_certificate x WHERE x.organization_id = ? AND x.status <> 'ARQUIVADO' ORDER BY x.id",
                (rs, i) -> registro(rs), org);
        return new DadosOperacionais(exportacoes, embarques, licencas, certificados);
    }

    @Override
    public List<ParMatriz> paresMatriz(UUID org) {
        return jdbc.query("SELECT DISTINCT q.pais, c.name_pt AS pais_nome, q.product_id,"
                + " COALESCE(NULLIF(p.name, ''), p.description) AS produto_nome, p.ncm FROM ("
                + "   SELECT upper(btrim(e.destination_country)) AS pais, i.product_id FROM export e"
                + "   JOIN export_item i ON i.export_id = e.id AND i.organization_id = e.organization_id"
                + "   WHERE e.organization_id = ? AND i.product_id IS NOT NULL AND e.status <> 'CANCELADA'"
                + "   UNION SELECT r.pais_codigo, rp.product_id FROM regulamentacao r"
                + "   JOIN regulamentacao_produto rp ON rp.regulamentacao_id = r.id WHERE r.organization_id = ?"
                + "   UNION SELECT upper(btrim(rr.pais_codigo)), rr.product_id FROM restricao_regulatoria rr"
                + "   WHERE rr.organization_id = ? AND rr.product_id IS NOT NULL"
                + " ) q JOIN product p ON p.id = q.product_id AND p.organization_id = ?"
                + " LEFT JOIN country c ON c.alpha2 = q.pais WHERE q.pais IS NOT NULL"
                + " ORDER BY produto_nome, q.pais",
                (rs, i) -> new ParMatriz(rs.getString("pais"), rs.getString("pais_nome"),
                        rs.getObject("product_id", UUID.class), rs.getString("produto_nome"), rs.getString("ncm")),
                org, org, org, org);
    }

    @Override
    public String nomePais(String paisCodigo) {
        if (paisCodigo == null) {
            return null;
        }
        return jdbc.query("SELECT name_pt FROM country WHERE alpha2 = upper(btrim(?))",
                (rs, i) -> rs.getString(1), paisCodigo).stream().findFirst().orElse(null);
    }

    @Override
    public boolean orgaoExiste(UUID org, UUID orgaoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM orgao_regulador WHERE id = ?"
                + " AND (organization_id IS NULL OR organization_id = ?)", Integer.class, orgaoId, org);
        return n != null && n > 0;
    }

    @Override
    public boolean produtoExiste(UUID org, UUID produtoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM product WHERE id = ? AND organization_id = ?",
                Integer.class, produtoId, org);
        return n != null && n > 0;
    }

    @Override
    public List<Opcao> usuariosDoTenant(UUID org) {
        return jdbc.query("SELECT u.id, u.name FROM app_user u JOIN organization_membership m ON m.user_id = u.id"
                + " WHERE m.organization_id = ? AND m.status = 'ACTIVE' ORDER BY u.name",
                (rs, i) -> new Opcao(rs.getObject("id", UUID.class), rs.getString("name")), org);
    }

    @Override
    public List<Produto> produtos(UUID org) {
        return jdbc.query("SELECT id, COALESCE(NULLIF(name, ''), description) AS nome, ncm FROM product"
                + " WHERE organization_id = ? ORDER BY nome",
                (rs, i) -> new Produto(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("ncm")), org);
    }

    @Override
    public Optional<UUID> orgaoPorSigla(UUID org, String siglaOuNome, String paisCodigo) {
        if (siglaOuNome == null || siglaOuNome.isBlank()) {
            return Optional.empty();
        }
        return jdbc.query("SELECT id FROM orgao_regulador WHERE (organization_id IS NULL OR organization_id = ?)"
                + " AND (upper(sigla) = upper(btrim(?)) OR upper(nome) = upper(btrim(?)))"
                + " ORDER BY (pais_codigo = COALESCE(?, pais_codigo)) DESC, organization_id NULLS LAST LIMIT 1",
                (rs, i) -> rs.getObject(1, UUID.class), org, siglaOuNome, siglaOuNome, paisCodigo)
                .stream().findFirst();
    }

    @Override
    public Optional<String> paisPorNomeOuCodigo(String valor) {
        if (valor == null || valor.isBlank()) {
            return Optional.empty();
        }
        return jdbc.query("SELECT alpha2 FROM country WHERE alpha2 = upper(btrim(?)) OR alpha3 = upper(btrim(?))"
                + " OR lower(name_pt) = lower(btrim(?)) OR lower(name_en) = lower(btrim(?)) LIMIT 1",
                (rs, i) -> rs.getString(1), valor, valor, valor, valor).stream().findFirst();
    }

    @Override
    public Optional<UUID> produtoPorNome(UUID org, String nome) {
        if (nome == null || nome.isBlank()) {
            return Optional.empty();
        }
        return jdbc.query("SELECT id FROM product WHERE organization_id = ?"
                + " AND (lower(description) = lower(btrim(?)) OR lower(COALESCE(name, '')) = lower(btrim(?)))"
                + " ORDER BY created_at LIMIT 1", (rs, i) -> rs.getObject(1, UUID.class), org, nome, nome)
                .stream().findFirst();
    }

    @Override
    public List<ContagemPar> contagensPorPar(UUID org, LocalDate hoje) {
        return jdbc.query("SELECT pais, product_id, sum(cert) AS cert, sum(lic_vig) AS lic_vig, sum(lic) AS lic FROM ("
                + "   SELECT upper(btrim(x.destination_country)) AS pais, x.product_id, 1 AS cert, 0 AS lic_vig, 0 AS lic"
                + "   FROM export_certificate x WHERE x.organization_id = ? AND x.product_id IS NOT NULL"
                + "   AND x.status IN ('EMITIDO', 'VALIDO', 'VINCULADO') AND (x.expiry_date IS NULL OR x.expiry_date >= ?)"
                + "   UNION ALL SELECT upper(btrim(l.pais_destino)), l.product_id, 0,"
                + "   CASE WHEN l.status = 'ATIVA' AND (l.valida_ate IS NULL OR l.valida_ate >= ?) THEN 1 ELSE 0 END, 1"
                + "   FROM licenca l WHERE l.organization_id = ? AND l.product_id IS NOT NULL AND l.status <> 'CANCELADA'"
                + " ) q WHERE pais IS NOT NULL GROUP BY pais, product_id",
                (rs, i) -> new ContagemPar(rs.getString("pais"), rs.getObject("product_id", UUID.class),
                        rs.getLong("cert"), rs.getLong("lic_vig"), rs.getLong("lic")),
                org, hoje, hoje, org);
    }

    @Override
    public long certificadosVencendo(UUID org, LocalDate hoje, LocalDate fim) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM export_certificate WHERE organization_id = ?"
                + " AND status IN ('EMITIDO', 'VALIDO', 'VINCULADO') AND expiry_date BETWEEN ? AND ?",
                Long.class, org, hoje, fim);
        return n == null ? 0 : n;
    }

    // ------------------------------------------------------------ mapeamento

    private static RegistroOperacional registro(ResultSet rs) throws SQLException {
        UUID produto = rs.getObject("product_id", UUID.class);
        return new RegistroOperacional(rs.getObject("id", UUID.class).toString(), rs.getString("rotulo"),
                rs.getString("pais"), rs.getString("ncm"), produto == null ? null : produto.toString());
    }

    private static Arquivo arquivo(ResultSet rs) throws SQLException {
        return new Arquivo(rs.getObject("id", UUID.class), rs.getObject("regulamentacao_id", UUID.class),
                rs.getString("storage_key"), rs.getString("storage_uri"), rs.getString("nome"),
                rs.getString("content_type"), rs.getLong("tamanho_bytes"), rs.getString("ocr_status"),
                rs.getString("ocr_sugestoes"), rs.getObject("enviado_por", UUID.class),
                rs.getTimestamp("enviado_em").toInstant());
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        return new Linha(rs.getObject("id", UUID.class), rs.getString("numero_oficial"), rs.getString("titulo"),
                rs.getString("descricao"), rs.getString("pais_codigo"), rs.getString("pais_nome"),
                rs.getObject("orgao_regulador_id", UUID.class), rs.getString("orgao_sigla"),
                rs.getString("orgao_nome"), rs.getString("categoria"), rs.getString("tipo"), rs.getString("status"),
                rs.getString("criticidade"), rs.getObject("data_publicacao", LocalDate.class),
                rs.getObject("vigencia_inicio", LocalDate.class), rs.getObject("vigencia_fim", LocalDate.class),
                rs.getString("fonte_oficial"), rs.getString("url_oficial"), rs.getLong("version"),
                uuids(rs.getArray("produtos")), textos(rs.getArray("ncms")));
    }

    private static List<UUID> uuids(Array a) throws SQLException {
        if (a == null) {
            return List.of();
        }
        List<UUID> out = new ArrayList<>();
        for (Object o : (Object[]) a.getArray()) {
            out.add(o instanceof UUID u ? u : UUID.fromString(o.toString()));
        }
        return List.copyOf(out);
    }

    private static List<String> textos(Array a) throws SQLException {
        if (a == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object o : (Object[]) a.getArray()) {
            out.add(o.toString());
        }
        return List.copyOf(out);
    }
}
