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
import com.eip.modules.logistics.application.EmbarqueQueryService.Filtro;
import com.eip.modules.logistics.application.EmbarqueQueryService.ItemLista;
import com.eip.modules.logistics.application.EmbarqueQueryService.Resultado;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueOrganizacaoPort;
import com.eip.modules.logistics.domain.port.out.EmbarquePdfPort;
import com.eip.modules.logistics.domain.port.out.EmbarquePdfPort.Linha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Exportacao CSV/PDF da lista de embarques: mesmos filtros da lista, sem paginacao, e registro
 * da exportacao (usuario autenticado, Tenant e filtros) na trilha de auditoria.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueRelatorioService {

    private static final Logger LOG = LoggerFactory.getLogger(EmbarqueRelatorioService.class);
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final EmbarqueQueryService query;
    private final EmbarquePdfPort pdf;
    private final EmbarqueOrganizacaoPort organizacao;
    private final AuditEventPublisherPort auditoria;

    @Transactional
    public byte[] csv(Filtro filtro) {
        Resultado r = query.listarTodos(filtro);
        registrar("EMBARQUE_EXPORT_CSV", filtro, r.totalElements());
        return EmbarqueCsv.render(r.itens());
    }

    @Transactional
    public byte[] pdf(Filtro filtro) {
        Resultado r = query.listarTodos(filtro);
        OrganizationContext ctx = OrganizationContextHolder.current();
        registrar("EMBARQUE_EXPORT_PDF", filtro, r.totalElements());
        List<Linha> linhas = new ArrayList<>();
        for (ItemLista i : r.itens()) {
            EmbarqueLinha l = i.linha();
            linhas.add(new Linha(l.shipmentNumber(), l.status() == null ? "" : l.status().name(),
                    i.avaliado().tracking() == null ? "" : i.avaliado().tracking().label(), l.exporterName(),
                    l.commodity(), EmbarqueCsv.number(l.quantity(), 3) + (l.unit() == null ? "" : " " + l.unit()),
                    l.portoOrigemNome(), l.portoDestinoNome(), data(l.etd()), data(l.eta()),
                    String.valueOf(i.avaliado().diasAtraso())));
        }
        String tenant = organizacao.nome(ctx.organizationId().value());
        return pdf.relatorio(tenant, DT.format(OffsetDateTime.now(ZONE)), descrever(filtro),
                (int) r.totalElements(), linhas);
    }

    private void registrar(String acao, Filtro filtro, long total) {
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        String filtros = descrever(filtro);
        LOG.info("embarque.export action={} tenant={} user={} total={} filtros=[{}]", acao, org, ctx.userId(), total,
                filtros);
        auditoria.publicar(org, ctx.userId(), acao, "EMBARQUE", filtros);
    }

    /** Descricao legivel dos filtros aplicados; "Nenhum" quando vazio. */
    static String descrever(Filtro f) {
        List<String> p = new ArrayList<>();
        if (f.shipmentStatus() != null) {
            p.add("shipmentStatus=" + f.shipmentStatus().name());
        }
        if (f.trackingStatus() != null) {
            p.add("trackingStatus=" + f.trackingStatus().label());
        }
        if (f.exportadorId() != null) {
            p.add("exportador=" + f.exportadorId());
        }
        if (f.commodityId() != null) {
            p.add("commodity=" + f.commodityId());
        }
        if (f.portoOrigemId() != null) {
            p.add("portoOrigem=" + f.portoOrigemId());
        }
        if (f.portoDestinoId() != null) {
            p.add("portoDestino=" + f.portoDestinoId());
        }
        if (f.dataInicio() != null) {
            p.add("dataInicio=" + D.format(f.dataInicio()));
        }
        if (f.dataFim() != null) {
            p.add("dataFim=" + D.format(f.dataFim()));
        }
        return p.isEmpty() ? "Nenhum" : String.join(", ", p);
    }

    private static String data(java.time.LocalDate d) {
        return d == null ? "" : D.format(d);
    }
}
