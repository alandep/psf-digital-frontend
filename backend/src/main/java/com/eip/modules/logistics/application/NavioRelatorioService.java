package com.eip.modules.logistics.application;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.logistics.application.NavioApplicationService.Filtro;
import com.eip.modules.logistics.application.NavioApplicationService.NavioAvaliado;
import com.eip.modules.logistics.domain.port.out.EmbarqueOrganizacaoPort;
import com.eip.modules.logistics.domain.port.out.NavioPdfPort;
import com.eip.modules.logistics.domain.port.out.NavioPdfPort.Linha;
import com.eip.modules.logistics.domain.port.out.NavioPort.NavioLinha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Exportacao CSV/PDF da lista de navios: mesmos filtros da lista, sem paginacao, e registro da exportacao (usuario
 * autenticado, Tenant e filtros) na trilha de auditoria.
 */
@Service
@RequiredArgsConstructor
public class NavioRelatorioService {

    private static final Logger LOG = LoggerFactory.getLogger(NavioRelatorioService.class);
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final NavioApplicationService navios;
    private final NavioPdfPort pdf;
    private final EmbarqueOrganizacaoPort organizacao;
    private final AuditEventPublisherPort auditoria;

    @Transactional
    public byte[] csv(Filtro filtro) {
        List<NavioAvaliado> linhas = navios.listarTodos(filtro);
        registrar("NAVIO_EXPORT_CSV", filtro, linhas.size());
        return NavioCsv.render(linhas);
    }

    @Transactional
    public byte[] pdf(Filtro filtro) {
        List<NavioAvaliado> itens = navios.listarTodos(filtro);
        OrganizationContext ctx = OrganizationContextHolder.current();
        registrar("NAVIO_EXPORT_PDF", filtro, itens.size());
        List<Linha> linhas = new ArrayList<>();
        for (NavioAvaliado a : itens) {
            NavioLinha n = a.navio();
            linhas.add(new Linha(n.name(), n.imo(), n.flagName(), n.tipo() == null ? "" : n.tipo().name(),
                    n.capacidade() == null ? "" : EmbarqueCsv.number(n.capacidade(), 2)
                            + (n.unidade() == null ? "" : " " + n.unidade().name()),
                    n.operadorNome(), a.localizacao(), a.eta() == null ? "" : D.format(a.eta()),
                    a.status().name(), String.valueOf(a.diasAtraso())));
        }
        String tenant = organizacao.nome(ctx.organizationId().value());
        return pdf.relatorio(tenant, DT.format(OffsetDateTime.now(ZONE)), descrever(filtro), itens.size(), linhas);
    }

    private void registrar(String acao, Filtro filtro, long total) {
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        String filtros = descrever(filtro);
        LOG.info("navio.export action={} tenant={} user={} total={} filtros=[{}]", acao, org, ctx.userId(), total,
                filtros);
        auditoria.publicar(org, ctx.userId(), acao, "NAVIO", filtros);
    }

    /** Descricao legivel dos filtros aplicados; "Nenhum" quando vazio. */
    static String descrever(Filtro f) {
        List<String> p = new ArrayList<>();
        if (f != null) {
            if (f.q() != null && !f.q().isBlank()) {
                p.add("q=" + f.q().trim());
            }
            if (f.tipo() != null) {
                p.add("tipo=" + f.tipo().name());
            }
            if (f.status() != null) {
                p.add("status=" + f.status().name());
            }
            if (f.bandeira() != null && !f.bandeira().isBlank()) {
                p.add("bandeira=" + f.bandeira().trim());
            }
        }
        return p.isEmpty() ? "Nenhum" : String.join(", ", p);
    }
}
