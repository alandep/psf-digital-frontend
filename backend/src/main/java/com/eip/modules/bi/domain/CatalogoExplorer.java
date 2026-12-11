package com.eip.modules.bi.domain;

import java.util.List;
import java.util.Optional;

/**
 * Catalogo fechado do Data Explorer: datasets, dimensoes de agrupamento e campos numericos. A consulta e sempre
 * montada a partir destes codigos (o SQL vive no adapter); nada digitado pelo usuario ou pela IA vira SQL.
 */
public final class CatalogoExplorer {

    public enum Agregacao { CONTAGEM, SOMA, MEDIA, MINIMO, MAXIMO }

    public record Opcao(String codigo, String rotulo) {
    }

    /** {@code campoData}: rotulo da data usada pelo filtro de periodo. */
    public record Dataset(String codigo, String rotulo, String descricao, String campoData, List<Opcao> dimensoes,
            List<Opcao> campos) {

        public boolean temDimensao(String c) {
            return dimensoes.stream().anyMatch(d -> d.codigo().equals(c));
        }

        public boolean temCampo(String c) {
            return campos.stream().anyMatch(d -> d.codigo().equals(c));
        }
    }

    /** Consulta validada. {@code campo} nulo so com CONTAGEM. Filtro opcional de igualdade em uma dimensao. */
    public record Consulta(String dataset, String dimensao, Agregacao agregacao, String campo, String filtroDimensao,
            String filtroValor, java.time.LocalDate dataInicio, java.time.LocalDate dataFim, Integer limite) {
    }

    public record Rapida(String id, String titulo, String descricao, String icone, Consulta consulta) {
    }

    public static final List<Dataset> DATASETS = List.of(
            new Dataset("EXPORTACOES", "Exporta\u00e7\u00f5es", "Exporta\u00e7\u00f5es n\u00e3o canceladas", "Data de cria\u00e7\u00e3o",
                    List.of(new Opcao("PAIS_DESTINO", "Pa\u00eds Destino"), new Opcao("CLIENTE", "Cliente"),
                            new Opcao("PRODUTO", "Produto principal"), new Opcao("STATUS", "Status"),
                            new Opcao("INCOTERM", "Incoterm"), new Opcao("MOEDA", "Moeda"), new Opcao("MES", "M\u00eas")),
                    List.of(new Opcao("VALOR", "Valor FOB/total"), new Opcao("CUSTO", "Custo total"),
                            new Opcao("MARGEM", "Margem (valor \u2212 custo)"))),
            new Dataset("EMBARQUES", "Embarques", "Embarques n\u00e3o cancelados", "ETD",
                    List.of(new Opcao("ARMADOR", "Armador"), new Opcao("PORTO_ORIGEM", "Porto de origem"),
                            new Opcao("PORTO_DESTINO", "Porto de destino"), new Opcao("STATUS", "Status"),
                            new Opcao("MODAL", "Modal"), new Opcao("MES", "M\u00eas do ETD")),
                    List.of(new Opcao("FRETE", "Frete"), new Opcao("SEGURO", "Seguro"),
                            new Opcao("TAXAS_PORTUARIAS", "Taxas portu\u00e1rias"), new Opcao("QUANTIDADE", "Quantidade"))),
            new Dataset("FINANCEIRO", "Financeiro", "Recebimentos e pagamentos n\u00e3o cancelados", "Vencimento",
                    List.of(new Opcao("MOEDA", "Moeda"), new Opcao("TIPO", "Tipo"), new Opcao("STATUS", "Status"),
                            new Opcao("CONTRAPARTE", "Contraparte"), new Opcao("MES", "M\u00eas do vencimento")),
                    List.of(new Opcao("VALOR", "Valor"))));

    public static final List<Rapida> RAPIDAS = List.of(
            new Rapida("TOP_DESTINOS", "Top Destinos por Valor FOB", "Exporta\u00e7\u00f5es agrupadas por pa\u00eds de destino",
                    "public", new Consulta("EXPORTACOES", "PAIS_DESTINO", Agregacao.SOMA, "VALOR", null, null, null, null, 20)),
            new Rapida("EMBARQUES_ARMADOR", "Embarques por Armador", "Log\u00edstica agrupada por armador", "directions_boat",
                    new Consulta("EMBARQUES", "ARMADOR", Agregacao.CONTAGEM, null, null, null, null, null, 20)),
            new Rapida("RECEITAS_MOEDA", "Receitas por Moeda", "Financeiro agrupado por moeda", "currency_exchange",
                    new Consulta("FINANCEIRO", "MOEDA", Agregacao.SOMA, "VALOR", "TIPO", "RECEBIMENTO", null, null, 20)),
            new Rapida("CLIENTES_VALOR", "Top Clientes", "Valor exportado por cliente", "groups",
                    new Consulta("EXPORTACOES", "CLIENTE", Agregacao.SOMA, "VALOR", null, null, null, null, 10)),
            new Rapida("EVOLUCAO_MENSAL", "Evolu\u00e7\u00e3o mensal", "Valor exportado m\u00eas a m\u00eas", "show_chart",
                    new Consulta("EXPORTACOES", "MES", Agregacao.SOMA, "VALOR", null, null, null, null, 24)),
            new Rapida("FRETE_ROTA", "Frete m\u00e9dio por destino", "Custo m\u00e9dio de frete por porto de destino", "local_shipping",
                    new Consulta("EMBARQUES", "PORTO_DESTINO", Agregacao.MEDIA, "FRETE", null, null, null, null, 20)));

    private CatalogoExplorer() {
    }

    public static Optional<Dataset> dataset(String codigo) {
        return DATASETS.stream().filter(d -> d.codigo().equals(codigo)).findFirst();
    }
}
