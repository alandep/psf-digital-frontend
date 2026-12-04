package com.eip.modules.logistics.application;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Pagina;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.port.out.HistoricoAlteracoesRepository;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

/**
 * Registra o historico de alteracoes de embarques, portos e transportadoras.
 * O usuario e sempre o da identidade autenticada (nunca recebido do corpo da
 * requisicao) e cada registro e publicado em {@code compliance.AuditEvent} pela
 * porta publica do modulo compliance, na mesma transacao.
 */
@Service
@RequiredArgsConstructor
public class HistoricoAlteracoesService {

    private final HistoricoAlteracoesRepository repo;
    private final AuditEventPublisherPort auditoria;
    private final ObjectMapper mapper;

    /**
     * Grava um registro append-only e o publica na trilha de auditoria.
     *
     * @param changedFields campos alterados (nome do campo para valor/diff); {@code null} equivale a vazio
     */
    @Transactional
    public HistoricoAlteracao registrar(Tipo tipo, UUID entityId, String action, Map<String, Object> changedFields) {
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        UUID userId = ctx.userId();
        HistoricoAlteracao registro = new HistoricoAlteracao(UUID.randomUUID(), org, tipo, entityId, userId,
                action, toJson(changedFields), OffsetDateTime.now());
        repo.inserir(registro);
        auditoria.publicar(org, userId, tipo.name() + "_" + action, tipo.name(), entityId.toString());
        return registro;
    }

    @Transactional(readOnly = true)
    public Pagina listar(Tipo tipo, UUID entityId, int page, int size) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        return repo.listar(org, tipo, entityId, page, size);
    }

    private String toJson(Map<String, Object> changedFields) {
        try {
            return mapper.writeValueAsString(changedFields == null ? Map.of() : changedFields);
        } catch (JsonProcessingException e) {
            throw new BusinessRuleException("Campos alterados invalidos para o historico");
        }
    }
}
