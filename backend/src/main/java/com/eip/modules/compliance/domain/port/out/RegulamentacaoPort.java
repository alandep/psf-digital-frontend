package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.compliance.domain.regulamentacao.MotorRegulatorio.DadosOperacionais;

/**
 * Outbound port das regulamentacoes ({@code regulamentacao} e tabelas filhas, V78 a V82). Todos os metodos recebem o
 * Tenant e filtram {@code organization_id} explicitamente, alem da RLS. A data de consulta nunca e lida do banco.
 */
public interface RegulamentacaoPort {

    String OCR_NAO_EXECUTADO = "NAO_EXECUTADO";
    String OCR_CONCLUIDO = "CONCLUIDO";
    String OCR_FALHA = "FALHA";
    String OCR_SEM_FRANQUIA = "SEM_FRANQUIA";

    /** Linha da regulamentacao com os nomes ja resolvidos e os produtos e NCM afetados. */
    record Linha(UUID id, String numeroOficial, String titulo, String descricao, String paisCodigo, String paisNome,
            UUID orgaoId, String orgaoSigla, String orgaoNome, String categoria, String tipo, String status,
            String criticidade, LocalDate dataPublicacao, LocalDate vigenciaInicio, LocalDate vigenciaFim,
            String fonteOficial, String urlOficial, long version, List<UUID> produtos, List<String> ncms) {
    }

    /** Campos gravaveis no cadastro e na edicao. */
    record Gravacao(String numeroOficial, String titulo, String descricao, String paisCodigo, UUID orgaoId,
            String categoria, String tipo, String status, String criticidade, LocalDate dataPublicacao,
            LocalDate vigenciaInicio, LocalDate vigenciaFim, String fonteOficial, String urlOficial,
            List<UUID> produtos, List<String> ncms) {
    }

    /** Evento do Historico_Alteracoes. */
    record Evento(UUID id, String evento, String campo, String valorAnterior, String valorNovo, UUID usuarioId,
            String usuarioNome, Instant ocorridoEm, String detalhes) {
    }

    /** Anexo (PDF da norma) com o estado do OCR. */
    record Arquivo(UUID id, UUID regulamentacaoId, String storageKey, String storageUri, String nome,
            String contentType, long tamanhoBytes, String ocrStatus, String ocrSugestoes, UUID enviadoPor,
            Instant enviadoEm) {
    }

    /** Opcao de combo (id e rotulo). */
    record Opcao(UUID id, String nome) {
    }

    /** Produto do Tenant com NCM. */
    record Produto(UUID id, String nome, String ncm) {
    }

    /** Par (pais, produto) candidato a linha da Matriz_Pais_Produto, com as origens que o geraram. */
    record ParMatriz(String paisCodigo, String paisNome, UUID produtoId, String produtoNome, String ncm) {
    }

    List<Linha> listar(UUID org);

    Optional<Linha> porId(UUID org, UUID id);

    void inserir(UUID org, UUID id, Gravacao g, UUID usuario);

    /** @return {@code false} quando a {@code version} esperada diverge (ou a linha nao existe). */
    boolean atualizar(UUID org, UUID id, Gravacao g, long versaoEsperada);

    /** Existe outra regulamentacao com o mesmo (pais, orgao, numero oficial). */
    boolean numeroExiste(UUID org, String paisCodigo, UUID orgaoId, String numeroOficial, UUID excetoId);

    /** Datas dos eventos do historico por regulamentacao (insumo do KPI Alteracoes Recentes). */
    java.util.Map<UUID, List<LocalDate>> datasHistorico(UUID org);

    void registrarEvento(UUID org, UUID regulamentacaoId, UUID usuario, String evento, String campo,
            String valorAnterior, String valorNovo, String detalhesJson);

    List<Evento> historico(UUID org, UUID regulamentacaoId);

    void inserirArquivo(UUID org, Arquivo a);

    List<Arquivo> arquivos(UUID org, UUID regulamentacaoId);

    Optional<Arquivo> arquivo(UUID org, UUID regulamentacaoId, UUID arquivoId);

    void atualizarOcr(UUID org, UUID arquivoId, String ocrStatus, String ocrSugestoes);

    /** Registros operacionais do Tenant (exportacoes nao concluidas, embarques ativos, licencas, certificados). */
    DadosOperacionais dadosOperacionais(UUID org);

    /** Pares (pais, produto) das exportacoes nao concluidas e das regulamentacoes. */
    List<ParMatriz> paresMatriz(UUID org);

    /** Nomes dos paises (alpha2 mais nome em pt) para combos e rotulos. */
    String nomePais(String paisCodigo);

    boolean orgaoExiste(UUID org, UUID orgaoId);

    boolean produtoExiste(UUID org, UUID produtoId);

    List<Opcao> usuariosDoTenant(UUID org);

    /** Produtos do Tenant (id, descricao e NCM) para o combo de produtos afetados. */
    List<Produto> produtos(UUID org);

    Optional<UUID> orgaoPorSigla(UUID org, String siglaOuNome, String paisCodigo);

    Optional<String> paisPorNomeOuCodigo(String valor);

    Optional<UUID> produtoPorNome(UUID org, String nome);
    /** Contagens por par (pais, produto) na Data_Consulta: certificados vigentes, licencas vigentes e cadastradas. */
    record ContagemPar(String paisCodigo, UUID produtoId, long certificadosVigentes, long licencasVigentes,
            long licencasCadastradas) {
    }

    List<ContagemPar> contagensPorPar(UUID org, LocalDate hoje);

    /** Certificados vigentes com validade em [hoje, fim]. */
    long certificadosVencendo(UUID org, LocalDate hoje, LocalDate fim);

}
