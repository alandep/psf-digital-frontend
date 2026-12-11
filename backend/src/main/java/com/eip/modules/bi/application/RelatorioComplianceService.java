package com.eip.modules.bi.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.bi.domain.port.out.RelatoriosOperacionaisPort;
import com.eip.modules.bi.domain.port.out.RelatoriosOperacionaisPort.Conformidade;
import com.eip.modules.compliance.api.LicencaIndicadoresPort;
import com.eip.modules.compliance.api.RegulamentacaoIndicadoresPort;
import com.eip.modules.compliance.api.SancoesIndicadoresPort;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;

/**
 * Relatorio de Compliance (docs/relatorios-operacionais-contract.md): checklist de requisitos avaliado sobre os dados
 * reais do Tenant (exportacoes, DU-E, invoices, certificados, licencas, regulamentacoes, sancoes, screenings,
 * recebimentos e certificacoes ESG). Nada e digitado: sem dados, o requisito fica NAO_AVALIADO.
 */
@Service
public class RelatorioComplianceService {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final RelatoriosOperacionaisPort port;
    private final LicencaIndicadoresPort licencas;
    private final RegulamentacaoIndicadoresPort regulamentacoes;
    private final SancoesIndicadoresPort sancoes;
    private final Clock clock;

    @Autowired
    public RelatorioComplianceService(RelatoriosOperacionaisPort port, LicencaIndicadoresPort licencas,
            RegulamentacaoIndicadoresPort regulamentacoes, SancoesIndicadoresPort sancoes) {
        this(port, licencas, regulamentacoes, sancoes, Clock.system(FUSO));
    }

    RelatorioComplianceService(RelatoriosOperacionaisPort port, LicencaIndicadoresPort licencas,
            RegulamentacaoIndicadoresPort regulamentacoes, SancoesIndicadoresPort sancoes, Clock clock) {
        this.port = port;
        this.licencas = licencas;
        this.regulamentacoes = regulamentacoes;
        this.sancoes = sancoes;
        this.clock = clock;
    }

    public enum Status { CONFORME, PARCIAL, NAO_CONFORME, NAO_AVALIADO }

    public record Requisito(String codigo, String area, String requisito, String baseLegal, Status status, Integer conformidadePct,
            Integer risco, String detalhe, long acoesPendentes, LocalDate prazo, Instant avaliadoEm, String rota) {
    }

    public record Area(String area, long conformes, long parciais, long naoConformes, long naoAvaliados, Integer pct) {
    }

    public record Resumo(long total, long conformes, long parciais, long naoConformes, long naoAvaliados, Integer scoreGeral,
            long riscosCriticos, long acoesPendentes, List<Area> porArea) {
    }

    @Transactional(readOnly = true)
    public List<Requisito> requisitos(String area, String status, String q) {
        String nq = Campos.norm(q);
        return avaliar().stream()
                .filter(r -> Campos.vazio(area) || area.equals(r.area()))
                .filter(r -> Campos.vazio(status) || status.equals(r.status().name()))
                .filter(r -> nq.isEmpty() || Campos.norm(r.requisito()).contains(nq) || Campos.norm(r.baseLegal()).contains(nq)
                        || Campos.norm(r.detalhe()).contains(nq))
                .toList();
    }

    @Transactional(readOnly = true)
    public Resumo resumo() {
        List<Requisito> l = avaliar();
        Map<String, List<Requisito>> por = new LinkedHashMap<>();
        l.forEach(r -> por.computeIfAbsent(r.area(), k -> new ArrayList<>()).add(r));
        List<Area> areas = new ArrayList<>();
        por.forEach((a, rs) -> areas.add(new Area(a, conta(rs, Status.CONFORME), conta(rs, Status.PARCIAL), conta(rs, Status.NAO_CONFORME),
                conta(rs, Status.NAO_AVALIADO), media(rs))));
        return new Resumo(l.size(), conta(l, Status.CONFORME), conta(l, Status.PARCIAL), conta(l, Status.NAO_CONFORME),
                conta(l, Status.NAO_AVALIADO), media(l),
                l.stream().filter(r -> r.status() == Status.NAO_CONFORME && r.risco() != null && r.risco() >= 70).count(),
                l.stream().mapToLong(Requisito::acoesPendentes).sum(), areas);
    }

