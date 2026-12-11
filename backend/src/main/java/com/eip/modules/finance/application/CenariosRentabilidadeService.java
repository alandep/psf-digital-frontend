package com.eip.modules.finance.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.finance.domain.port.out.SimuladorRentabilidadePort;
import com.eip.modules.finance.domain.port.out.SimuladorRentabilidadePort.Cenario;
import com.eip.modules.finance.domain.port.out.SimuladorRentabilidadePort.Produto;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Cenarios de rentabilidade (BASE, OTIMISTA, CONSERVADOR, ADVERSO). Receita = volume x preco; custo = produto + frete +
 * outros (na moeda do cenario). Risco pela margem: >= 30% baixo, >= 20% medio, >= 10% alto, abaixo disso critico.
 */
@Service
public class CenariosRentabilidadeService {

    static final Set<String> TIPOS = Set.of("BASE", "OTIMISTA", "CONSERVADOR", "ADVERSO");

    private final SimuladorRentabilidadePort port;

    public CenariosRentabilidadeService(SimuladorRentabilidadePort port) {
        this.port = port;
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    public record Entrada(String name, String tipo, String description, UUID productId, String country, BigDecimal volume,
            BigDecimal productPrice, String currency, BigDecimal exchangeRate, BigDecimal freightCost, BigDecimal productCost,
            BigDecimal otherCosts, Long version) {
    }

    static String risco(BigDecimal margemPct) {
        double m = margemPct.doubleValue();
        return m >= 30 ? "Baixo" : m >= 20 ? "M\u00e9dio" : m >= 10 ? "Alto" : "Cr\u00edtico";
    }

    /** @return {receita, custoTotal, margem, margemPct} */
    static BigDecimal[] calcular(BigDecimal volume, BigDecimal preco, BigDecimal frete, BigDecimal produto, BigDecimal outros) {
        BigDecimal receita = volume.multiply(preco).setScale(2, RoundingMode.HALF_UP);
        BigDecimal custo = nz(frete).add(nz(produto)).add(nz(outros)).setScale(2, RoundingMode.HALF_UP);
        BigDecimal margem = receita.subtract(custo);
        BigDecimal pct = receita.signum() == 0 ? BigDecimal.ZERO
                : margem.multiply(BigDecimal.valueOf(100)).divide(receita, 2, RoundingMode.HALF_UP);
        return new BigDecimal[] {receita, custo, margem, pct};
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar() {
        return port.cenarios(org()).stream().map(CenariosRentabilidadeService::view).toList();
    }

    @Transactional
    public Map<String, Object> salvar(UUID id, Entrada e) {
        UUID org = org();
        Cenario atual = id == null ? null : port.cenario(org, id).orElseThrow(() -> new ResourceNotFoundException("Cen\u00e1rio n\u00e3o encontrado."));
        Map<String, String> err = new LinkedHashMap<>();
        String nome = e.name() == null ? "" : e.name().trim();
        if (nome.length() < 3 || nome.length() > 150) {
            err.put("name", "Nome entre 3 e 150 caracteres");
        }
        String tipo = e.tipo() == null ? "" : e.tipo().trim().toUpperCase(Locale.ROOT);
        if (!TIPOS.contains(tipo)) {
            err.put("tipo", "Selecione o tipo do cen\u00e1rio");
        }
        Produto p = e.productId() == null ? null : port.produto(org, e.productId()).orElse(null);
        if (p == null) {
            err.put("product", "Selecione o produto do cat\u00e1logo");
        }
        if (e.country() == null || e.country().isBlank()) {
            err.put("country", "Selecione o pa\u00eds de destino");
        }
        if (e.volume() == null || e.volume().signum() <= 0) {
            err.put("volume", "Informe o volume");
        }
        if (e.productPrice() == null || e.productPrice().signum() <= 0) {
            err.put("productPrice", "Informe o pre\u00e7o unit\u00e1rio");
        }
        if (e.exchangeRate() == null || e.exchangeRate().signum() <= 0) {
            err.put("exchangeRate", "Informe o c\u00e2mbio do cen\u00e1rio");
        }
        for (var c : Map.of("freightCost", nz(e.freightCost()), "productCost", nz(e.productCost()), "otherCosts", nz(e.otherCosts()))
                .entrySet()) {
            if (c.getValue().signum() < 0) {
                err.put(c.getKey(), "N\u00e3o pode ser negativo");
            }
        }
        if (!err.isEmpty()) {
            throw new CamposInvalidosException(err);
        }
        String moeda = e.currency() == null || e.currency().isBlank() ? "USD" : e.currency().trim().toUpperCase(Locale.ROOT);
        BigDecimal[] r = calcular(e.volume(), e.productPrice(), e.freightCost(), e.productCost(), e.otherCosts());
        String desc = e.description() == null ? null : e.description().trim();
        Cenario c = new Cenario(id == null ? UUID.randomUUID() : id, nome, tipo, desc == null || desc.isEmpty() ? null
                : desc.length() > 1000 ? desc.substring(0, 1000) : desc, p.id(), p.nome(), e.country().trim(), e.volume(),
                e.productPrice(), moeda, e.exchangeRate(), nz(e.freightCost()), nz(e.productCost()), nz(e.otherCosts()), r[0], r[1],
                r[2], r[3], risco(r[3]), e.version() != null ? e.version() : atual == null ? 0 : atual.versao(),
                atual != null ? atual.criadoPorNome() : null, null);
        if (atual == null) {
            port.inserirCenario(org, c, OrganizationContextHolder.current().userId());
        } else if (port.atualizarCenario(org, c) == 0) {
            throw new ConcurrentModificationConflictException("O cen\u00e1rio foi alterado por outro usu\u00e1rio. Recarregue.");
        }
        return view(port.cenario(org, c.id()).orElseThrow());
    }

    @Transactional
    public void excluir(UUID id) {
        UUID org = org();
        port.cenario(org, id).orElseThrow(() -> new ResourceNotFoundException("Cen\u00e1rio n\u00e3o encontrado."));
        port.excluirCenario(org, id);
    }

    /** Indicadores e comparacao por tipo do grupo (produto + destino) mais recente. */
    @Transactional(readOnly = true)
    public Map<String, Object> painel() {
        List<Cenario> l = port.cenarios(org());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalCenarios", l.size());
        m.put("cenariosAtivos", l.stream().filter(c -> "BASE".equals(c.tipo()) || "OTIMISTA".equals(c.tipo())).count());
        m.put("melhorMargem", l.stream().map(Cenario::margemPct).max(Comparator.naturalOrder()).orElse(BigDecimal.ZERO));
        m.put("piorMargem", l.stream().map(Cenario::margemPct).min(Comparator.naturalOrder()).orElse(BigDecimal.ZERO));
        m.put("margemMedia", l.isEmpty() ? BigDecimal.ZERO : l.stream().map(Cenario::margemPct).reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(l.size()), 1, RoundingMode.HALF_UP));
        m.put("variacaoCambial", l.isEmpty() ? BigDecimal.ZERO
                : l.stream().map(Cenario::cambio).max(Comparator.naturalOrder()).orElseThrow()
                        .subtract(l.stream().map(Cenario::cambio).min(Comparator.naturalOrder()).orElseThrow())
                        .setScale(2, RoundingMode.HALF_UP));
        List<Map<String, Object>> comp = new ArrayList<>();
        if (!l.isEmpty()) {
            Cenario ref = l.get(0);
            Map<String, Cenario> porTipo = new LinkedHashMap<>();
            for (Cenario c : l) {
                if (c.produto().equals(ref.produto()) && c.pais().equalsIgnoreCase(ref.pais())) {
                    porTipo.putIfAbsent(c.tipo(), c);
                }
            }
            m.put("grupo", ref.produto() + " \u2192 " + ref.pais());
            comp.add(linha("Receita (" + ref.moeda() + ")", ref.moeda(), porTipo, Cenario::receita));
            comp.add(linha("Custo Total (" + ref.moeda() + ")", ref.moeda(), porTipo, Cenario::custoTotal));
            comp.add(linha("Margem (%)", "%", porTipo, Cenario::margemPct));
            comp.add(linha("C\u00e2mbio (BRL/" + ref.moeda() + ")", "BRL", porTipo, Cenario::cambio));
            comp.add(linha("Frete (" + ref.moeda() + ")", ref.moeda(), porTipo, Cenario::frete));
        }
        m.put("comparacao", comp);
        return m;
    }

    private static Map<String, Object> linha(String metrica, String unidade, Map<String, Cenario> porTipo,
            java.util.function.Function<Cenario, BigDecimal> f) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("metric", metrica);
        for (String t : List.of("OTIMISTA", "BASE", "CONSERVADOR", "ADVERSO")) {
            Cenario c = porTipo.get(t);
            r.put(t.toLowerCase(Locale.ROOT), c == null ? null : f.apply(c));
        }
        r.put("unit", unidade);
        return r;
    }

    static Map<String, Object> view(Cenario c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.id());
        m.put("name", c.nome());
        m.put("tipo", c.tipo());
        m.put("description", c.descricao());
        m.put("productId", c.productId());
        m.put("product", c.produto());
        m.put("country", c.pais());
        m.put("volume", c.volume());
        m.put("productPrice", c.preco());
        m.put("currency", c.moeda());
        m.put("exchangeRate", c.cambio());
        m.put("freightCost", c.frete());
        m.put("productCost", c.custoProduto());
        m.put("otherCosts", c.outros());
        m.put("revenue", c.receita());
        m.put("totalCost", c.custoTotal());
        m.put("margin", c.margem());
        m.put("marginPercent", c.margemPct());
        m.put("riskLevel", c.risco());
        m.put("version", c.versao());
        m.put("createdBy", c.criadoPorNome());
        m.put("createdAt", c.criadoEm());
        return m;
    }
}
