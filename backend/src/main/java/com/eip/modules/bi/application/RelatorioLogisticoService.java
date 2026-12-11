package com.eip.modules.bi.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.bi.domain.port.out.RelatoriosOperacionaisPort;
import com.eip.modules.bi.domain.port.out.RelatoriosOperacionaisPort.Embarque;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;

/**
 * Relatorio Logistico (docs/relatorios-operacionais-contract.md). Transit = chegada (ATA; em transito, hoje) - ETD.
 * Pontual = ATA ate o ETA original (ou ETA). OTIF = pontuais / entregues. Custo = frete + seguro + taxas portuarias (USD).
 */
@Service
public class RelatorioLogisticoService {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final RelatoriosOperacionaisPort port;
    private final Clock clock;

    @Autowired
    public RelatorioLogisticoService(RelatoriosOperacionaisPort port) {
        this(port, Clock.system(FUSO));
    }

    RelatorioLogisticoService(RelatoriosOperacionaisPort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    public record Filtro(LocalDate dataInicio, LocalDate dataFim, String portoOrigem, String armador, String status, String q) {
    }

    /** {@code pontual} nulo enquanto nao entregue; {@code atrasoDias} so quando chegou depois do previsto. */
    public record Item(Embarque embarque, Integer transitDias, Boolean pontual, Integer atrasoDias, boolean atrasado) {
    }

    public record Grupo(String nome, long embarques, Integer otif, Double transitMedio, long containers, BigDecimal custoPorContainer) {
    }

    public record Resumo(long totalEmbarques, Integer otif, Double transitMedio, long totalContainers, BigDecimal custoMedioContainer,
            long atrasados, String topArmador, String topRota, List<Grupo> porPorto, List<Grupo> porArmador, long outrasMoedas) {
    }

    @Transactional(readOnly = true)
    public List<Item> itens(Filtro f) {
        if (f != null && f.dataInicio() != null && f.dataFim() != null && f.dataFim().isBefore(f.dataInicio())) {
            throw new CamposInvalidosException(Map.of("dataFim", "Data final antes da inicial"));
        }
        LocalDate hoje = LocalDate.now(clock);
        String q = Campos.norm(f == null ? null : f.q());
        return port.embarques(OrganizationContextHolder.current().organizationId().value()).stream()
                .filter(e -> f == null || f.dataInicio() == null || (e.etd() != null && !e.etd().isBefore(f.dataInicio())))
                .filter(e -> f == null || f.dataFim() == null || (e.etd() != null && !e.etd().isAfter(f.dataFim())))
                .filter(e -> f == null || Campos.vazio(f.portoOrigem()) || f.portoOrigem().equals(e.portoOrigem()))
                .filter(e -> f == null || Campos.vazio(f.armador()) || f.armador().equals(e.armador()))
                .filter(e -> f == null || Campos.vazio(f.status()) || f.status().equals(e.status()))
                .filter(e -> q.isEmpty() || Campos.norm(e.referencia()).contains(q) || Campos.norm(e.navio()).contains(q)
                        || Campos.norm(e.portoDestino()).contains(q) || Campos.norm(e.armador()).contains(q))
                .map(e -> item(e, hoje)).toList();
    }

    static Item item(Embarque e, LocalDate hoje) {
        LocalDate previsto = e.etaOriginal() != null ? e.etaOriginal() : e.eta();
        LocalDate chegada = e.ata() != null ? e.ata() : "EM_TRANSITO".equals(e.status()) ? hoje : null;
        Integer transit = e.etd() != null && chegada != null && !chegada.isBefore(e.etd())
                ? (int) ChronoUnit.DAYS.between(e.etd(), chegada) : null;
        Boolean pontual = e.ata() == null || previsto == null ? null : !e.ata().isAfter(previsto);
        Integer atraso = e.ata() != null && previsto != null && e.ata().isAfter(previsto) ? (int) ChronoUnit.DAYS.between(previsto, e.ata())
                : null;
        boolean atrasado = Boolean.FALSE.equals(pontual) || (e.ata() == null && previsto != null && previsto.isBefore(hoje)
                && !"PLANEJADO".equals(e.status()));
        return new Item(e, transit, pontual, atraso, atrasado);
    }

    @Transactional(readOnly = true)
    public Resumo resumo(Filtro f) {
        List<Item> l = itens(f);
        long ctnrs = l.stream().mapToLong(i -> i.embarque().containers()).sum();
        long outras = l.stream().filter(i -> i.embarque().custo() != null && !"USD".equalsIgnoreCase(i.embarque().moeda())).count();
        Map<String, Long> rotas = new LinkedHashMap<>();
        l.forEach(i -> {
            if (i.embarque().portoOrigem() != null && i.embarque().portoDestino() != null) {
                rotas.merge(i.embarque().portoOrigem() + " \u2192 " + i.embarque().portoDestino(), 1L, Long::sum);
            }
        });
        List<Grupo> porArmador = grupos(l, i -> i.embarque().armador());
        return new Resumo(l.size(), otif(l), transit(l), ctnrs, custoContainer(l), l.stream().filter(Item::atrasado).count(),
                porArmador.isEmpty() ? null : porArmador.get(0).nome(),
                rotas.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null),
                grupos(l, i -> i.embarque().portoOrigem()), porArmador, outras);
    }

    private static List<Grupo> grupos(List<Item> l, Function<Item, String> chave) {
        Map<String, List<Item>> m = new LinkedHashMap<>();
        l.forEach(i -> m.computeIfAbsent(chave.apply(i) == null ? "(n\u00e3o informado)" : chave.apply(i), k -> new ArrayList<>()).add(i));
        List<Grupo> r = new ArrayList<>();
        m.forEach((k, v) -> r.add(new Grupo(k, v.size(), otif(v), transit(v), v.stream().mapToLong(i -> i.embarque().containers()).sum(),
                custoContainer(v))));
        r.sort(Comparator.comparingLong(Grupo::embarques).reversed());
        return r.size() > 12 ? r.subList(0, 12) : r;
    }

    private static Integer otif(List<Item> l) {
        long entregues = l.stream().filter(i -> i.pontual() != null).count();
        return entregues == 0 ? null : Math.round(100f * l.stream().filter(i -> Boolean.TRUE.equals(i.pontual())).count() / entregues);
    }

    private static Double transit(List<Item> l) {
        return l.stream().filter(i -> i.transitDias() != null && i.embarque().ata() != null).mapToInt(Item::transitDias).average()
                .stream().mapToObj(d -> Math.round(d * 10) / 10.0).findFirst().orElse(null);
    }

    private static BigDecimal custoContainer(List<Item> l) {
        BigDecimal custo = BigDecimal.ZERO;
        long c = 0;
        for (Item i : l) {
            if (i.embarque().custo() != null && "USD".equalsIgnoreCase(i.embarque().moeda()) && i.embarque().containers() > 0) {
                custo = custo.add(i.embarque().custo());
                c += i.embarque().containers();
            }
        }
        return c == 0 ? null : custo.divide(BigDecimal.valueOf(c), 2, RoundingMode.HALF_UP);
    }
}
