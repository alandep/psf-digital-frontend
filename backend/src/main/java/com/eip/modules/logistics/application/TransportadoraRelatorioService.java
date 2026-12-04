package com.eip.modules.logistics.application;

import java.math.BigDecimal;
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
import com.eip.modules.logistics.application.TransportadoraApplicationService.Filtro;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Kpis;
import com.eip.modules.logistics.application.TransportadoraApplicationService.Pagina;
import com.eip.modules.logistics.application.TransportadoraApplicationService.TransportadoraAvaliada;
import com.eip.modules.logistics.domain.port.out.EmbarqueOrganizacaoPort;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.TransportadoraLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraPdfPort;
import com.eip.modules.logistics.domain.port.out.TransportadoraPdfPort.Kpi;
import com.eip.modules.logistics.domain.port.out.TransportadoraPdfPort.Linha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Exportacao PDF da lista de transportadoras (docs/transportadoras-contract.md): mesmos filtros da
 * lista, sem paginacao, KPIs do conjunto filtrado e registro da exportacao (usuario, Tenant e
 * filtros) na trilha de auditoria. Indicadores em Sem_Dados saem como "Sem dados".
 */
@Service
@RequiredArgsConstructor
public class TransportadoraRelatorioService {

    static final String SEM_DADOS = "Sem dados";

    private static final Logger LOG = LoggerFactory.getLogger(TransportadoraRelatorioService.class);
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    private final TransportadoraApplicationService transportadoras;
    private final TransportadoraPdfPort pdf;
    private final EmbarqueOrganizacaoPort organizacao;
    private final AuditEventPublisherPort auditoria;

    @Transactional
    public byte[] pdf(Filtro filtro) {
        List<TransportadoraAvaliada> todas = todas(filtro);
        Kpis kpis = transportadoras.kpis(filtro);
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        String filtros = descrever(filtro);
        LOG.info("transportadora.export action=TRANSPORTADORA_EXPORT_PDF tenant={} user={} total={} filtros=[{}]",
                org, ctx.userId(), todas.size(), filtros);
        auditoria.publicar(org, ctx.userId(), "TRANSPORTADORA_EXPORT_PDF", "TRANSPORTADORA", filtros);
        return pdf.relatorio(organizacao.nome(org), DT.format(OffsetDateTime.now(ZONE)), filtros, kpis(kpis),
                linhas(todas));
    }

    /** Todas as paginas da lista (sem paginacao do ponto de vista do relatorio). */
    private List<TransportadoraAvaliada> todas(Filtro filtro) {
        List<TransportadoraAvaliada> out = new ArrayList<>();
        int page = 0;
        while (true) {
            Pagina p = transportadoras.listar(filtro, page, TransportadoraApplicationService.TAMANHO_MAXIMO);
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
                new Kpi("Total de transportadoras", String.valueOf(k.totalTransportadoras())),
                new Kpi("Transportadoras ativas", String.valueOf(k.ativas())),
                new Kpi("Transportadoras com entregas", String.valueOf(k.transportadorasComEntregas())),
                new Kpi("Score médio", indicador(k.scoreMedio())),
                new Kpi("SLA médio", percentual(k.slaMedio())),
                new Kpi("Custo médio por tonelada (BRL)", decimal(k.custoMedioPorTonelada())));
    }

    static List<Linha> linhas(List<TransportadoraAvaliada> itens) {
        List<Linha> out = new ArrayList<>();
        for (TransportadoraAvaliada a : itens) {
            TransportadoraLinha t = a.linha();
            out.add(new Linha(nvl(t.razaoSocial()), nvl(t.nomeFantasia()), cnpj(t.cnpj()), nvl(t.modalPrincipal()),
                    localizacao(t), nvl(t.status()), indicador(a.score()), percentual(a.sla()),
                    decimal(a.custoPorTonelada()), String.valueOf(a.totalEntregas())));
        }
        return out;
    }

    /** Valor do indicador ou "Sem dados" quando Sem_Dados. */
    static <T> String indicador(Indicador<T> i) {
        return semValor(i) ? SEM_DADOS : String.valueOf(i.valor());
    }

    static String percentual(Indicador<BigDecimal> i) {
        return semValor(i) ? SEM_DADOS : formato("#,##0.0").format(i.valor()) + "%";
    }

    static String decimal(Indicador<BigDecimal> i) {
        return semValor(i) ? SEM_DADOS : formato("#,##0.00").format(i.valor());
    }

    /** CNPJ de 14 digitos no formato 00.000.000/0000-00; outros valores ficam como estao. */
    static String cnpj(String v) {
        if (v == null) {
            return "";
        }
        if (!v.matches("\\d{14}")) {
            return v;
        }
        return v.substring(0, 2) + "." + v.substring(2, 5) + "." + v.substring(5, 8) + "/" + v.substring(8, 12)
                + "-" + v.substring(12);
    }

    /** Descricao legivel dos filtros aplicados; "Nenhum" quando vazio. */
    static String descrever(Filtro f) {
        List<String> p = new ArrayList<>();
        add(p, "q", f.q());
        add(p, "modalPrincipal", f.modalPrincipal());
        add(p, "status", f.status());
        add(p, "state", f.state());
        if (f.minScore() != null) {
            p.add("minScore=" + f.minScore());
        }
        if (f.maxCostPerTon() != null) {
            p.add("maxCostPerTon=" + f.maxCostPerTon().toPlainString());
        }
        return p.isEmpty() ? "Nenhum" : String.join(", ", p);
    }

    private static void add(List<String> p, String nome, String valor) {
        if (valor != null && !valor.isBlank()) {
            p.add(nome + "=" + valor.trim());
        }
    }

    private static boolean semValor(Indicador<?> i) {
        return i == null || i.semDados() || i.valor() == null;
    }

    private static DecimalFormat formato(String pattern) {
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(PT_BR));
    }

    private static String localizacao(TransportadoraLinha t) {
        List<String> partes = new ArrayList<>();
        for (String s : new String[] {t.city(), t.state(), t.country()}) {
            if (s != null && !s.isBlank()) {
                partes.add(s.trim());
            }
        }
        return String.join(" / ", partes);
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
