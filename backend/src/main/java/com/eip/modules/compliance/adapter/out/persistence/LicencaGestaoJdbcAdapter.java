package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.motor.MotorCompliance.Origem;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusVerificacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.TipoVerificacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Adapter JDBC da tela Licencas sobre {@code licenca} (V11 + V68). Consultas fixas com parametros; executa na
 * transacao do chamador (RLS FORCE) e filtra {@code organization_id} explicitamente. O controle otimista usa a
 * coluna {@code version} (incrementada em cada gravacao), a mesma da entidade JPA legada.
 */
@Repository
class LicencaGestaoJdbcAdapter implements LicencaGestaoPort {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<Map<String, String>>> ORIGENS = new TypeReference<>() {
    };

    private static final String SELECT = "SELECT l.id, l.organization_id, l.numero, l.numero_oficial, l.tipo,"
            + " l.status, l.empresa_id, le.razao_social AS empresa_nome, l.product_id,"
            + " COALESCE(NULLIF(p.name, ''), p.description) AS produto_nome, l.codigo_produto, l.pais_destino,"
            + " c.name_pt AS pais_nome, l.orgao_regulador_id, COALESCE(o.sigla, l.orgao_legado, l.orgao) AS orgao_sigla,"
            + " l.responsavel_id, u.name AS responsavel_nome, l.export_id, e.reference AS export_referencia,"
            + " l.contrato_id, l.observacoes, l.emitida_em, l.valida_ate, l.score_compliance, l.score_calculado_em,"
            + " l.risco, l.status_oficial, l.status_oficial_fonte, l.status_oficial_ambiente,"
            + " l.status_oficial_consultado_em, l.version FROM licenca l"
            + " LEFT JOIN legal_entity le ON le.id = l.empresa_id AND le.organization_id = l.organization_id"
            + " LEFT JOIN product p ON p.id = l.product_id AND p.organization_id = l.organization_id"
            + " LEFT JOIN country c ON c.alpha2 = upper(btrim(l.pais_destino))"
            + " LEFT JOIN orgao_regulador o ON o.id = l.orgao_regulador_id"
            + " LEFT JOIN app_user u ON u.id = l.responsavel_id"
            + " LEFT JOIN export e ON e.id = l.export_id AND e.organization_id = l.organization_id"
            + " WHERE l.organization_id = ?";

    private final JdbcTemplate jdbc;

    LicencaGestaoJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Linha> listar(UUID org) {
        return jdbc.query(SELECT + " ORDER BY l.created_at DESC, l.id", (rs, i) -> linha(rs), org);
    }

    @Override
    public Optional<Linha> porId(UUID org, UUID id) {
        return jdbc.query(SELECT + " AND l.id = ?", (rs, i) -> linha(rs), org, id).stream().findFirst();
    }

    @Override
    public List<Linha> porExportacao(UUID org, UUID exportId) {
        return jdbc.query(SELECT + " AND l.export_id = ? ORDER BY l.created_at, l.id", (rs, i) -> linha(rs), org,
                exportId);
    }

    @Override
    public void inserir(UUID org, UUID id, Gravacao g, UUID usuario) {
        jdbc.update("INSERT INTO licenca (id, organization_id, name, tipo, orgao, numero, status, emitida_em,"
                + " valida_ate, version, created_at, numero_oficial, empresa_id, product_id, codigo_produto,"
                + " pais_destino, orgao_regulador_id, responsavel_id, export_id, contrato_id, observacoes,"
                + " updated_at, created_by, updated_by)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, now(), ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), ?, ?)",
                id, org, g.nome(), g.tipo(), g.orgaoSigla(), g.numero(), g.status(), g.emissao(), g.validade(),
                g.numeroOficial(), g.empresaId(), g.productId(), g.codigoProduto(), g.paisDestino(), g.orgaoId(),
                g.responsavelId(), g.exportId(), g.contratoId(), g.observacoes(), usuario, usuario);
    }

