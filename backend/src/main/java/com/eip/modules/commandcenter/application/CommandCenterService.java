package com.eip.modules.commandcenter.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.commandcenter.domain.CommandCenterPort;
import com.eip.modules.commandcenter.domain.CommandCenterPort.Entrega;
import com.eip.modules.commandcenter.domain.CommandCenterPort.Operacao;
import com.eip.modules.compliance.api.ComplianceAlertCountPort;
import com.eip.modules.compliance.api.ExportacaoBloqueadaPort;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;

/**
 * Command Center (docs/command-center-contract.md): cockpit das exportacoes confirmadas em andamento. Situacao:
 * ATRASADO (ETA vencido sem chegada, ou ETD vencido ainda planejado), EM_RISCO (bloqueio de compliance, ETA adiado,
 * risco de atraso &ge; 50 ou documentos incompletos a 7 dias do ETD) ou NO_PRAZO.
 */
@Service
public class CommandCenterService {

    private com.eip.platform.config.ConfiguracoesTenant configuracoes;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setConfiguracoes(com.eip.platform.config.ConfiguracoesTenant c) {
        this.configuracoes = c;
    }

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final CommandCenterPort port;
    private final ComplianceAlertCountPort alertas;
    private final ExportacaoBloqueadaPort bloqueios;
    private final Clock clock;

    @Autowired
    public CommandCenterService(CommandCenterPort port, ComplianceAlertCountPort alertas,
            ExportacaoBloqueadaPort bloqueios) {
        this(port, alertas, bloqueios, Clock.system(FUSO));
    }

    CommandCenterService(CommandCenterPort port, ComplianceAlertCountPort alertas, ExportacaoBloqueadaPort bloqueios,
            Clock clock) {
        this.port = port;
        this.alertas = alertas;
        this.bloqueios = bloqueios;
        this.clock = clock;
    }

    public record Item(Operacao operacao, String situacao, String risco, List<String> motivos, boolean docsPendentes,
            boolean bloqueada) {
    }

    /** {@code otif}: % de entregas dos ultimos 12 meses com chegada ate o ETA original; nulo sem entregas. */
    public record Metricas(long operacoesAtivas, Integer otif, BigDecimal receitaEmTransitoUsd, long docsPendentes,
            long alertasCompliance, Integer cicloMedioDias, long atrasadas, long emRisco, long semUsd) {
    }

    public record Marco(String etapa, String status, LocalDate data, boolean prevista) {
    }

    public record Painel(Metricas metricas, List<Item> operacoes) {
    }

    @Transactional(readOnly = true)
    public Painel painel(String q, String situacao) {
        UUID org = org();
        LocalDate hoje = LocalDate.now(clock);
        Set<UUID> bloq = bloqueadas();
        String nq = Campos.norm(q);
        int antecedencia = configuracoes == null ? 7 : Math.max(1, Math.min(30, configuracoes.inteiro(
                com.eip.platform.config.ConfiguracoesTenant.Chaves.ANTECEDENCIA_DOCS, 7)));
        List<Item> todas = port.ativas(org).stream().map(o -> avaliar(o, hoje, bloq, antecedencia)).toList();
        List<Item> itens = todas.stream()
                .filter(i -> Campos.vazio(situacao) || situacao.equals(i.situacao()))
                .filter(i -> nq.isEmpty() || Campos.norm(i.operacao().referencia()).contains(nq)
                        || Campos.norm(i.operacao().clienteNome()).contains(nq)
                        || Campos.norm(i.operacao().produtoNome()).contains(nq)
                        || Campos.norm(i.operacao().destinoPorto()).contains(nq))
                .toList();
        BigDecimal transito = BigDecimal.ZERO;
        long semUsd = 0;
        for (Item i : todas) {
            Operacao o = i.operacao();
            if ("EM_TRANSITO".equals(o.statusEmbarque()) && o.valor() != null) {
                if ("USD".equalsIgnoreCase(o.moeda())) {
                    transito = transito.add(o.valor());
                } else {
                    semUsd++;
                }
            }
        }
        List<Entrega> ent = port.entregas(org, hoje.minusMonths(12));
        List<Entrega> comEta = ent.stream().filter(e -> e.eta() != null || e.etaOriginal() != null).toList();
        Integer otif = comEta.isEmpty() ? null : Math.round(100f * comEta.stream()
                .filter(e -> !e.ata().isAfter(e.etaOriginal() != null ? e.etaOriginal() : e.eta())).count() / comEta.size());
        List<Long> ciclos = ent.stream().filter(e -> e.exportCriadaEm() != null)
                .map(e -> ChronoUnit.DAYS.between(e.exportCriadaEm().atZone(FUSO).toLocalDate(), e.ata()))
                .filter(d -> d >= 0).toList();
        Integer ciclo = ciclos.isEmpty() ? null
                : (int) Math.round(ciclos.stream().mapToLong(Long::longValue).average().orElse(0));
        long alertasCompliance;
        try {
            alertasCompliance = alertas.contarAlertas(null, null);
        } catch (RuntimeException e) {
            alertasCompliance = 0;
        }
        Metricas m = new Metricas(todas.size(), otif, transito, todas.stream().filter(Item::docsPendentes).count(),
                alertasCompliance, ciclo, todas.stream().filter(i -> "ATRASADO".equals(i.situacao())).count(),
                todas.stream().filter(i -> "EM_RISCO".equals(i.situacao())).count(), semUsd);
        return new Painel(m, itens);
    }

