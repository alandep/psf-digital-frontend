package com.eip.modules.bi.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.bi.domain.port.out.RelatorioExportacoesPort;
import com.eip.modules.bi.domain.port.out.RelatorioExportacoesPort.Linha;
import com.eip.modules.bi.domain.port.out.RelatorioExportacoesPort.Opcao;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;

/**
 * Relatorio de Exportacoes (docs/relatorio-exportacoes-contract.md). Valores em USD somam so exportacoes em USD;
 * margem = (valor - custo) / valor quando ha custo; volume em toneladas so para unidades de massa.
 */
@Service
public class RelatorioExportacoesService {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final RelatorioExportacoesPort port;
    private final Clock clock;

    @Autowired
    public RelatorioExportacoesService(RelatorioExportacoesPort port) {
        this(port, Clock.system(FUSO));
    }

    RelatorioExportacoesService(RelatorioExportacoesPort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    public record Filtro(LocalDate dataInicio, LocalDate dataFim, String pais, UUID produtoId, UUID clienteId, String status,
            String q) {
    }

    /** {@code status}: RASCUNHO, AGUARDANDO_EMBARQUE, EM_TRANSITO, EMBARCADO, ENTREGUE. */
    public record Item(Linha linha, String status, BigDecimal margemPct, BigDecimal toneladas) {
    }

    public record Fatia(String nome, BigDecimal valorUsd, BigDecimal percentual) {
    }

    public record Resumo(long totalExportacoes, BigDecimal valorTotalUsd, BigDecimal margemMedia, String topPais,
            String topProduto, BigDecimal volumeToneladas, long exportacoesMes, BigDecimal crescimentoPct, long outrasMoedas,
            List<Fatia> porPais, List<Fatia> porProduto) {
    }

    @Transactional(readOnly = true)
    public List<Item> itens(Filtro f) {
        if (f != null && f.dataInicio() != null && f.dataFim() != null && f.dataFim().isBefore(f.dataInicio())) {
            throw new CamposInvalidosException(Map.of("dataFim", "Data final antes da inicial"));
        }
        String q = Campos.norm(f == null ? null : f.q());
        return port.linhas(org()).stream().map(RelatorioExportacoesService::item)
                .filter(i -> f == null || f.dataInicio() == null || !data(i).isBefore(f.dataInicio()))
                .filter(i -> f == null || f.dataFim() == null || !data(i).isAfter(f.dataFim()))
                .filter(i -> f == null || Campos.vazio(f.pais()) || f.pais().equalsIgnoreCase(i.linha().paisCodigo()))
                .filter(i -> f == null || f.produtoId() == null || f.produtoId().equals(i.linha().produtoId()))
                .filter(i -> f == null || f.clienteId() == null || f.clienteId().equals(i.linha().clienteId()))
                .filter(i -> f == null || Campos.vazio(f.status()) || f.status().equals(i.status()))
                .filter(i -> q.isEmpty() || Campos.norm(i.linha().referencia()).contains(q) || Campos.norm(i.linha().cliente()).contains(q)
                        || Campos.norm(i.linha().produto()).contains(q) || Campos.norm(i.linha().due()).contains(q))
                .toList();
    }

    @Transactional(readOnly = true)
    public Resumo resumo(Filtro f) {
        List<Item> l = itens(f);
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal ton = BigDecimal.ZERO;
        BigDecimal somaMargem = BigDecimal.ZERO;
        int comMargem = 0;
        long outras = 0;
        Map<String, BigDecimal> pais = new LinkedHashMap<>();
        Map<String, BigDecimal> prod = new LinkedHashMap<>();
        YearMonth mes = YearMonth.now(clock);
        BigDecimal valorMes = BigDecimal.ZERO;
        BigDecimal valorAnterior = BigDecimal.ZERO;
        long qtdMes = 0;
        for (Item i : l) {
            Linha x = i.linha();
            if (i.toneladas() != null) {
                ton = ton.add(i.toneladas());
            }
            if (i.margemPct() != null) {
                somaMargem = somaMargem.add(i.margemPct());
                comMargem++;
            }
            YearMonth ym = YearMonth.from(data(i));
            if (ym.equals(mes)) {
                qtdMes++;
            }
            if (x.valor() == null) {
                continue;
            }
            if (!"USD".equalsIgnoreCase(x.moeda())) {
                outras++;
                continue;
            }
            total = total.add(x.valor());
            pais.merge(x.pais() == null ? "(n\u00e3o informado)" : x.pais(), x.valor(), BigDecimal::add);
            prod.merge(x.produto() == null ? "(n\u00e3o informado)" : x.produto(), x.valor(), BigDecimal::add);
            if (ym.equals(mes)) {
                valorMes = valorMes.add(x.valor());
            } else if (ym.equals(mes.minusMonths(1))) {
                valorAnterior = valorAnterior.add(x.valor());
            }
        }
        List<Fatia> fp = fatias(pais, total);
        List<Fatia> fr = fatias(prod, total);
        return new Resumo(l.size(), total, comMargem == 0 ? null : somaMargem.divide(BigDecimal.valueOf(comMargem), 1,
                RoundingMode.HALF_UP), fp.isEmpty() ? null : fp.get(0).nome(), fr.isEmpty() ? null : fr.get(0).nome(),
                ton.setScale(1, RoundingMode.HALF_UP), qtdMes, valorAnterior.signum() == 0 ? null
                        : valorMes.subtract(valorAnterior).multiply(BigDecimal.valueOf(100)).divide(valorAnterior, 1,
                                RoundingMode.HALF_UP), outras, fp, fr);
    }

    @Transactional(readOnly = true)
    public Map<String, List<Opcao>> opcoes() {
        UUID org = org();
        return Map.of("paises", port.paises(org), "produtos", port.produtos(org), "clientes", port.clientes(org));
    }

    private static List<Fatia> fatias(Map<String, BigDecimal> m, BigDecimal total) {
        return m.entrySet().stream().sorted(Map.Entry.<String, BigDecimal>comparingByValue(Comparator.reverseOrder()))
                .limit(12).map(e -> new Fatia(e.getKey(), e.getValue(), total.signum() == 0 ? BigDecimal.ZERO
                        : e.getValue().multiply(BigDecimal.valueOf(100)).divide(total, 1, RoundingMode.HALF_UP)))
                .toList();
    }

    static Item item(Linha l) {
        BigDecimal margem = l.valor() != null && l.custo() != null && l.valor().signum() > 0
                ? l.valor().subtract(l.custo()).multiply(BigDecimal.valueOf(100)).divide(l.valor(), 1, RoundingMode.HALF_UP)
                : null;
        return new Item(l, status(l), margem, toneladas(l.quantidade(), l.unidade()));
    }

    static String status(Linha l) {
        if ("RASCUNHO".equals(l.statusExportacao())) {
            return "RASCUNHO";
        }
        if ("ENTREGUE".equals(l.statusEmbarque())) {
            return "ENTREGUE";
        }
        if ("EM_TRANSITO".equals(l.statusEmbarque())) {
            return "EM_TRANSITO";
        }
        if (l.embarcada()) {
            return "EMBARCADO";
        }
        return "AGUARDANDO_EMBARQUE";
    }

    static BigDecimal toneladas(BigDecimal q, String unidade) {
        if (q == null || q.signum() <= 0) {
            return null;
        }
        String u = unidade == null ? "" : unidade.trim().toUpperCase(Locale.ROOT);
        return switch (u) {
            case "T", "TON", "TONS", "MT", "TONELADA", "TONELADAS", "TNE" -> q;
            case "KG", "KGS", "KGM", "QUILO", "QUILOS" -> q.divide(BigDecimal.valueOf(1000), 3, RoundingMode.HALF_UP);
            case "SC", "SACA", "SACAS", "SC60" -> q.multiply(BigDecimal.valueOf(60)).divide(BigDecimal.valueOf(1000), 3,
                    RoundingMode.HALF_UP);
            default -> null;
        };
    }

    private LocalDate data(Item i) {
        return i.linha().dataEmbarque() != null ? i.linha().dataEmbarque()
                : i.linha().criadaEm() == null ? LocalDate.now(clock) : i.linha().criadaEm().atZone(FUSO).toLocalDate();
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
