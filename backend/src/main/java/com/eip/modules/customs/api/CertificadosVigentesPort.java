package com.eip.modules.customs.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Leitura (somente consulta) da cobertura das exigencias de certificado de um pais e de um NCM por
 * certificados vigentes vinculados a uma exportacao (Formula F8, linha "Exigencias do Pais").
 *
 * <p>Certificado vigente: status {@code EMITIDO}, {@code VALIDO} ou {@code VINCULADO} e
 * {@code expiry_date} nula ou igual/posterior a data de consulta (mesma regra do modulo Customs).
 * Certificados e exigencias de outro Tenant nao retornam (RLS + filtro de organizacao).
 */
public interface CertificadosVigentesPort {

    /** Exigencia aplicavel ao pais e ao NCM; {@code nivel} e OBRIGATORIO, RECOMENDADO ou OPCIONAL. */
    record Exigencia(String tipoCertificado, String nivel, String orgaoEmissor,
            Integer prazoEstimadoDias, Integer validadeMeses) {
    }

    /** Certificado vigente que cobre uma exigencia. */
    record CertificadoVigente(UUID id, String numero, String tipo, String status, LocalDate validade) {
    }

    /** Exigencia e o certificado vigente que a cobre; {@code certificado} nulo significa "Ausente". */
    record Cobertura(Exigencia exigencia, CertificadoVigente certificado) {

        public boolean ausente() {
            return certificado == null;
        }
    }

    /**
     * Cobertura de cada exigencia do pais e do NCM pelos certificados vigentes vinculados a
     * {@code exportacaoId} (nulo: nenhum certificado cobre).
     *
     * @param org          Tenant
     * @param exportacaoId exportacao dona dos certificados (opcional)
     * @param paisCodigo   ISO2 do pais de destino
     * @param ncm          NCM do produto (com ou sem pontuacao)
     * @param consulta     data de consulta (injetada pelo chamador)
     */
    List<Cobertura> cobertura(UUID org, UUID exportacaoId, String paisCodigo, String ncm, LocalDate consulta);
}