    List<Requisito> avaliar() {
        LocalDate hoje = LocalDate.now(clock);
        Instant agora = Instant.now(clock);
        Conformidade c = port.conformidade(OrganizationContextHolder.current().organizationId().value(), hoje);
        List<Requisito> r = new ArrayList<>();
        // ADUANEIRO
        r.add(new Requisito("SISCOMEX_CREDENCIAL", "ADUANEIRO", "Credencial do Portal \u00danico Siscomex configurada",
                "IN RFB 1.702/2017 (DU-E)", c.credencialSiscomex() ? Status.CONFORME : Status.NAO_CONFORME,
                c.credencialSiscomex() ? 100 : 0, c.credencialSiscomex() ? 0 : 60,
                c.credencialSiscomex() ? "Credencial cadastrada" : "Sem credencial: consultas de DU-E e LPCO indispon\u00edveis",
                c.credencialSiscomex() ? 0 : 1, null, agora, "/home-logged/integracoes/siscomex"));
        r.add(cobertura("DUE_EMBARCADAS", "ADUANEIRO", "DU-E registrada nas exporta\u00e7\u00f5es embarcadas", "IN RFB 1.702/2017",
                c.embarcadasComDue(), c.exportacoesEmbarcadas(), "exporta\u00e7\u00f5es embarcadas com DU-E", 90, agora,
                "/home-logged/documentos/due"));
        // FISCAL
        r.add(cobertura("INVOICE_CONFIRMADAS", "FISCAL", "Commercial Invoice nas exporta\u00e7\u00f5es confirmadas",
                "Regulamento Aduaneiro (Decreto 6.759/2009)", c.confirmadasComInvoice(), c.exportacoesConfirmadas(),
                "exporta\u00e7\u00f5es confirmadas com invoice", 50, agora, "/home-logged/documentos/invoice"));
        // SANITARIO
        long certTotal = c.certificadosValidos() + c.certificadosVencidos();
        Status certSt = certTotal == 0 ? Status.NAO_AVALIADO : c.certificadosVencidos() > 0 ? Status.NAO_CONFORME
                : c.certificadosVencendo() > 0 ? Status.PARCIAL : Status.CONFORME;
        Integer certPct = certTotal == 0 ? null : (int) Math.round(100.0 * c.certificadosValidos() / certTotal);
        r.add(new Requisito("CERTIFICADOS_VIGENTES", "SANITARIO", "Certificados de exporta\u00e7\u00e3o vigentes (fitossanit\u00e1rio, origem, sanit\u00e1rio)",
                "Exig\u00eancias do pa\u00eds importador / MAPA", certSt, certPct, certPct == null ? null : 100 - certPct,
                certTotal == 0 ? "Nenhum certificado cadastrado" : c.certificadosValidos() + " vigente(s), " + c.certificadosVencidos()
                        + " vencido(s), " + c.certificadosVencendo() + " vencendo em 30 dias",
                c.certificadosVencidos() + c.certificadosVencendo(), c.proximoVencimentoCertificado(), agora,
                "/home-logged/documentos/certificados"));
        // LICENCAS
        LicencaIndicadoresPort.Indicadores li = seguro(licencas::indicadores);
        if (li == null || li.total() == 0) {
            r.add(naoAvaliado("LICENCAS_VIGENTES", "LICENCAS", "Licen\u00e7as regulat\u00f3rias (LPCO) vigentes",
                    "Tratamento administrativo \u2014 Portal \u00danico", "Nenhuma licen\u00e7a cadastrada", agora,
                    "/home-logged/compliance/licencas"));
        } else {
            int pct = (int) Math.round(100.0 * (li.total() - li.vencidas()) / li.total());
            r.add(new Requisito("LICENCAS_VIGENTES", "LICENCAS", "Licen\u00e7as regulat\u00f3rias (LPCO) vigentes",
                    "Tratamento administrativo \u2014 Portal \u00danico", li.vencidas() > 0 ? Status.NAO_CONFORME
                            : li.vencendo30Dias() > 0 ? Status.PARCIAL : Status.CONFORME, pct, 100 - pct,
                    li.ativas() + " ativa(s), " + li.vencidas() + " vencida(s), " + li.vencendo30Dias() + " vencendo em 30 dias",
                    li.vencidas() + li.vencendo30Dias(), null, agora, "/home-logged/compliance/licencas"));
            r.add(new Requisito("LICENCAS_NC", "LICENCAS", "N\u00e3o conformidades de licen\u00e7as tratadas",
                    "Tratamento administrativo \u2014 Portal \u00danico", li.naoConformidades() == 0 ? Status.CONFORME : Status.NAO_CONFORME,
                    li.naoConformidades() == 0 ? 100 : 0, li.naoConformidades() == 0 ? 0 : 70,
                    li.naoConformidades() + " n\u00e3o conformidade(s) aberta(s)", li.naoConformidades(), null, agora,
                    "/home-logged/compliance/licencas"));
        }
        // REGULATORIO
        RegulamentacaoIndicadoresPort.Indicadores re = seguro(regulamentacoes::indicadores);
        if (re == null || re.regulamentacoesAtivas() == 0) {
            r.add(naoAvaliado("REGULAMENTACOES", "REGULATORIO", "Regulamenta\u00e7\u00f5es dos pa\u00edses de destino acompanhadas",
                    "Normas dos pa\u00edses importadores", "Nenhuma regulamenta\u00e7\u00e3o cadastrada", agora,
                    "/home-logged/compliance/regulamentacoes"));
        } else {
            Status st = re.riscosCriticos() > 0 || re.naoConformidades() > 0 ? Status.NAO_CONFORME
                    : re.obrigacoesProxVencimento() > 0 ? Status.PARCIAL : Status.CONFORME;
            int pct = st == Status.CONFORME ? 100 : st == Status.PARCIAL ? 70 : 30;
            r.add(new Requisito("REGULAMENTACOES", "REGULATORIO", "Regulamenta\u00e7\u00f5es dos pa\u00edses de destino sem n\u00e3o conformidade",
                    "Normas dos pa\u00edses importadores", st, pct, re.riscosCriticos() > 0 ? 85 : 100 - pct,
                    re.regulamentacoesAtivas() + " ativa(s), " + re.naoConformidades() + " n\u00e3o conformidade(s), " + re.riscosCriticos()
                            + " risco(s) cr\u00edtico(s), " + re.obrigacoesProxVencimento() + " obriga\u00e7\u00e3o(\u00f5es) a vencer",
                    re.naoConformidades() + re.obrigacoesProxVencimento(), null, agora, "/home-logged/compliance/regulamentacoes"));
        }
        // SANCOES / DUE DILIGENCE
        r.add(cobertura("DUE_DILIGENCE", "SANCOES", "Clientes ativos com due diligence (screening)",
                "Boas pr\u00e1ticas de compliance (listas ONU, OFAC, UE)", c.clientesComScreening(), c.clientesAtivos(),
                "clientes ativos com screening", 60, agora, "/home-logged/compliance/due-diligence"));
        SancoesIndicadoresPort.Indicadores sa = seguro(sancoes::indicadores);
        if (sa == null || sa.listasAtivas() == 0) {
            r.add(naoAvaliado("SANCOES_MATCH", "SANCOES", "Verifica\u00e7\u00e3o de san\u00e7\u00f5es atualizada e sem match confirmado",
                    "Listas de san\u00e7\u00f5es ONU, OFAC e UE", "Nenhuma lista de san\u00e7\u00f5es ativa", agora, "/home-logged/compliance/sancoes"));
        } else {
            boolean recente = sa.ultimaVerificacao() != null && sa.ultimaVerificacao().isAfter(OffsetDateTime.now(clock).minusDays(30));
            Status st = sa.entidadesMatchConfirmado() > 0 ? Status.NAO_CONFORME : !recente || sa.matchesEncontrados() > 0
                    ? Status.PARCIAL : Status.CONFORME;
            r.add(new Requisito("SANCOES_MATCH", "SANCOES", "Verifica\u00e7\u00e3o de san\u00e7\u00f5es atualizada e sem match confirmado",
                    "Listas de san\u00e7\u00f5es ONU, OFAC e UE", st, st == Status.CONFORME ? 100 : st == Status.PARCIAL ? 60 : 0,
                    st == Status.NAO_CONFORME ? 95 : st == Status.PARCIAL ? 40 : 0,
                    sa.entidadesMonitoradas() + " entidade(s) monitorada(s), " + sa.matchesEncontrados() + " match(es), "
                            + sa.entidadesMatchConfirmado() + " confirmado(s)" + (recente ? "" : "; \u00faltima verifica\u00e7\u00e3o h\u00e1 mais de 30 dias"),
                    sa.entidadesMatchConfirmado() + sa.matchesEncontrados() + (recente ? 0 : 1), null, agora,
                    "/home-logged/compliance/sancoes"));
        }
        // CAMBIAL
        boolean semExport = c.exportacoesConfirmadas() == 0;
        r.add(semExport ? naoAvaliado("RECEBIMENTOS", "CAMBIAL", "Recebimentos de exporta\u00e7\u00e3o em dia", "Lei 14.286/2021 (marco cambial)",
                "Sem exporta\u00e7\u00f5es confirmadas", agora, "/home-logged/financeiro/contas-receber")
                : new Requisito("RECEBIMENTOS", "CAMBIAL", "Recebimentos de exporta\u00e7\u00e3o em dia", "Lei 14.286/2021 (marco cambial)",
                        c.recebimentosVencidos() == 0 ? Status.CONFORME : c.recebimentosVencidos() <= 2 ? Status.PARCIAL : Status.NAO_CONFORME,
                        c.recebimentosVencidos() == 0 ? 100 : Math.max(0, 100 - 20 * (int) c.recebimentosVencidos()),
                        (int) Math.min(100, 20 * c.recebimentosVencidos()),
                        c.recebimentosVencidos() + " recebimento(s) vencido(s), US$ " + c.valorVencido().toPlainString(),
                        c.recebimentosVencidos(), null, agora, "/home-logged/financeiro/contas-receber"));
        // AMBIENTAL
        long esg = c.esgValidas() + c.esgVencidas();
        r.add(esg == 0 ? naoAvaliado("ESG_CERTIFICACOES", "AMBIENTAL", "Certifica\u00e7\u00f5es socioambientais vigentes",
                "Exig\u00eancias de importadores (ex.: EUDR \u2014 Reg. UE 2023/1115)", "Nenhuma certifica\u00e7\u00e3o ESG registrada", agora,
                "/home-logged/esg/sustentabilidade")
                : new Requisito("ESG_CERTIFICACOES", "AMBIENTAL", "Certifica\u00e7\u00f5es socioambientais vigentes",
                        "Exig\u00eancias de importadores (ex.: EUDR \u2014 Reg. UE 2023/1115)",
                        c.esgVencidas() == 0 ? Status.CONFORME : c.esgValidas() > 0 ? Status.PARCIAL : Status.NAO_CONFORME,
                        (int) Math.round(100.0 * c.esgValidas() / esg), (int) Math.round(100.0 * c.esgVencidas() / esg),
                        c.esgValidas() + " vigente(s), " + c.esgVencidas() + " vencida(s)", c.esgVencidas(), null, agora,
                        "/home-logged/esg/sustentabilidade"));
        return r;
    }

