package com.eip.modules.customs.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Criacao de rascunhos dos documentos aduaneiros de um embarque ("Gerar Documentos"). Cada metodo
 * delega ao caso de uso real do modulo Customs (DU-E, Invoice, Packing List e BL) dentro do
 * Tenant informado. Somente rascunho: nenhum metodo envia o documento a orgao regulador nem
 * altera o status alem do estado inicial.
 */
public interface CriacaoDocumentosEmbarquePort {

    /**
     * Dados do embarque usados no pre-preenchimento. Campos ausentes ficam nulos; os nomes ja vem
     * resolvidos dos cadastros do Tenant (nada e copiado para o embarque).
     *
     * @param exportId id da exportacao (contrato) do embarque, quando existe
     * @param pesoBrutoKg soma dos pesos brutos dos containers, quando informados
     */
    record DadosEmbarque(
            UUID embarqueId,
            UUID exportId,
            String exportador,
            UUID importadorId,
            String importador,
            String incoterm,
            String modal,
            String portoOrigem,
            String portoDestino,
            UUID navioId,
            UUID transportadoraId,
            List<String> containers,
            BigDecimal pesoBrutoKg) {
    }

    /** Documento criado: id, numero e status iniciais do Customs. */
    record DocumentoCriado(UUID id, String numero, String status) {
    }

    /** DU-E em rascunho; parte da exportacao do embarque quando ela existe. */
    DocumentoCriado criarDue(UUID org, UUID userId, DadosEmbarque dados);

    /** Invoice em rascunho; {@code dueId} (opcional) liga a invoice a DU-E. */
    DocumentoCriado criarInvoice(UUID org, UUID userId, DadosEmbarque dados, UUID dueId);

    /** Packing List em rascunho, gerada a partir da invoice. */
    DocumentoCriado criarPackingList(UUID org, UUID userId, UUID invoiceId);

    /** BL em rascunho ligado ao embarque; {@code invoiceId} e {@code dueId} sao opcionais. */
    DocumentoCriado criarBillOfLading(UUID org, UUID userId, DadosEmbarque dados, UUID invoiceId, UUID dueId);
}
