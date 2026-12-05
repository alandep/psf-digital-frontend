package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.time.LocalDate;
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
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.ContainerApplicationService.Avaliado;
import com.eip.modules.logistics.application.ContainerApplicationService.Filtro;
import com.eip.modules.logistics.application.ContainerApplicationService.Resumo;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.ContainerPdfPort;
import com.eip.modules.logistics.domain.port.out.ContainerPdfPort.Linha;
import com.eip.modules.logistics.domain.port.out.EmbarqueOrganizacaoPort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Exportacao CSV e PDF da lista de containers (requisitos 8.1 a 8.3 e 8.6): mesmos filtros da lista, todas as
 * paginas, e registro da exportacao (usuario, Tenant e filtros) na trilha de auditoria.
 */
@Service
@RequiredArgsConstructor
public class ContainerRelatorioService {

    private static final Logger LOG = LoggerFactory.getLogger(ContainerRelatorioService.class);
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final ContainerApplicationService service;
    private final MotorIndicadoresService motor;
    private final ContainerPdfPort pdf;
    private final EmbarqueOrganizacaoPort organizacao;
    private final AuditEventPublisherPort auditoria;

    @Transactional
    public byte[] csv(Filtro filtro) {
        LocalDate hoje = LocalDate.now();
        List<Avaliado> itens = service.listarTodos(filtro);
        registrar("CONTAINER_EXPORT_CSV", filtro, itens.size());
        return ContainerCsv.render(itens, motor, hoje);
    }

    @Transactional
    public byte[] pdf(Filtro filtro) {
        LocalDate hoje = LocalDate.now();
        List<Avaliado> itens = service.listarTodos(filtro);
        // KPIs do conjunto exportado (mesmo conjunto filtrado, inclusive o status).
        Resumo resumo = ContainerApplicationService.resumoDe(itens, motor, hoje);
        OrganizationContext ctx = OrganizationContextHolder.current();
        registrar("CONTAINER_EXPORT_PDF", filtro, itens.size());
        List<Linha> linhas = new ArrayList<>();
        for (Avaliado a : itens) {
            ContainerLinha l = a.linha();
            BigDecimal custo = motor.calcularCustos(ContainerApplicationService.movimento(l), hoje).custoAcumulado();
            linhas.add(new Linha(l.numero(), l.tamanho(), l.tipoEquipamento(), l.status(),
                    a.localizacao().semDados() ? "" : a.localizacao().valor(), l.navioNome(), l.bookingNumber(),
                    String.valueOf(a.dias().freeRestantes()), a.risco() ? "Sim" : "N\u00e3o",
                    EmbarqueCsv.number(custo, 2)));
        }
        List<String> kpis = List.of(
                "Total ativos: " + resumo.kpis().totalAtivos(),
                "Risco de demurrage: " + resumo.kpis().riscoDemurrage(),
                "Custo de demurrage total (USD): " + EmbarqueCsv.number(resumo.kpis().custoDemurrageTotal(), 2),
                "Dwell time m\u00e9dio (dias): " + (resumo.kpis().dwellTimeMedio().semDados() ? "Sem dados"
                        : EmbarqueCsv.number(resumo.kpis().dwellTimeMedio().valor(), 1)));
        String tenant = organizacao.nome(ctx.organizationId().value());
        return pdf.relatorio(tenant, DT.format(OffsetDateTime.now(ZONE)), descrever(filtro), kpis, itens.size(),
                linhas);
    }

    private void registrar(String acao, Filtro filtro, long total) {
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        String filtros = descrever(filtro);
        LOG.info("container.export action={} tenant={} user={} total={} filtros=[{}]", acao, org, ctx.userId(), total,
                filtros);
        auditoria.publicar(org, ctx.userId(), acao, "CONTAINER", filtros);
    }

    /** Descricao legivel dos filtros aplicados; "Nenhum" quando vazio. */
    static String descrever(Filtro f) {
        List<String> p = new ArrayList<>();
        if (f.q() != null && !f.q().isBlank()) {
            p.add("busca=" + f.q().trim());
        }
        if (f.tamanho() != null) {
            p.add("tamanho=" + f.tamanho().code());
        }
        if (f.tipo() != null) {
            p.add("tipo=" + f.tipo().name());
        }
        if (f.navioId() != null) {
            p.add("navio=" + f.navioId());
        }
        if (f.status() != null) {
            p.add("status=" + f.status().name());
        }
        return p.isEmpty() ? "Nenhum" : String.join("; ", p);
    }
}
