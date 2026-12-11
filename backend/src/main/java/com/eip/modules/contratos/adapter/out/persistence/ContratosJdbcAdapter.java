package com.eip.modules.contratos.adapter.out.persistence;

import com.eip.modules.contratos.domain.ContratosPort;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class ContratosJdbcAdapter implements ContratosPort {

    private final NamedParameterJdbcTemplate jdbc;

    public ContratosJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = new NamedParameterJdbcTemplate(jdbc);
    }

    private static MapSqlParameterSource org(UUID org) {
        return new MapSqlParameterSource("org", org);
    }

    private static Contrato contrato(ResultSet rs, int i) throws SQLException {
        return new Contrato(rs.getObject("id", UUID.class), rs.getString("numero"), rs.getString("status"),
                rs.getObject("exportador_id", UUID.class), rs.getString("exportador_nome"), rs.getObject("cliente_id", UUID.class),
                rs.getString("importador_nome"), rs.getString("importador_pais"), rs.getString("pais_destino"), rs.getString("moeda"),
                rs.getString("incoterm"), rs.getBigDecimal("valor_total"), rs.getString("porto_origem"), rs.getString("porto_destino"),
                rs.getObject("data_contrato", LocalDate.class), rs.getObject("data_embarque", LocalDate.class), rs.getBigDecimal("frete"),
                rs.getBigDecimal("seguro"), rs.getBigDecimal("manuseio"), rs.getObject("template_id", UUID.class), rs.getString("texto"),
                rs.getLong("version"), rs.getObject("created_by", UUID.class), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }

    private static Template template(ResultSet rs, int i) throws SQLException {
        return new Template(rs.getObject("id", UUID.class), rs.getString("codigo"), rs.getString("nome"), rs.getString("commodity"),
                rs.getString("contract_type"), rs.getString("moeda"), rs.getString("incoterm"), rs.getString("padrao"), rs.getBoolean("ativo"),
                rs.getBoolean("ia_habilitada"), rs.getInt("versao"), rs.getString("dados"), rs.getObject("created_by", UUID.class),
                rs.getObject("updated_by", UUID.class), rs.getObject("created_at", OffsetDateTime.class),
                rs.getObject("updated_at", OffsetDateTime.class));
    }

    @Override
    public List<Contrato> contratos(UUID org) {
        return jdbc.query("SELECT * FROM contrato WHERE organization_id = :org ORDER BY created_at DESC LIMIT 5000", org(org),
                ContratosJdbcAdapter::contrato);
    }

    @Override
    public Optional<Contrato> contrato(UUID org, UUID id) {
        return jdbc.query("SELECT * FROM contrato WHERE organization_id = :org AND id = :id", org(org).addValue("id", id),
                ContratosJdbcAdapter::contrato).stream().findFirst();
    }

    @Override
    public boolean numeroEmUso(UUID org, String numero, UUID ignorar) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM contrato WHERE organization_id = :org AND lower(numero) = lower(:n)
                   AND (CAST(:id AS uuid) IS NULL OR id <> :id)""", org(org).addValue("n", numero).addValue("id", ignorar), Integer.class);
        return n != null && n > 0;
    }

    @Override
    public String proximoNumero(UUID org, int ano) {
        Integer n = jdbc.queryForObject("""
                SELECT COALESCE(max(CAST(substring(numero FROM '(\\d+)$') AS int)), 0) + 1 FROM contrato
                 WHERE organization_id = :org AND numero LIKE :p""", org(org).addValue("p", "CT-" + ano + "-%"), Integer.class);
        return "CT-%d-%04d".formatted(ano, n == null ? 1 : n);
    }

    @Override
    public void salvarContrato(UUID org, Contrato c, boolean novo) {
        var p = org(org).addValue("id", c.id()).addValue("num", c.numero()).addValue("st", c.status()).addValue("exp", c.exportadorId())
                .addValue("expn", c.exportadorNome()).addValue("cli", c.clienteId()).addValue("imp", c.importadorNome())
                .addValue("impp", c.importadorPais()).addValue("pais", c.paisDestino()).addValue("moeda", c.moeda())
                .addValue("inc", c.incoterm()).addValue("valor", c.valorTotal()).addValue("po", c.portoOrigem()).addValue("pd", c.portoDestino())
                .addValue("dc", c.dataContrato()).addValue("de", c.dataEmbarque()).addValue("frete", c.frete()).addValue("seg", c.seguro())
                .addValue("man", c.manuseio()).addValue("tpl", c.templateId()).addValue("txt", c.texto()).addValue("usr", c.criadoPor())
                .addValue("v", c.versao());
        if (novo) {
            jdbc.update("""
                    INSERT INTO contrato (id, organization_id, numero, status, exportador_id, exportador_nome, cliente_id, importador_nome,
                           importador_pais, pais_destino, moeda, incoterm, valor_total, porto_origem, porto_destino, data_contrato, data_embarque,
                           frete, seguro, manuseio, template_id, texto, created_by)
                    VALUES (:id, :org, :num, :st, :exp, :expn, :cli, :imp, :impp, :pais, :moeda, :inc, :valor, :po, :pd, :dc, :de, :frete,
                            :seg, :man, :tpl, :txt, :usr)""", p);
        } else {
            int n = jdbc.update("""
                    UPDATE contrato SET numero = :num, status = :st, exportador_id = :exp, exportador_nome = :expn, cliente_id = :cli,
                           importador_nome = :imp, importador_pais = :impp, pais_destino = :pais, moeda = :moeda, incoterm = :inc,
                           valor_total = :valor, porto_origem = :po, porto_destino = :pd, data_contrato = :dc, data_embarque = :de,
                           frete = :frete, seguro = :seg, manuseio = :man, template_id = :tpl, texto = :txt, version = version + 1,
                           updated_at = now()
                     WHERE organization_id = :org AND id = :id AND version = :v""", p);
            if (n == 0) {
                throw new com.eip.platform.error.ConcurrentModificationConflictException(
                        "O contrato foi alterado por outro usu\u00e1rio. Recarregue e tente de novo.");
            }
        }
    }

    @Override
    public void excluirContrato(UUID org, UUID id) {
        jdbc.update("DELETE FROM contrato WHERE organization_id = :org AND id = :id", org(org).addValue("id", id));
    }

    @Override
    public List<Exportador> exportadores(UUID org) {
        return jdbc.query("""
                SELECT id, COALESCE(NULLIF(nome_fantasia, ''), razao_social) AS nome, cnpj FROM legal_entity
                 WHERE organization_id = :org ORDER BY 2""", org(org),
                (rs, i) -> new Exportador(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)));
    }

    @Override
    public Optional<Map<String, Object>> cliente(UUID org, UUID id) {
        return jdbc.queryForList("SELECT id, name, country FROM customer WHERE organization_id = :org AND id = :id",
                org(org).addValue("id", id)).stream().findFirst();
    }

    @Override
    public List<Template> templates(UUID org) {
        return jdbc.query("SELECT id, codigo, nome, commodity, contract_type, moeda, incoterm, padrao, ativo, ia_habilitada, versao, "
                + "dados::text AS dados, created_by, updated_by, created_at, updated_at FROM contrato_template WHERE organization_id = :org "
                + "ORDER BY lower(nome)", org(org), ContratosJdbcAdapter::template);
    }

    @Override
    public Optional<Template> template(UUID org, UUID id) {
        return jdbc.query("SELECT id, codigo, nome, commodity, contract_type, moeda, incoterm, padrao, ativo, ia_habilitada, versao, "
                + "dados::text AS dados, created_by, updated_by, created_at, updated_at FROM contrato_template WHERE organization_id = :org "
                + "AND id = :id", org(org).addValue("id", id), ContratosJdbcAdapter::template).stream().findFirst();
    }

    @Override
    public boolean codigoEmUso(UUID org, String codigo, UUID ignorar) {
        Integer n = jdbc.queryForObject("""
                SELECT count(*) FROM contrato_template WHERE organization_id = :org AND lower(codigo) = lower(:c)
                   AND (CAST(:id AS uuid) IS NULL OR id <> :id)""", org(org).addValue("c", codigo).addValue("id", ignorar), Integer.class);
        return n != null && n > 0;
    }

    @Override
    public void salvarTemplate(UUID org, Template t, boolean novo) {
        var p = org(org).addValue("id", t.id()).addValue("cod", t.codigo()).addValue("nome", t.nome()).addValue("com", t.commodity())
                .addValue("tipo", t.tipo()).addValue("moeda", t.moeda()).addValue("inc", t.incoterm()).addValue("pad", t.padrao())
                .addValue("ativo", t.ativo()).addValue("ia", t.ia()).addValue("ver", t.versao()).addValue("dados", t.dados())
                .addValue("cb", t.criadoPor()).addValue("ub", t.atualizadoPor());
        if (novo) {
            jdbc.update("""
                    INSERT INTO contrato_template (id, organization_id, codigo, nome, commodity, contract_type, moeda, incoterm, padrao, ativo,
                           ia_habilitada, versao, dados, created_by, updated_by)
                    VALUES (:id, :org, :cod, :nome, :com, :tipo, :moeda, :inc, :pad, :ativo, :ia, :ver, CAST(:dados AS jsonb), :cb, :ub)""", p);
        } else {
            jdbc.update("""
                    UPDATE contrato_template SET codigo = :cod, nome = :nome, commodity = :com, contract_type = :tipo, moeda = :moeda,
                           incoterm = :inc, padrao = :pad, ativo = :ativo, ia_habilitada = :ia, versao = :ver, dados = CAST(:dados AS jsonb),
                           updated_by = :ub, updated_at = now() WHERE organization_id = :org AND id = :id""", p);
        }
    }

    @Override
    public void registrarVersao(UUID org, UUID template, int versao, String dados, UUID usuario) {
        jdbc.update("""
                INSERT INTO contrato_template_versao (id, organization_id, template_id, versao, dados, criado_por)
                VALUES (:id, :org, :t, :v, CAST(:d AS jsonb), :u)""", org(org).addValue("id", UUID.randomUUID()).addValue("t", template)
                .addValue("v", versao).addValue("d", dados).addValue("u", usuario));
    }

    @Override
    public List<Map<String, Object>> versoes(UUID org, UUID template) {
        return jdbc.queryForList("""
                SELECT versao, dados::text AS dados, criado_por, criado_em FROM contrato_template_versao
                 WHERE organization_id = :org AND template_id = :t ORDER BY versao DESC""", org(org).addValue("t", template));
    }

    @Override
    public void excluirTemplate(UUID org, UUID id) {
        jdbc.update("DELETE FROM contrato_template WHERE organization_id = :org AND id = :id", org(org).addValue("id", id));
    }

    @Override
    public long contratosDoTemplate(UUID org, UUID template) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM contrato WHERE organization_id = :org AND template_id = :t",
                org(org).addValue("t", template), Long.class);
        return n == null ? 0 : n;
    }
}
