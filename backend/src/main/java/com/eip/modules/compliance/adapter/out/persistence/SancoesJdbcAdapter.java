package com.eip.modules.compliance.adapter.out.persistence;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.compliance.domain.model.TipoEntidadeSancao;
import com.eip.modules.compliance.domain.port.out.SancoesPort;
import com.eip.modules.compliance.domain.sancoes.EntradaListaSancao;
import com.eip.modules.compliance.domain.sancoes.MotorCorrespondencia;

/** Adapter JDBC de Sancoes (V85 a V89). Consultas fixas com parametros, na transacao do chamador (RLS FORCE). */
@Repository
class SancoesJdbcAdapter implements SancoesPort {

    private static final String SELECT_LISTA = "SELECT l.id, l.codigo, l.nome, l.origem, l.fonte_url,"
            + " l.ultima_atualizacao, l.ativa, l.version,"
            + " (SELECT count(*) FROM entrada_lista e WHERE e.lista_id = l.id) AS total"
            + " FROM lista_sancoes l WHERE l.organization_id = ?";

    private static final String SELECT_VER = "SELECT v.id, v.entidade_nome, v.entidade_documento, v.entidade_pais,"
            + " v.entidade_tipo, v.lista_id, l.nome AS lista_nome, v.entrada_lista_id, e.nome AS entrada_nome,"
            + " e.motivo AS entrada_motivo, v.screening_id, v.similaridade, v.status, v.verificado_em,"
            + " u.name AS decidido_nome, v.decidido_em, v.justificativa_decisao, v.version FROM verificacao_sancao v"
            + " LEFT JOIN lista_sancoes l ON l.id = v.lista_id"
            + " LEFT JOIN entrada_lista e ON e.id = v.entrada_lista_id"
            + " LEFT JOIN app_user u ON u.id = v.decidido_por WHERE v.organization_id = ?";

    private final JdbcTemplate jdbc;

    SancoesJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Lista> listas(UUID org) {
        return jdbc.query(SELECT_LISTA + " ORDER BY l.ativa DESC, l.codigo, l.nome", (rs, i) -> lista(rs), org);
    }

    @Override
    public Optional<Lista> lista(UUID org, UUID id) {
        return jdbc.query(SELECT_LISTA + " AND l.id = ?", (rs, i) -> lista(rs), org, id).stream().findFirst();
    }