    @Override
    public boolean atualizar(UUID org, UUID id, Gravacao g, long versaoEsperada, UUID usuario) {
        int n = jdbc.update("UPDATE licenca SET name = ?, tipo = ?, orgao = ?, numero_oficial = ?, empresa_id = ?,"
                + " product_id = ?, codigo_produto = ?, pais_destino = ?, orgao_regulador_id = ?,"
                + " responsavel_id = ?, export_id = ?, contrato_id = ?, observacoes = ?, emitida_em = ?,"
                + " valida_ate = ?, version = version + 1, updated_at = now(), updated_by = ?"
                + " WHERE organization_id = ? AND id = ? AND version = ?",
                g.nome(), g.tipo(), g.orgaoSigla(), g.numeroOficial(), g.empresaId(), g.productId(),
                g.codigoProduto(), g.paisDestino(), g.orgaoId(), g.responsavelId(), g.exportId(), g.contratoId(),
                g.observacoes(), g.emissao(), g.validade(), usuario, org, id, versaoEsperada);
        return n == 1;
    }

    @Override
    public boolean atualizarCicloDeVida(UUID org, UUID id, String status, LocalDate validade, String observacoes,
            long versaoEsperada, UUID usuario) {
        int n = jdbc.update("UPDATE licenca SET status = ?, valida_ate = COALESCE(?, valida_ate), observacoes = ?,"
                + " version = version + 1, updated_at = now(), updated_by = ?"
                + " WHERE organization_id = ? AND id = ? AND version = ?",
                status, validade, observacoes, usuario, org, id, versaoEsperada);
        return n == 1;
    }

    @Override
    public void gravarScore(UUID org, UUID id, Integer score, String risco, Instant calculadoEm) {
        // Nao incrementa version: o score e derivado e nao deve invalidar a edicao em curso do usuario.
        jdbc.update("UPDATE licenca SET score_compliance = ?, risco = ?, score_calculado_em = ?"
                + " WHERE organization_id = ? AND id = ?",
                score, risco, calculadoEm == null ? null : Timestamp.from(calculadoEm), org, id);
    }

    @Override
    public void gravarStatusOficial(UUID org, UUID id, String status, String fonte, String ambiente,
            Instant consultadoEm) {
        jdbc.update("UPDATE licenca SET status_oficial = ?, status_oficial_fonte = ?, status_oficial_ambiente = ?,"
                + " status_oficial_consultado_em = ? WHERE organization_id = ? AND id = ?",
                status, fonte, ambiente, consultadoEm == null ? null : Timestamp.from(consultadoEm), org, id);
    }

