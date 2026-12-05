package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao;

/**
 * Outbound port da tela Licencas (docs/licencas-contract.md): leitura da lista com os nomes ja resolvidos,
 * gravacao do cadastro com controle por {@code version}, ciclo de vida, score persistido e combos. Todos os
 * metodos recebem o Tenant e filtram {@code organization_id} explicitamente (alem da RLS).
 */
public interface LicencaGestaoPort {

    /** Linha da licenca com os nomes de empresa, produto, pais, orgao, responsavel e exportacao. */
    record Linha(UUID id, UUID organizationId, String numero, String numeroOficial, String tipo, String status,
            UUID empresaId, String empresaNome, UUID productId, String produtoNome, String codigoProduto,
            String paisDestino, String paisNome, UUID orgaoId, String orgaoSigla, UUID responsavelId,
            String responsavelNome, UUID exportId, String exportReferencia, UUID contratoId, String observacoes,
            LocalDate emissao, LocalDate validade, Integer score, Instant scoreCalculadoEm, String risco,
            String statusOficial, String statusOficialFonte, String statusOficialAmbiente,
            Instant statusOficialConsultadoEm, long version) {
    }

    /** Campos gravaveis no cadastro e na edicao. */
    record Gravacao(String nome, String numero, String numeroOficial, String tipo, String status, UUID empresaId,
            UUID productId, String codigoProduto, String paisDestino, UUID orgaoId, String orgaoSigla,
            UUID responsavelId, UUID exportId, UUID contratoId, String observacoes, LocalDate emissao,
            LocalDate validade) {
    }

    /** Combos da tela. */
    enum TipoOpcao { EMPRESA, PRODUTO, EXPORTACAO, RESPONSAVEL }

    record Opcao(UUID id, String nome) {
    }

    record Produto(UUID id, String nome, String ncm) {
    }

    List<Linha> listar(UUID org);

    Optional<Linha> porId(UUID org, UUID id);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    /** @return {@code false} quando a {@code version} esperada diverge (ou a linha nao existe). */
    boolean atualizar(UUID org, UUID id, Gravacao g, long versaoEsperada, UUID usuario);

    /** Troca status e validade (renovar, suspender, cancelar) com controle de versao. */
    boolean atualizarCicloDeVida(UUID org, UUID id, String status, LocalDate validade, String observacoes,
            long versaoEsperada, UUID usuario);

    /** Persiste score, risco e a data do calculo (Formula F10). Score e risco nulos limpam o valor. */
    void gravarScore(UUID org, UUID id, Integer score, String risco, Instant calculadoEm);

    /** Grava o ultimo status oficial lido (somente leitura no orgao); nao altera o status persistido nem a version. */
    void gravarStatusOficial(UUID org, UUID id, String status, String fonte, String ambiente, Instant consultadoEm);

    /** Existe outra licenca do mesmo orgao com o mesmo numero oficial. */
    boolean numeroOficialExiste(UUID org, UUID orgaoId, String numeroOficial, UUID excetoId);

    /** Verificacao mais recente de cada tipo, por licenca (insumo do KPI de nao conformidades). */
    Map<UUID, List<Verificacao>> verificacoesRecentes(UUID org);

    /** Licencas vinculadas a uma exportacao. */
    List<Linha> porExportacao(UUID org, UUID exportId);

    /** Dados do produto (descricao e NCM); vazio quando nao pertence ao Tenant. */
    Optional<Produto> produto(UUID org, UUID productId);

    boolean existe(UUID org, TipoOpcao tipo, UUID id);

    List<Opcao> opcoes(UUID org, TipoOpcao tipo);
}