    @Override
    public boolean listaExiste(UUID org, String codigo, String nome, UUID excetoId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM lista_sancoes WHERE organization_id = ? AND codigo = ?"
                + " AND lower(btrim(nome)) = lower(btrim(?)) AND (?::uuid IS NULL OR id <> ?::uuid)", Integer.class,
                org, codigo, nome, excetoId, excetoId);
        return n != null && n > 0;
    }

    @Override
    public void inserirLista(UUID org, UUID id, String codigo, String nome, String origem, String fonteUrl,
            boolean ativa, UUID usuario) {
        jdbc.update("INSERT INTO lista_sancoes (id, organization_id, codigo, nome, origem, fonte_url, ativa, version,"
                + " created_by, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, now(), now())",
                id, org, codigo, nome, origem, fonteUrl, ativa, usuario);
    }

    @Override
    public boolean atualizarLista(UUID org, UUID id, String nome, String fonteUrl, boolean ativa, long versao) {
        return jdbc.update("UPDATE lista_sancoes SET nome = ?, fonte_url = ?, ativa = ?, version = version + 1,"
                + " updated_at = now() WHERE organization_id = ? AND id = ? AND version = ?",
                nome, fonteUrl, ativa, org, id, versao) == 1;
    }

    @Override
    public void tocarLista(UUID org, UUID id, Instant quando) {
        jdbc.update("UPDATE lista_sancoes SET ultima_atualizacao = ?, updated_at = now()"
                + " WHERE organization_id = ? AND id = ?", Timestamp.from(quando), org, id);
    }

    @Override
    public List<Entrada> entradasAtivas(UUID org) {
        return jdbc.query("SELECT e.id, e.lista_id, l.nome AS lista_nome, e.nome, e.aliases, e.tipo, e.pais_codigo,"
                + " e.identificadores, e.motivo, e.data_inclusao, e.updated_at FROM entrada_lista e"
                + " JOIN lista_sancoes l ON l.id = e.lista_id AND l.ativa"
                + " WHERE e.organization_id = ? ORDER BY e.lista_id, e.nome_normalizado, e.id",
                (rs, i) -> new Entrada(rs.getObject("id", UUID.class), rs.getObject("lista_id", UUID.class),
                        rs.getString("lista_nome"), new EntradaListaSancao(rs.getString("nome"),
                                textos(rs.getArray("aliases")), TipoEntidadeSancao.valueOf(rs.getString("tipo")),
                                rs.getString("pais_codigo"), textos(rs.getArray("identificadores")),
                                rs.getString("motivo"), rs.getObject("data_inclusao", LocalDate.class)),
                        rs.getTimestamp("updated_at").toInstant()),
                org);
    }

    @Override
    public int upsertEntradas(UUID org, UUID listaId, List<EntradaListaSancao> entradas) {
        int n = 0;
        for (EntradaListaSancao e : entradas) {
            String[] ids = e.identificadores().stream().sorted().toArray(String[]::new);
            String[] aliases = e.aliases().toArray(String[]::new);
            n += jdbc.update(con -> {
                var ps = con.prepareStatement("INSERT INTO entrada_lista (id, organization_id, lista_id, nome,"
                        + " nome_normalizado, aliases, tipo, pais_codigo, identificadores, motivo, data_inclusao,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), now())"
                        + " ON CONFLICT (organization_id, lista_id, nome_normalizado, tipo, identificadores)"
                        + " DO UPDATE SET nome = EXCLUDED.nome, aliases = EXCLUDED.aliases,"
                        + " pais_codigo = EXCLUDED.pais_codigo, motivo = EXCLUDED.motivo,"
                        + " data_inclusao = EXCLUDED.data_inclusao, updated_at = now()");
                ps.setObject(1, UUID.randomUUID());
                ps.setObject(2, org);
                ps.setObject(3, listaId);
                ps.setString(4, e.nome());
                ps.setString(5, MotorCorrespondencia.normalizar(e.nome()));
                ps.setArray(6, con.createArrayOf("text", aliases));
                ps.setString(7, e.tipo().name());
                ps.setString(8, e.paisCodigo());
                ps.setArray(9, con.createArrayOf("text", ids));
                ps.setString(10, e.motivo());
                ps.setObject(11, e.dataInclusao());
                return ps;
            });
        }
        return n;
    }

    @Override
    public void inserirArquivo(UUID org, UUID listaId, String storageKey, String nome, String contentType,
            long tamanho, String hash, int importadas, int rejeitadas, UUID usuario) {
        jdbc.update("INSERT INTO sancoes_arquivo (id, organization_id, lista_id, storage_key, nome, content_type,"
                + " tamanho_bytes, hash_sha256, linhas_importadas, linhas_rejeitadas, enviado_por, enviado_em)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())", UUID.randomUUID(), org, listaId, storageKey,
                nome, contentType, tamanho, hash, importadas, rejeitadas, usuario);
    }

    @Override
    public void registrarEvento(UUID org, UUID listaId, UUID verificacaoId, String evento, String origem,
            Integer numeroEntradas, String hash, String detalhesJson, UUID usuario) {
        jdbc.update("INSERT INTO sancoes_historico (id, organization_id, lista_id, verificacao_id, evento, origem,"
                + " numero_entradas, hash_arquivo, detalhes, usuario_id, ocorrido_em)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, COALESCE(?::jsonb, '{}'::jsonb), ?, now())",
                UUID.randomUUID(), org, listaId, verificacaoId, evento, origem, numeroEntradas, hash, detalhesJson,
                usuario);
    }

    private static final String SELECT_HIST = "SELECT h.id, h.evento, h.origem, h.numero_entradas, h.hash_arquivo,"
            + " h.detalhes::text AS detalhes, u.name AS usuario_nome, h.ocorrido_em FROM sancoes_historico h"
            + " LEFT JOIN app_user u ON u.id = h.usuario_id WHERE h.organization_id = ?";

    @Override
    public List<Evento> historicoLista(UUID org, UUID listaId) {
        return jdbc.query(SELECT_HIST + " AND h.lista_id = ? ORDER BY h.ocorrido_em DESC", (rs, i) -> evento(rs),
                org, listaId);
    }

    @Override
    public List<Evento> historicoVerificacao(UUID org, UUID verificacaoId) {
        return jdbc.query(SELECT_HIST + " AND h.verificacao_id = ? ORDER BY h.ocorrido_em DESC",
                (rs, i) -> evento(rs), org, verificacaoId);
    }

    @Override
    public UUID inserirVerificacao(UUID org, NovaVerificacao v, UUID usuario) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO verificacao_sancao (id, organization_id, entidade_nome, entidade_documento,"
                + " entidade_pais, entidade_tipo, lista_id, entrada_lista_id, screening_id, similaridade, status,"
                + " verificado_em, verificado_por, version) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now(), ?, 0)",
                id, org, v.entidadeNome(), v.entidadeDocumento(), v.entidadePais(), v.entidadeTipo(), v.listaId(),
                v.entradaId(), v.screeningId(), v.similaridade(), v.status(), usuario);
        return id;
    }

    @Override
    public List<Verificacao> verificacoesRecentes(UUID org) {
        List<Verificacao> todas = jdbc.query(SELECT_VER + " ORDER BY v.verificado_em DESC, v.id",
                (rs, i) -> verificacao(rs), org);
        // Ultima rodada por entidade: as linhas de uma rodada compartilham o mesmo verificado_em (now() da transacao).
        Map<String, Instant> ultima = new LinkedHashMap<>();
        List<Verificacao> out = new ArrayList<>();
        for (Verificacao v : todas) {
            String chave = MotorCorrespondencia.normalizar(v.entidadeNome()) + "|"
                    + (v.entidadeDocumento() == null ? "" : v.entidadeDocumento().replaceAll("[^A-Za-z0-9]", ""))
                            .toUpperCase(Locale.ROOT);
            Instant u = ultima.putIfAbsent(chave, v.verificadoEm());
            if (u == null || u.equals(v.verificadoEm())) {
                out.add(v);
            }
        }
        return out;
    }

    @Override
    public Optional<Verificacao> verificacao(UUID org, UUID id) {
        return jdbc.query(SELECT_VER + " AND v.id = ?", (rs, i) -> verificacao(rs), org, id).stream().findFirst();
    }

    @Override
    public List<Verificacao> porScreening(UUID org, UUID screeningId) {
        return jdbc.query(SELECT_VER + " AND v.screening_id = ? ORDER BY v.similaridade DESC, v.id",
                (rs, i) -> verificacao(rs), org, screeningId);
    }

    @Override
    public List<Decisao> decisoesFalsoPositivo(UUID org, String nomeNormalizado, String documento) {
        List<Decisao> out = new ArrayList<>();
        jdbc.query("SELECT entidade_nome, entidade_documento, entrada_lista_id, status, decidido_em"
                + " FROM verificacao_sancao WHERE organization_id = ? AND status = 'FALSO_POSITIVO'"
                + " AND entrada_lista_id IS NOT NULL AND decidido_em IS NOT NULL", rs -> {
                    String doc = rs.getString("entidade_documento");
                    boolean mesmoDoc = documento != null && !documento.isBlank() && doc != null
                            && doc.replaceAll("[^A-Za-z0-9]", "").equalsIgnoreCase(documento);
                    if (mesmoDoc || MotorCorrespondencia.normalizar(rs.getString("entidade_nome"))
                            .equals(nomeNormalizado)) {
                        out.add(new Decisao(rs.getObject("entrada_lista_id", UUID.class), rs.getString("status"),
                                rs.getTimestamp("decidido_em").toInstant()));
                    }
                }, org);
        return out;
    }

    @Override
    public boolean decidir(UUID org, UUID id, String status, String justificativa, UUID usuario, long versao) {
        return jdbc.update("UPDATE verificacao_sancao SET status = ?, justificativa_decisao = ?, decidido_por = ?,"
                + " decidido_em = now(), version = version + 1 WHERE organization_id = ? AND id = ? AND version = ?",
                status, justificativa, usuario, org, id, versao) == 1;
    }

    // ------------------------------------------------------------ mapeamento

    private static Lista lista(ResultSet rs) throws SQLException {
        Timestamp t = rs.getTimestamp("ultima_atualizacao");
        return new Lista(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("nome"),
                rs.getString("origem"), rs.getString("fonte_url"), t == null ? null : t.toInstant(),
                rs.getBoolean("ativa"), rs.getLong("total"), rs.getLong("version"));
    }

    private static Verificacao verificacao(ResultSet rs) throws SQLException {
        Timestamp d = rs.getTimestamp("decidido_em");
        return new Verificacao(rs.getObject("id", UUID.class), rs.getString("entidade_nome"),
                rs.getString("entidade_documento"), rs.getString("entidade_pais"), rs.getString("entidade_tipo"),
                rs.getObject("lista_id", UUID.class), rs.getString("lista_nome"),
                rs.getObject("entrada_lista_id", UUID.class), rs.getString("entrada_nome"),
                rs.getString("entrada_motivo"), rs.getObject("screening_id", UUID.class),
                rs.getDouble("similaridade"), rs.getString("status"), rs.getTimestamp("verificado_em").toInstant(),
                rs.getString("decidido_nome"), d == null ? null : d.toInstant(), rs.getString("justificativa_decisao"),
                rs.getLong("version"));
    }

    private static Evento evento(ResultSet rs) throws SQLException {
        int n = rs.getInt("numero_entradas");
        return new Evento(rs.getObject("id", UUID.class), rs.getString("evento"), rs.getString("origem"),
                rs.wasNull() ? null : n, rs.getString("hash_arquivo"), rs.getString("detalhes"),
                rs.getString("usuario_nome"), rs.getTimestamp("ocorrido_em").toInstant());
    }

    private static List<String> textos(Array a) throws SQLException {
        if (a == null) {
            return List.of();
        }
        return Arrays.stream((Object[]) a.getArray()).map(Object::toString).toList();
    }
}