    @Override
    public boolean numeroOficialExiste(UUID org, UUID orgaoId, String numeroOficial, UUID excetoId) {
        if (orgaoId == null || numeroOficial == null || numeroOficial.isBlank()) {
            return false;
        }
        Integer n = jdbc.queryForObject("SELECT count(*) FROM licenca WHERE organization_id = ?"
                + " AND orgao_regulador_id = ? AND numero_oficial = ? AND (?::uuid IS NULL OR id <> ?::uuid)",
                Integer.class, org, orgaoId, numeroOficial, excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public Map<UUID, List<Verificacao>> verificacoesRecentes(UUID org) {
        Map<UUID, List<Verificacao>> out = new HashMap<>();
        jdbc.query("SELECT DISTINCT ON (licenca_id, tipo) licenca_id, tipo, status, aplicavel, pontuacao_risco,"
                + " origem::text FROM licenca_verificacao WHERE organization_id = ?"
                + " ORDER BY licenca_id, tipo, verificado_em DESC, id DESC",
                rs -> {
                    Verificacao v = new Verificacao(TipoVerificacao.valueOf(rs.getString("tipo")),
                            StatusVerificacao.valueOf(rs.getString("status")), rs.getBoolean("aplicavel"),
                            rs.getInt("pontuacao_risco"), origens(rs.getString(6)));
                    out.computeIfAbsent(rs.getObject("licenca_id", UUID.class), k -> new ArrayList<>()).add(v);
                }, org);
        return out;
    }

    @Override
    public Optional<Produto> produto(UUID org, UUID productId) {
        return jdbc.query("SELECT id, COALESCE(NULLIF(name, ''), description) AS nome, ncm FROM product"
                + " WHERE organization_id = ? AND id = ?",
                (rs, i) -> new Produto(rs.getObject("id", UUID.class), rs.getString("nome"), rs.getString("ncm")),
                org, productId).stream().findFirst();
    }

    private static final Map<TipoOpcao, String> EXISTE = new EnumMap<>(TipoOpcao.class);
    private static final Map<TipoOpcao, String> OPCOES = new EnumMap<>(TipoOpcao.class);

    static {
        EXISTE.put(TipoOpcao.EMPRESA, "SELECT count(*) FROM legal_entity WHERE organization_id = ? AND id = ?");
        EXISTE.put(TipoOpcao.PRODUTO, "SELECT count(*) FROM product WHERE organization_id = ? AND id = ?");
        EXISTE.put(TipoOpcao.EXPORTACAO, "SELECT count(*) FROM export WHERE organization_id = ? AND id = ?");
        EXISTE.put(TipoOpcao.RESPONSAVEL, "SELECT count(*) FROM organization_membership WHERE organization_id = ?"
                + " AND user_id = ?");
        OPCOES.put(TipoOpcao.EMPRESA, "SELECT id, razao_social AS nome FROM legal_entity WHERE organization_id = ?"
                + " ORDER BY 2, 1");
        OPCOES.put(TipoOpcao.PRODUTO, "SELECT id, COALESCE(NULLIF(name, ''), description) AS nome FROM product"
                + " WHERE organization_id = ? ORDER BY 2, 1");
        OPCOES.put(TipoOpcao.EXPORTACAO, "SELECT id, COALESCE(NULLIF(reference, ''), id::text) AS nome FROM export"
                + " WHERE organization_id = ? ORDER BY created_at DESC, 1");
        OPCOES.put(TipoOpcao.RESPONSAVEL, "SELECT u.id, u.name AS nome FROM app_user u"
                + " JOIN organization_membership m ON m.user_id = u.id WHERE m.organization_id = ?"
                + " AND m.status = 'ACTIVE' ORDER BY 2, 1");
    }

    @Override
    public boolean existe(UUID org, TipoOpcao tipo, UUID id) {
        Integer n = jdbc.queryForObject(EXISTE.get(tipo), Integer.class, org, id);
        return n != null && n > 0;
    }

    @Override
    public List<Opcao> opcoes(UUID org, TipoOpcao tipo) {
        return jdbc.query(OPCOES.get(tipo),
                (rs, i) -> new Opcao(rs.getObject("id", UUID.class), rs.getString("nome")), org);
    }

    private static Linha linha(ResultSet rs) throws SQLException {
        Timestamp calc = rs.getTimestamp("score_calculado_em");
        Timestamp cons = rs.getTimestamp("status_oficial_consultado_em");
        return new Linha(rs.getObject("id", UUID.class), rs.getObject("organization_id", UUID.class),
                rs.getString("numero"), rs.getString("numero_oficial"), rs.getString("tipo"),
                rs.getString("status"), rs.getObject("empresa_id", UUID.class), rs.getString("empresa_nome"),
                rs.getObject("product_id", UUID.class), rs.getString("produto_nome"),
                rs.getString("codigo_produto"), rs.getString("pais_destino"), rs.getString("pais_nome"),
                rs.getObject("orgao_regulador_id", UUID.class), rs.getString("orgao_sigla"),
                rs.getObject("responsavel_id", UUID.class), rs.getString("responsavel_nome"),
                rs.getObject("export_id", UUID.class), rs.getString("export_referencia"),
                rs.getObject("contrato_id", UUID.class), rs.getString("observacoes"),
                rs.getObject("emitida_em", LocalDate.class), rs.getObject("valida_ate", LocalDate.class),
                (Integer) rs.getObject("score_compliance"), calc == null ? null : calc.toInstant(),
                rs.getString("risco"), rs.getString("status_oficial"), rs.getString("status_oficial_fonte"),
                rs.getString("status_oficial_ambiente"), cons == null ? null : cons.toInstant(),
                rs.getLong("version"));
    }

    private static List<Origem> origens(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<Origem> out = new ArrayList<>();
            for (Map<String, String> m : JSON.readValue(json, ORIGENS)) {
                out.add(new Origem(m.get("kind"), m.get("id")));
            }
            return List.copyOf(out);
        } catch (java.io.IOException e) {
            return List.of();
        }
    }
}
