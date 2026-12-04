package com.eip.modules.logistics.application;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.application.PortoApplicationService.Filtro;
import com.eip.modules.logistics.application.PortoApplicationService.Kpis;
import com.eip.modules.logistics.application.PortoApplicationService.Pagina;
import com.eip.modules.logistics.application.PortoApplicationService.PortoAvaliado;
import com.eip.modules.logistics.domain.port.out.EmbarqueOrganizacaoPort;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoPdfPort;
import com.eip.modules.logistics.domain.port.out.PortoPdfPort.Kpi;
import com.eip.modules.logistics.domain.port.out.PortoPdfPort.Linha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Exportacao PDF da lista de portos (docs/portos-contract.md): mesmos filtros da lista, sem
 * paginacao, KPIs do conjunto filtrado e registro da exportacao (usuario, Tenant e filtros) na
 * trilha de auditoria. Indicadores em Sem_Dados saem como "Sem dados".
 */
@Service
@RequiredArgsConstructor
public class PortoRelatorioService {

    static final String SEM_DADOS = "Sem dados";

    private static final Logger LOG = LoggerFactory.getLogger(PortoRelatorioService.class);
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final PortoApplicationService portos;
    private final PortoPdfPort pdf;
    private final EmbarqueOrganizacaoPort organizacao;
    private final AuditEventPublisherPort auditoria;

    @Transactional
    public byte[] pdf(Filtro filtro) {
        List<PortoAvaliado> todos = todos(filtro);
        Kpis kpis = portos.kpis(filtro);
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        String filtros = descrever(filtro);
        LOG.info("porto.export action=PORTO_EXPORT_PDF tenant={} user={} total={} filtros=[{}]", org, ctx.userId(),
                todos.size(), filtros);
        auditoria.publicar(org, ctx.userId(), "PORTO_EXPORT_PDF", "PORTO", filtros);
        return pdf.relatorio(organizacao.nome(org), DT.format(OffsetDateTime.now(ZONE)), filtros, kpis(kpis),
                linhas(todos));
    }

    /** Todas as paginas da lista (sem paginacao do ponto de vista do relatorio). */
    private List<PortoAvaliado> todos(Filtro filtro) {
        List<PortoAvaliado> out = new ArrayList<>();
        int page = 0;
        while (true) {
            Pagina p = portos.listar(filtro, page, PortoApplicationService.TAMANHO_MAXIMO);
            out.addAll(p.itens());
            if (p.itens().isEmpty() || out.size() >= p.total()) {
                return out;
            }
            page++;
        }
    }

    // ------------------------------------------------------------------ conteudo

    static List<Kpi> kpis(Kpis k) {
        return List.of(
                new Kpi("Total de portos", String.valueOf(k.totalPortos())),
                new Kpi("Portos operacionais", String.valueOf(k.portosOperacionais())),
                new Kpi("Portos congestionados", String.valueOf(k.portosCongestionados())),
                new Kpi("Score logístico médio", indicador(k.scoreLogisticoMedio())),
                new Kpi("Embarques ativos", String.valueOf(k.embarquesAtivos())));
    }

    static List<Linha> linhas(List<PortoAvaliado> itens) {
        List<Linha> out = new ArrayList<>();
        for (PortoAvaliado a : itens) {
            PortoLinha p = a.linha();
            out.add(new Linha(nvl(p.name()), nvl(p.unLocode()), nvl(p.country()), nvl(p.city()), nvl(p.portType()),
                    nvl(p.operator()), p.annualCapacity() == null ? "" : inteiro(p.annualCapacity()),
                    nvl(p.operationalStatus()), indicador(a.logisticsScore()), indicador(a.congestionLevel())));
        }
        return out;
    }

    /** Valor do indicador ou "Sem dados" quando Sem_Dados. */
    static <T> String indicador(Indicador<T> i) {
        if (i == null || i.semDados() || i.valor() == null) {
            return SEM_DADOS;
        }
        T v = i.valor();
        return v instanceof Enum<?> e ? e.name() : String.valueOf(v);
    }

    /** Descricao legivel dos filtros aplicados; "Nenhum" quando vazio. */
    static String descrever(Filtro f) {
        List<String> p = new ArrayList<>();
        add(p, "q", f.q());
        add(p, "country", f.country());
        add(p, "portType", f.portType());
        add(p, "operationalStatus", f.operationalStatus());
        if (f.congestionLevel() != null) {
            p.add("congestionLevel=" + f.congestionLevel().name());
        }
        return p.isEmpty() ? "Nenhum" : String.join(", ", p);
    }

    private static void add(List<String> p, String nome, String valor) {
        if (valor != null && !valor.isBlank()) {
            p.add(nome + "=" + valor.trim());
        }
    }

    private static String inteiro(long v) {
        return new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.forLanguageTag("pt-BR")))
                .format(v);
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
