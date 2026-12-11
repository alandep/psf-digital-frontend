package com.eip.modules.superadmin.domain.port.out;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Convites de Experimentação ({@code trial_invitation}, tabela da plataforma, sem tenant) e indicadores de uso do
 * Tenant criado na ativação (lidos pelo papel de relatórios, somente leitura).
 */
public interface ConvitesPort {

    List<Convite> listar();

    Optional<Convite> porId(UUID id);

    Optional<Convite> porTokenHash(String tokenHash);

    /** Existe convite em aberto (RASCUNHO ou PENDENTE) para o e-mail, fora o {@code exceto}. */
    boolean existeAbertoPorEmail(String email, UUID exceto);

    /** E-mail já pertence a um usuário do EIP. */
    boolean emailComConta(String email);

    void inserir(Convite c, UUID usuario);

    /**
     * Grava o convite com controle de concorrência.
     *
     * @return false se a versão mudou (outro usuário alterou o convite)
     */
    boolean atualizar(Convite c, long versaoEsperada);

    void evento(UUID conviteId, String tipo, String detalhe, UUID usuario);

    List<Evento> eventos(UUID conviteId);

    /** Uso da plataforma pelo Tenant do convite (vazio quando ainda não ativado). */
    Optional<Uso> uso(UUID organizationId, UUID userId);

    record Convite(UUID id, String nome, String email, String telefone, String empresa, String pais, String cnpj,
            String taxIdType, String taxId, String segmento, int diasTeste, Set<String> modulos, BigDecimal limiteIa,
            BigDecimal limiteOcr, boolean dadosDemo, String observacoes, String status, String tokenHash,
            OffsetDateTime tokenExpiraEm, OffsetDateTime enviadoEm, int envios, OffsetDateTime ativadoEm,
            OffsetDateTime trialFim, UUID organizationId, UUID userId, UUID leadId, OffsetDateTime revogadoEm,
            String motivoRevogacao, OffsetDateTime convertidoEm, String pendencia, OffsetDateTime criadoEm,
            OffsetDateTime atualizadoEm, long version) {

        public Convite comStatus(String novo) {
            return new Convite(id, nome, email, telefone, empresa, pais, cnpj, taxIdType, taxId, segmento, diasTeste,
                    modulos, limiteIa, limiteOcr, dadosDemo, observacoes, novo, tokenHash, tokenExpiraEm, enviadoEm,
                    envios, ativadoEm, trialFim, organizationId, userId, leadId, revogadoEm, motivoRevogacao,
                    convertidoEm, pendencia, criadoEm, atualizadoEm, version);
        }

        @Override
        public String toString() {
            return "Convite[id=" + id + ", status=" + status + "]";
        }
    }

    record Evento(UUID id, String tipo, String detalhe, OffsetDateTime em, String usuario) {
    }

    /**
     * @param assinaturaStatus status da assinatura do Tenant (TRIALING, ACTIVE...)
     * @param pagante          assinatura ativa vinculada ao gateway de pagamento (convertido)
     */
    record Uso(OffsetDateTime ultimoAcesso, int acessos, long eventosProduto, long exportacoesCriadas, long usosIa,
            long paginasOcr, String assinaturaStatus, OffsetDateTime trialFim, boolean pagante) {
    }
}
