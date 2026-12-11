package com.eip.modules.bi.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.bi.application.RelatorioExportacoesService.Filtro;
import com.eip.modules.bi.application.RelatorioExportacoesService.Item;
import com.eip.platform.config.ConfiguracoesTenant;

/**
 * Relatorio de Rentabilidade (docs/relatorios-operacionais-contract.md) sobre as exportacoes do Relatorio de
 * Exportacoes: margem = (receita - custo) / receita, so em USD e so com custo informado. A meta vem das Configuracoes
 * do Sistema ({@code financeiro.meta_margem_pct}, padrao 15%).
 */
@Service
public class RelatorioRentabilidadeService {

    private final RelatorioExportacoesService exportacoes;
    private ConfiguracoesTenant configuracoes;

    public RelatorioRentabilidadeService(RelatorioExportacoesService exportacoes) {
        this.exportacoes = exportacoes;
    }

    @Autowired(required = false)
    void setConfiguracoes(ConfiguracoesTenant c) {
        this.configuracoes = c;
    }

    public record Operacao(Item item, BigDecimal lucro, boolean acimaMeta) {
    }

    public record Grupo(String nome, long operacoes, BigDecimal receita, BigDecimal custo, BigDecimal lucro, BigDecimal margemPct) {
    }

    public record Resumo(BigDecimal receitaTotal, BigDecimal custoTotal, BigDecimal lucroTotal, BigDecimal margemMedia,
            String melhorProduto, String melhorCliente, String piorOperacao, BigDecimal piorMargem, long acimaMeta, long abaixoMeta,
            int metaMargem, long semCusto, long outrasMoedas, List<Grupo> porProduto, List<Grupo> porCliente) {
    }

    public int meta() {
        return configuracoes == null ? 15 : Math.max(0, Math.min(90, configuracoes.inteiro(ConfiguracoesTenant.Chaves.META_MARGEM, 15)));
    }

    /** Operacoes em USD com receita e custo. */
    @Transactional(readOnly = true)
    public List<Operacao> operacoes(Filtro f) {
        int meta = meta();
        return exportacoes.itens(f).stream().filter(RelatorioRentabilidadeService::comMargem)
                .map(i -> new Operacao(i, i.linha().valor().subtract(i.linha().custo()), i.margemPct().compareTo(BigDecimal.valueOf(meta)) >= 0))
                .sorted(Comparator.comparing((Operacao o) -> o.item().margemPct()).reversed()).toList();
    }

    @Transactional(readOnly = true)
    public Resumo resumo(Filtro f) {
        List<Item> todos = exportacoes.itens(f);
        long outras = todos.stream().filter(i -> i.linha().valor() != null && !"USD".equalsIgnoreCase(i.linha().moeda())).count();
        long semCusto = todos.stream().filter(i -> "USD".equalsIgnoreCase(i.linha().moeda()) && i.linha().valor() != null
                && i.linha().custo() == null).count();
        List<Operacao> ops = operacoes(f);
        BigDecimal receita = BigDecimal.ZERO;
        BigDecimal custo = BigDecimal.ZERO;
        for (Operacao o : ops) {
            receita = receita.add(o.item().linha().valor());
            custo = custo.add(o.item().linha().custo());
        }
        BigDecimal lucro = receita.subtract(custo);
        List<Grupo> prod = grupos(ops, true);
        List<Grupo> cli = grupos(ops, false);
        Operacao pior = ops.isEmpty() ? null : ops.get(ops.size() - 1);
        return new Resumo(receita, custo, lucro, pct(lucro, receita),
                prod.stream().filter(g -> g.margemPct() != null).max(Comparator.comparing(Grupo::margemPct)).map(Grupo::nome).orElse(null),
                cli.stream().max(Comparator.comparing(Grupo::lucro)).map(Grupo::nome).orElse(null),
                pior == null ? null : pior.item().linha().referencia(), pior == null ? null : pior.item().margemPct(),
                ops.stream().filter(Operacao::acimaMeta).count(), ops.stream().filter(o -> !o.acimaMeta()).count(), meta(), semCusto,
                outras, prod, cli);
    }

    private static List<Grupo> grupos(List<Operacao> ops, boolean porProduto) {
        Map<String, BigDecimal[]> m = new LinkedHashMap<>();
        Map<String, Long> n = new LinkedHashMap<>();
        for (Operacao o : ops) {
            String k = porProduto ? o.item().linha().produto() : o.item().linha().cliente();
            k = k == null ? "(n\u00e3o informado)" : k;
            BigDecimal[] a = m.computeIfAbsent(k, x -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
            a[0] = a[0].add(o.item().linha().valor());
            a[1] = a[1].add(o.item().linha().custo());
            n.merge(k, 1L, Long::sum);
        }
        List<Grupo> l = new ArrayList<>();
        m.forEach((k, a) -> l.add(new Grupo(k, n.get(k), a[0], a[1], a[0].subtract(a[1]), pct(a[0].subtract(a[1]), a[0]))));
        l.sort(Comparator.comparing(Grupo::margemPct, Comparator.nullsLast(Comparator.reverseOrder())));
        return l.size() > 15 ? l.subList(0, 15) : l;
    }

    static boolean comMargem(Item i) {
        return i.margemPct() != null && "USD".equalsIgnoreCase(i.linha().moeda());
    }

    private static BigDecimal pct(BigDecimal lucro, BigDecimal receita) {
        return receita.signum() <= 0 ? null : lucro.multiply(BigDecimal.valueOf(100)).divide(receita, 1, RoundingMode.HALF_UP);
    }
}
