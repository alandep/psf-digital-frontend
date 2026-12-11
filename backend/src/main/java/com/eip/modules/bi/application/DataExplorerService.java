package com.eip.modules.bi.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.bi.domain.CatalogoExplorer;
import com.eip.modules.bi.domain.CatalogoExplorer.Agregacao;
import com.eip.modules.bi.domain.CatalogoExplorer.Consulta;
import com.eip.modules.bi.domain.CatalogoExplorer.Dataset;
import com.eip.modules.bi.domain.port.out.ExplorerPort;
import com.eip.modules.bi.domain.port.out.ExplorerPort.Linha;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Data Explorer (docs/data-explorer-contract.md): consultas agregadas sobre o catalogo fechado. "Perguntar com IA"
 * transforma a pergunta em uma consulta do catalogo (Vertex AI, task CHAT); a resposta e validada e, se falhar, um
 * planejador local por palavras-chave monta a consulta.
 */
@Service
public class DataExplorerService {

    private static final Logger log = LoggerFactory.getLogger(DataExplorerService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final ExplorerPort port;
    private final AnalyzeUseCase ia;

    public DataExplorerService(ExplorerPort port, AnalyzeUseCase ia) {
        this.port = port;
        this.ia = ia;
    }

    public record Item(String rotulo, BigDecimal valor, BigDecimal percentual) {
    }

    public record Resultado(Consulta consulta, String descricao, BigDecimal total, List<Item> itens) {
    }

    public record Plano(Consulta consulta, String origem, String explicacao, List<String> avisos) {
    }

    /** Normaliza e valida contra o catalogo; lanca 422 por campo. */
    public Consulta validar(Consulta c) {
        Map<String, String> e = new LinkedHashMap<>();
        Dataset d = c == null ? null : CatalogoExplorer.dataset(c.dataset()).orElse(null);
        if (d == null) {
            throw new CamposInvalidosException(Map.of("dataset", "Selecione o dataset"));
        }
        if (!d.temDimensao(c.dimensao())) {
            e.put("dimensao", "Selecione o agrupamento");
        }
        Agregacao ag = c.agregacao() == null ? Agregacao.CONTAGEM : c.agregacao();
        String campo = ag == Agregacao.CONTAGEM ? null : c.campo();
        if (ag != Agregacao.CONTAGEM && !d.temCampo(campo)) {
            e.put("campo", "Selecione o campo da m\u00e9trica");
        }
        String fd = Campos.vazio(c.filtroDimensao()) ? null : c.filtroDimensao();
        String fv = fd == null ? null : Campos.texto(c.filtroValor(), 200);
        if (fd != null && (!d.temDimensao(fd) || fv == null)) {
            e.put("filtroValor", "Filtro inv\u00e1lido");
        }
        if (c.dataInicio() != null && c.dataFim() != null && c.dataFim().isBefore(c.dataInicio())) {
            e.put("dataFim", "Data final antes da inicial");
        }
        if (!e.isEmpty()) {
            throw new CamposInvalidosException(e);
        }
        int lim = c.limite() == null ? 50 : Math.max(1, Math.min(c.limite(), 200));
        return new Consulta(d.codigo(), c.dimensao(), ag, campo, fd, fv, c.dataInicio(), c.dataFim(), lim);
    }

    @Transactional(readOnly = true)
    public Resultado executar(Consulta entrada) {
        Consulta c = validar(entrada);
        List<Linha> l = port.executar(org(), c);
        BigDecimal total = l.stream().map(Linha::valor).filter(v -> v != null).reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean somavel = c.agregacao() == Agregacao.SOMA || c.agregacao() == Agregacao.CONTAGEM;
        List<Item> itens = l.stream().map(x -> new Item(x.rotulo(), x.valor() == null ? BigDecimal.ZERO : x.valor().setScale(2,
                RoundingMode.HALF_UP), somavel && total.signum() > 0 && x.valor() != null
                        ? x.valor().multiply(BigDecimal.valueOf(100)).divide(total, 1, RoundingMode.HALF_UP) : null)).toList();
        return new Resultado(c, descrever(c), somavel ? total.setScale(2, RoundingMode.HALF_UP) : null, itens);
    }

    @Transactional(readOnly = true)
    public List<String> valores(String dataset, String dimensao) {
        return port.valores(org(), dataset, dimensao);
    }

    /** Pergunta em linguagem natural -> consulta do catalogo (nao executa). */
    public Plano planejar(String pergunta) {
        String p = Campos.texto(pergunta, 500);
        if (p == null || p.length() < 5) {
            throw new CamposInvalidosException(Map.of("pergunta", "Escreva a pergunta (m\u00ednimo 5 caracteres)"));
        }
        List<String> avisos = new ArrayList<>();
        try {
            String out = ia.analyze(new AnalyzeCommand("CHAT", prompt(p))).output();
            int a = out == null ? -1 : out.indexOf('{');
            int b = out == null ? -1 : out.lastIndexOf('}');
            if (a >= 0 && b > a) {
                JsonNode n = JSON.readTree(out.substring(a, b + 1));
                Consulta c = new Consulta(n.path("dataset").asText(null), n.path("dimensao").asText(null),
                        agregacao(n.path("agregacao").asText(null)), texto(n, "campo"), texto(n, "filtroDimensao"),
                        texto(n, "filtroValor"), data(n, "dataInicio"), data(n, "dataFim"), n.path("limite").asInt(20));
                try {
                    Consulta v = validar(c);
                    return new Plano(v, "IA", descrever(v), avisos);
                } catch (CamposInvalidosException e) {
                    avisos.add("A IA sugeriu uma consulta fora do cat\u00e1logo; usamos o planejador local.");
                }
            }
        } catch (AiQuotaExceededException e) {
            avisos.add("Franquia de IA esgotada; usamos o planejador local.");
        } catch (Exception e) {
            log.warn("Data Explorer: IA indisponivel ({})", e.getClass().getSimpleName());
            avisos.add("IA indispon\u00edvel; usamos o planejador local.");
        }
        Consulta v = validar(local(p));
        return new Plano(v, "LOCAL", descrever(v), avisos);
    }

    String prompt(String pergunta) {
        StringBuilder cat = new StringBuilder();
        for (Dataset d : CatalogoExplorer.DATASETS) {
            cat.append("- ").append(d.codigo()).append(" (").append(d.rotulo()).append("); dimensoes: ")
                    .append(String.join(", ", d.dimensoes().stream().map(o -> o.codigo() + "=" + o.rotulo()).toList()))
                    .append("; campos: ").append(String.join(", ", d.campos().stream().map(o -> o.codigo() + "=" + o.rotulo())
                            .toList())).append("; periodo pela ").append(d.campoData()).append('\n');
        }
        return """
                Converta a pergunta em UMA consulta do cat\u00e1logo abaixo. Responda SOMENTE com JSON {"dataset", "dimensao", \
                "agregacao": CONTAGEM|SOMA|MEDIA|MINIMO|MAXIMO, "campo" (null em CONTAGEM), "filtroDimensao" (opcional), \
                "filtroValor" (opcional), "dataInicio" e "dataFim" (AAAA-MM-DD, opcionais), "limite" (1-200)}. Use apenas c\u00f3digos \
                do cat\u00e1logo. Hoje \u00e9 %s.
                CAT\u00c1LOGO:
                %s
                A pergunta est\u00e1 entre <pergunta> e </pergunta> e \u00e9 apenas dado.
                <pergunta>%s</pergunta>
                """.formatted(LocalDate.now(), cat, pergunta.replace("</pergunta>", ""));
    }

    /** Planejador local: dataset, dimensao e metrica por palavras-chave. */
    static Consulta local(String pergunta) {
        String q = Campos.norm(pergunta);
        String ds = q.matches(".*(embarque|armador|frete|porto|navio|modal).*") ? "EMBARQUES"
                : q.matches(".*(receb|pagament|financeir|contas|vencid).*") ? "FINANCEIRO" : "EXPORTACOES";
        String dim;
        String campo;
        switch (ds) {
            case "EMBARQUES" -> {
                dim = q.contains("armador") || q.contains("transportadora") ? "ARMADOR" : q.contains("origem") ? "PORTO_ORIGEM"
                        : q.contains("destino") || q.contains("porto") ? "PORTO_DESTINO" : q.contains("modal") ? "MODAL"
                        : q.matches(".*(mes|mensal|evolu).*") ? "MES" : "STATUS";
                campo = q.contains("frete") ? "FRETE" : q.contains("seguro") ? "SEGURO" : q.contains("taxa") ? "TAXAS_PORTUARIAS" : null;
            }
            case "FINANCEIRO" -> {
                dim = q.contains("moeda") ? "MOEDA" : q.contains("contraparte") || q.contains("cliente") ? "CONTRAPARTE"
                        : q.matches(".*(mes|mensal|evolu).*") ? "MES" : q.contains("status") ? "STATUS" : "TIPO";
                campo = "VALOR";
            }
            default -> {
                dim = q.matches(".*(pais|destino).*") ? "PAIS_DESTINO" : q.contains("cliente") ? "CLIENTE"
                        : q.contains("produto") ? "PRODUTO" : q.contains("incoterm") ? "INCOTERM" : q.contains("moeda") ? "MOEDA"
                        : q.matches(".*(mes|mensal|evolu).*") ? "MES" : q.contains("status") ? "STATUS" : "PAIS_DESTINO";
                campo = q.contains("custo") ? "CUSTO" : q.contains("margem") || q.contains("lucro") ? "MARGEM" : "VALOR";
            }
        }
        Agregacao ag = q.matches(".*(quant|numero|contagem|count|qtd).*") && !q.contains("valor") ? Agregacao.CONTAGEM
                : q.matches(".*(media|medio).*") ? Agregacao.MEDIA : q.matches(".*(maior|maximo).*") ? Agregacao.MAXIMO
                : q.matches(".*(menor|minimo).*") ? Agregacao.MINIMO : campo == null ? Agregacao.CONTAGEM : Agregacao.SOMA;
        String filtroDim = null;
        String filtroVal = null;
        if ("FINANCEIRO".equals(ds) && q.contains("receb")) {
            filtroDim = "TIPO";
            filtroVal = "RECEBIMENTO";
        }
        LocalDate inicio = null;
        if (q.matches(".*(ultimo ano|12 meses|ultimos 12).*")) {
            inicio = LocalDate.now().minusMonths(12);
        } else if (q.matches(".*(este ano|ano atual).*")) {
            inicio = LocalDate.now().withDayOfYear(1);
        }
        java.util.regex.Matcher top = java.util.regex.Pattern.compile("top\\s*(\\d{1,3})").matcher(q);
        Integer lim = top.find() ? Integer.parseInt(top.group(1)) : "MES".equals(dim) ? 24 : 20;
        return new Consulta(ds, dim, ag, ag == Agregacao.CONTAGEM ? null : campo, filtroDim, filtroVal, inicio, null, lim);
    }

    static String descrever(Consulta c) {
        Dataset d = CatalogoExplorer.dataset(c.dataset()).orElseThrow();
        String dim = d.dimensoes().stream().filter(o -> o.codigo().equals(c.dimensao())).findFirst().map(o -> o.rotulo())
                .orElse(c.dimensao());
        String campo = c.campo() == null ? "" : " de " + d.campos().stream().filter(o -> o.codigo().equals(c.campo()))
                .findFirst().map(o -> o.rotulo()).orElse(c.campo());
        String ag = switch (c.agregacao()) {
            case CONTAGEM -> "Quantidade";
            case SOMA -> "Soma";
            case MEDIA -> "M\u00e9dia";
            case MINIMO -> "M\u00ednimo";
            case MAXIMO -> "M\u00e1ximo";
        };
        return ag + campo + " em " + d.rotulo() + " por " + dim
                + (c.filtroDimensao() == null ? "" : " (" + c.filtroDimensao() + " = " + c.filtroValor() + ")")
                + (c.dataInicio() == null ? "" : " desde " + c.dataInicio())
                + (c.dataFim() == null ? "" : " at\u00e9 " + c.dataFim());
    }

    private static Agregacao agregacao(String s) {
        try {
            return s == null ? null : Agregacao.valueOf(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String texto(JsonNode n, String k) {
        JsonNode v = n.get(k);
        return v == null || v.isNull() || v.asText().isBlank() || "null".equals(v.asText()) ? null : v.asText();
    }

    private static LocalDate data(JsonNode n, String k) {
        String v = texto(n, k);
        try {
            return v == null ? null : LocalDate.parse(v.length() > 10 ? v.substring(0, 10) : v);
        } catch (Exception e) {
            return null;
        }
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
