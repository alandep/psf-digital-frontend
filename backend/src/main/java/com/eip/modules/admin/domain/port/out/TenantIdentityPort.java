package com.eip.modules.admin.domain.port.out;

import java.util.UUID;

/**
 * Cria a identidade de um novo Tenant (usuário + credencial + organização + empresa + vínculo de administrador)
 * para o fluxo de Convite de Experimentação. Tabelas de identidade, sem RLS. O cadastro público continua no
 * {@code SignupService}; esta porta não altera aquele fluxo.
 */
public interface TenantIdentityPort {

    boolean emailEmUso(String emailNormalizado);

    boolean cpfEmUso(String cpfLookupHash);

    /** CNPJ (só dígitos) já cadastrado em outra empresa. */
    boolean cnpjEmUso(String cnpjDigitos);

    /** Documento fiscal estrangeiro (país + número) já cadastrado em outra empresa. */
    boolean taxIdEmUso(String pais, String taxId);

    IdentidadeCriada criar(NovaIdentidade n);

    /**
     * @param cpfLookupHash null para estrangeiro (documento em docTipo/docNumero/docPais)
     * @param senhaHash     senha já codificada (nunca em texto puro)
     * @param cnpj          null para empresa estrangeira (documento em taxIdType/taxId)
     */
    record NovaIdentidade(String nome, String email, String telefone, String cpfLookupHash, String docTipo,
            String docNumero, String docPais, String senhaHash, String razaoSocial, String nomeFantasia,
            String segmento, String paisEmpresa, String cnpj, String taxIdType, String taxId) {

        @Override
        public String toString() {
            return "NovaIdentidade[email=" + email + ", pais=" + paisEmpresa + "]";
        }
    }

    record IdentidadeCriada(UUID organizationId, UUID userId) {
    }
}
