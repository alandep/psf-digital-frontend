package com.eip.modules.logistics.domain.port.out;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.Cadastro;

/**
 * Outbound port: metadados dos anexos do embarque ({@code embarque_arquivo}) e consultas de nome
 * nos cadastros usadas para casar o texto lido pelo OCR. Toda operacao e restrita ao Tenant.
 */
public interface EmbarqueArquivoPort {

    /** Anexo; {@code ocrJson} e o resultado do ultimo OCR (nulo antes da primeira extracao). */
    record Arquivo(UUID id, UUID embarqueId, UUID organizationId, String docKind, String fileName, String mime,
            long sizeBytes, String storageKey, String storageUri, String ocrJson, UUID uploadedBy, OffsetDateTime uploadedAt) {
    }

    void inserir(Arquivo arquivo);

    /** Anexos do embarque, do mais antigo para o mais novo. */
    List<Arquivo> listar(UUID org, UUID embarqueId);

    Optional<Arquivo> buscar(UUID org, UUID embarqueId, UUID arquivoId);

    void atualizarOcr(UUID org, UUID arquivoId, String ocrJson);

    /** Ids dos registros do cadastro cujo nome e igual ao informado (sem diferenciar caixa nem espacos nas pontas). */
    List<UUID> idsPorNome(UUID org, Cadastro cadastro, String nome);

    /** Nome de exibicao do registro do cadastro. */
    Optional<String> nomeDe(UUID org, Cadastro cadastro, UUID id);
}
