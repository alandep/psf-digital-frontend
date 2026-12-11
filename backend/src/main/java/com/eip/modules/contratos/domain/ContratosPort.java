package com.eip.modules.contratos.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Persistencia de contratos e templates (RLS + filtro explicito por organizacao). */
public interface ContratosPort {

    record Contrato(UUID id, String numero, String status, UUID exportadorId, String exportadorNome, UUID clienteId, String importadorNome,
            String importadorPais, String paisDestino, String moeda, String incoterm, BigDecimal valorTotal, String portoOrigem,
            String portoDestino, LocalDate dataContrato, LocalDate dataEmbarque, BigDecimal frete, BigDecimal seguro, BigDecimal manuseio,
            UUID templateId, String texto, long versao, UUID criadoPor, OffsetDateTime criadoEm, OffsetDateTime atualizadoEm) {
    }

    record Template(UUID id, String codigo, String nome, String commodity, String tipo, String moeda, String incoterm, String padrao,
            boolean ativo, boolean ia, int versao, String dados, UUID criadoPor, UUID atualizadoPor, OffsetDateTime criadoEm,
            OffsetDateTime atualizadoEm) {
    }

    record Exportador(UUID id, String nome, String cnpj) {
    }

    List<Contrato> contratos(UUID org);

    Optional<Contrato> contrato(UUID org, UUID id);

    boolean numeroEmUso(UUID org, String numero, UUID ignorar);

    String proximoNumero(UUID org, int ano);

    void salvarContrato(UUID org, Contrato c, boolean novo);

    void excluirContrato(UUID org, UUID id);

    List<Exportador> exportadores(UUID org);

    Optional<Map<String, Object>> cliente(UUID org, UUID id);

    List<Template> templates(UUID org);

    Optional<Template> template(UUID org, UUID id);

    boolean codigoEmUso(UUID org, String codigo, UUID ignorar);

    void salvarTemplate(UUID org, Template t, boolean novo);

    void registrarVersao(UUID org, UUID template, int versao, String dados, UUID usuario);

    List<Map<String, Object>> versoes(UUID org, UUID template);

    void excluirTemplate(UUID org, UUID id);

    long contratosDoTemplate(UUID org, UUID template);
}
