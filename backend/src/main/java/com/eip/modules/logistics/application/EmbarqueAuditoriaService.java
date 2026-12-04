package com.eip.modules.logistics.application;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Pagina;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueUsuarioPort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

/**
 * Auditoria do embarque: lista paginada do historico de alteracoes (mais recentes primeiro) com o nome real
 * do usuario, e exportacao CSV registrada no log de auditoria.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueAuditoriaService {

    public static final int TAMANHO_PADRAO = 50;
    public static final int TAMANHO_MAXIMO = 200;
    private static final int TAMANHO_EXPORTACAO = 500;

    private static final Logger LOG = LoggerFactory.getLogger(EmbarqueAuditoriaService.class);
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");
    private static final String[] HEAD = {"Data/hora", "Usuário", "Ação", "Campos alterados"};

    private final HistoricoAlteracoesService historico;
    private final EmbarqueConsultaPort consulta;
    private final EmbarqueUsuarioPort usuarios;
    private final AuditEventPublisherPort auditoria;
    private final ObjectMapper mapper;

    /** Registro do historico; {@code userName} e null quando o usuario nao consta no cadastro. */
    public record Item(UUID id, UUID userId, String userName, String action, Map<String, Object> changedFields,
            OffsetDateTime createdAt) {
    }

    public record PaginaAuditoria(List<Item> items, long total, int page, int size) {
    }

    @Transactional(readOnly = true)
    public PaginaAuditoria listar(UUID embarqueId, Integer page, Integer size) {
        exigirEmbarque(embarqueId);
        int pagina = page == null ? 0 : Math.max(0, page);
        int tamanho = size == null || size < 1 ? TAMANHO_PADRAO : Math.min(size, TAMANHO_MAXIMO);
        Pagina p = historico.listar(Tipo.EMBARQUE, embarqueId, pagina, tamanho);
        return new PaginaAuditoria(itens(p.items()), p.total(), p.page(), p.size());
    }

    /** CSV de todo o historico do embarque (mais recentes primeiro); registra a exportacao. */
    @Transactional
    public byte[] csv(UUID embarqueId) {
        exigirEmbarque(embarqueId);
        List<HistoricoAlteracao> todos = new ArrayList<>();
        int pagina = 0;
        while (true) {
            Pagina p = historico.listar(Tipo.EMBARQUE, embarqueId, pagina, TAMANHO_EXPORTACAO);
            todos.addAll(p.items());
            if (p.items().isEmpty() || todos.size() >= p.total()) {
                break;
            }
            pagina++;
        }
        List<Item> itens = itens(todos);

        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        LOG.info("embarque.export action=EMBARQUE_EXPORT_AUDITORIA_CSV tenant={} user={} embarque={} total={}", org,
                ctx.userId(), embarqueId, itens.size());
        auditoria.publicar(org, ctx.userId(), "EMBARQUE_EXPORT_AUDITORIA_CSV", "EMBARQUE", embarqueId.toString());
        return render(itens);
    }

    byte[] render(List<Item> itens) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", HEAD)).append("\r\n");
        for (Item i : itens) {
            String[] cols = {i.createdAt() == null ? "" : DT.format(i.createdAt().atZoneSameInstant(ZONE)),
                EmbarqueCsv.text(i.userName()), EmbarqueCsv.text(i.action()),
                EmbarqueCsv.text(json(i.changedFields()))};
            sb.append(String.join(";", cols)).append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private List<Item> itens(List<HistoricoAlteracao> registros) {
        Map<UUID, String> nomes = usuarios.nomes(registros.stream().map(HistoricoAlteracao::userId)
                .filter(java.util.Objects::nonNull).distinct().toList());
        List<Item> out = new ArrayList<>();
        for (HistoricoAlteracao h : registros) {
            out.add(new Item(h.id(), h.userId(), h.userId() == null ? null : nomes.get(h.userId()), h.action(),
                    campos(h.changedFieldsJson()), h.createdAt()));
        }
        return out;
    }

    private Map<String, Object> campos(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return mapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String json(Map<String, Object> campos) {
        try {
            return mapper.writeValueAsString(campos == null ? Map.of() : campos);
        } catch (Exception e) {
            return "{}";
        }
    }

    private void exigirEmbarque(UUID id) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        if (consulta.porId(org, id).isEmpty()) {
            throw LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + id);
        }
    }
}
