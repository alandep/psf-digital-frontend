package com.eip.modules.compliance.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.compliance.application.LicencaApplicationService.ItemLicenca;
import com.eip.modules.compliance.application.LicencaApplicationService.Kpis;
import com.eip.modules.compliance.application.LicencaFiltroMotor.Filtro;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Linha;
import com.eip.modules.compliance.domain.port.out.LicencaPdfPort;
import com.eip.modules.compliance.domain.port.out.LicencaPdfPort.RestricaoLinha;
import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort.Restricao;
import com.eip.modules.compliance.domain.port.out.TenantNomePort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Exportacao PDF de licencas (requisitos 19.1 a 19.5): Tenant, data e hora, filtros, KPIs, painel de restricoes e a
 * lista completa do conjunto filtrado, em pt-BR. Registra a exportacao (usuario, Tenant e filtros) no log de auditoria.
 */
@Service
public class LicencaRelatorioService {

    private static final Logger LOG = LoggerFactory.getLogger(LicencaRelatorioService.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DATA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final LicencaApplicationService licencas;
    private final RestricoesService restricoes;
    private final LicencaPdfPort pdf;
    private final TenantNomePort tenants;
    private final AuditEventPublisherPort auditoria;
    private final Clock clock;

    @Autowired
    public LicencaRelatorioService(LicencaApplicationService licencas, RestricoesService restricoes,
            LicencaPdfPort pdf, TenantNomePort tenants, AuditEventPublisherPort auditoria) {
        this(licencas, restricoes, pdf, tenants, auditoria, Clock.system(FUSO));
    }

    public LicencaRelatorioService(LicencaApplicationService licencas, RestricoesService restricoes,
            LicencaPdfPort pdf, TenantNomePort tenants, AuditEventPublisherPort auditoria, Clock clock) {
        this.licencas = licencas;
        this.restricoes = restricoes;
        this.pdf = pdf;
        this.tenants = tenants;
        this.auditoria = auditoria;
        this.clock = clock;
    }

    @Transactional
    public byte[] pdf(Filtro filtro) {
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        List<ItemLicenca> itens = licencas.listarTodos(filtro);
        Kpis k = licencas.kpis(filtro);
        List<String> kpis = List.of(
                "Licen\u00e7as ativas: " + k.licencas().ativas(),
                "Vencidas: " + k.licencas().vencidas(),
                "Vencendo em 30 dias: " + k.licencas().vencendo30Dias(),
                "N\u00e3o conformidades: " + k.licencas().naoConformidades(),
                "Exporta\u00e7\u00f5es bloqueadas: " + k.exportacoesBloqueadas(),
                "Score m\u00e9dio de compliance: " + (k.licencas().scoreComplianceMedio().semDados() ? "Sem dados"
                        : numero(k.licencas().scoreComplianceMedio().valor())));
        List<RestricaoLinha> rs = new ArrayList<>();
        for (Restricao r : restricoes.vigentes()) {
            rs.add(new RestricaoLinha(r.severidade(), r.tipo(), r.paisCodigo(), r.produtoNome(), r.descricao(),
                    data(r.inicio()), data(r.fim())));
        }
        List<LicencaPdfPort.Linha> linhas = new ArrayList<>();
        for (ItemLicenca i : itens) {
            Linha l = i.linha();
            linhas.add(new LicencaPdfPort.Linha(l.numero(), l.numeroOficial(), l.tipo(), l.empresaNome(),
                    l.produtoNome(), l.orgaoSigla(), l.paisDestino(), i.efetivo().name(), data(l.validade()),
                    i.score() == null ? "Sem dados" : String.valueOf(i.score()),
                    i.risco() == null ? "Sem dados" : i.risco().name()));
        }
        String filtros = descrever(filtro);
        LOG.info("licenca.export action=LICENCA_EXPORT_PDF tenant={} user={} total={} filtros=[{}]", org,
                ctx.userId(), itens.size(), filtros);
        auditoria.publicar(org, ctx.userId(), "LICENCA_EXPORT_PDF", "LICENCA", filtros);
        return pdf.relatorio(tenants.nome(org), DATA_HORA.format(OffsetDateTime.now(clock)), filtros, kpis, rs,
                itens.size(), linhas);
    }

    /** Descricao legivel dos filtros; "Nenhum" quando vazio. */
    static String descrever(Filtro f) {
        List<String> p = new ArrayList<>();
        if (f.q() != null && !f.q().isBlank()) {
            p.add("busca=" + f.q().trim());
        }
        if (f.tipo() != null && !f.tipo().isBlank()) {
            p.add("tipo=" + f.tipo().trim());
        }
        if (f.status() != null) {
            p.add("status=" + f.status().name());
        }
        if (f.orgaoId() != null) {
            p.add("\u00f3rg\u00e3o=" + f.orgaoId());
        }
        if (f.pais() != null && !f.pais().isBlank()) {
            p.add("pa\u00eds=" + f.pais().trim());
        }
        if (f.risco() != null) {
            p.add("risco=" + f.risco().name());
        }
        if (f.validadeInicio() != null) {
            p.add("validade de=" + data(f.validadeInicio()));
        }
        if (f.validadeFim() != null) {
            p.add("validade at\u00e9=" + data(f.validadeFim()));
        }
        return p.isEmpty() ? "Nenhum" : String.join("; ", p);
    }

    private static String data(LocalDate d) {
        return d == null ? "" : DATA.format(d);
    }

    private static String numero(BigDecimal v) {
        return String.format(new Locale("pt", "BR"), "%.1f", v);
    }
}