    private static Requisito cobertura(String codigo, String area, String req, String base, long ok, long total, String texto,
            int riscoMax, Instant agora, String rota) {
        if (total == 0) {
            return naoAvaliado(codigo, area, req, base, "Sem registros para avaliar", agora, rota);
        }
        int pct = (int) Math.round(100.0 * ok / total);
        Status st = pct == 100 ? Status.CONFORME : pct >= 70 ? Status.PARCIAL : Status.NAO_CONFORME;
        return new Requisito(codigo, area, req, base, st, pct, (int) Math.round(riscoMax * (100 - pct) / 100.0),
                ok + " de " + total + " " + texto, total - ok, null, agora, rota);
    }

    private static Requisito naoAvaliado(String codigo, String area, String req, String base, String detalhe, Instant agora, String rota) {
        return new Requisito(codigo, area, req, base, Status.NAO_AVALIADO, null, null, detalhe, 0, null, agora, rota);
    }

    private static long conta(List<Requisito> l, Status s) {
        return l.stream().filter(r -> r.status() == s).count();
    }

    private static Integer media(List<Requisito> l) {
        return l.stream().filter(r -> r.conformidadePct() != null).mapToInt(Requisito::conformidadePct).average().stream()
                .mapToObj(d -> (int) Math.round(d)).findFirst().orElse(null);
    }

    private static <T> T seguro(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