    @Transactional(readOnly = true)
    public List<Marco> timeline(UUID exportId) {
        Operacao o = port.porId(org(), exportId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("EXPORT_NOT_FOUND", "Exporta\u00e7\u00e3o n\u00e3o encontrada"));
        return marcos(o, LocalDate.now(clock));
    }

    /** Marcos com datas reais; o primeiro marco nao concluido e o ATUAL; datas futuras sao previstas. */
    static List<Marco> marcos(Operacao o, LocalDate hoje) {
        String st = o.statusEmbarque();
        boolean embarcado = "EM_TRANSITO".equals(st) || "ENTREGUE".equals(st) || o.embarcadaEm() != null;
        boolean chegou = "ENTREGUE".equals(st) || o.ata() != null;
        boolean docs = o.temInvoice() && o.temPackingList();
        boolean liquidado = o.recebimentos() > 0 && o.recebimentos() == o.recebimentosPagos();
        LocalDate docData = o.packingEmitido() != null ? o.packingEmitido() : o.invoiceEmitida();
        LocalDate embData = o.embarcadaEm() != null ? o.embarcadaEm().atZone(FUSO).toLocalDate() : o.etd();
        Object[][] etapas = {
            {"PEDIDO_CONFIRMADO", true, o.criadaEm() == null ? null : o.criadaEm().atZone(FUSO).toLocalDate()},
            {"DOCUMENTACAO", docs, docData},
            {"EMBARQUE", embarcado, embData},
            {"TRANSITO", chegou, embarcado ? embData : null},
            {"CHEGADA", chegou, o.ata() != null ? o.ata() : o.eta()},
            {"LIQUIDACAO_FINANCEIRA", liquidado,
                o.ultimoRecebimento() == null ? null : o.ultimoRecebimento().atZone(FUSO).toLocalDate()},
        };
        List<Marco> r = new ArrayList<>();
        boolean atualMarcado = false;
        for (Object[] e : etapas) {
            boolean feito = (Boolean) e[1];
            LocalDate d = (LocalDate) e[2];
            String status;
            if (feito) {
                status = "CONCLUIDO";
            } else if (!atualMarcado) {
                status = "ATUAL";
                atualMarcado = true;
            } else {
                status = "PENDENTE";
            }
            r.add(new Marco((String) e[0], status, d, !feito && d != null && d.isAfter(hoje.minusDays(1))));
        }
        // "Transito" so e o marco atual depois do embarque; antes disso o atual e o primeiro pendente.
        return r;
    }

    static Item avaliar(Operacao o, LocalDate hoje, Set<UUID> bloq) {
        return avaliar(o, hoje, bloq, 7);
    }

    static Item avaliar(Operacao o, LocalDate hoje, Set<UUID> bloq, int antecedencia) {
        List<String> motivos = new ArrayList<>();
        boolean docsPend = !(o.temInvoice() && o.temPackingList() && o.temBl() && o.temCertificado());
        boolean atrasado = false;
        if (o.eta() != null && o.eta().isBefore(hoje) && o.ata() == null) {
            atrasado = true;
            motivos.add("ETA vencido em " + o.eta());
        }
        if ("PLANEJADO".equals(o.statusEmbarque()) && o.etd() != null && o.etd().isBefore(hoje)) {
            atrasado = true;
            motivos.add("ETD vencido sem embarque");
        }
        boolean bloqueada = bloq.contains(o.exportId());
        boolean risco = false;
        if (bloqueada) {
            risco = true;
            motivos.add("Bloqueio de compliance");
        }
        if (o.etaOriginal() != null && o.eta() != null && o.eta().isAfter(o.etaOriginal())) {
            risco = true;
            motivos.add("ETA adiado " + ChronoUnit.DAYS.between(o.etaOriginal(), o.eta()) + " dia(s)");
        }
        if (o.riscoAtraso() != null && o.riscoAtraso() >= 50) {
            risco = true;
            motivos.add("Risco de atraso " + o.riscoAtraso() + "%");
        }
        if (docsPend && o.etd() != null && !o.etd().isAfter(hoje.plusDays(antecedencia)) && !"EM_TRANSITO".equals(o.statusEmbarque())) {
            risco = true;
            motivos.add("Documentos incompletos a " + antecedencia + " dia(s) ou menos do ETD");
        }
        String situacao = atrasado ? "ATRASADO" : risco ? "EM_RISCO" : "NO_PRAZO";
        String nivel = atrasado || bloqueada ? "ALTO" : risco ? "MEDIO" : "BAIXO";
        return new Item(o, situacao, nivel, List.copyOf(motivos), docsPend, bloqueada);
    }

    private Set<UUID> bloqueadas() {
        try {
            return bloqueios.listarBloqueadas().stream().map(ExportacaoBloqueadaPort.ExportacaoBloqueada::exportId)
                    .collect(Collectors.toSet());
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
