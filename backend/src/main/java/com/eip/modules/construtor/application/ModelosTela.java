package com.eip.modules.construtor.application;

import java.util.List;

import com.eip.modules.construtor.domain.DefinicaoTela.CampoBruto;

/** Cinco modelos didaticos de telas comuns em exportacao (Requisito 32.5). Somente codigo, sem seed no banco. */
final class ModelosTela {

    record Modelo(String id, String nome, String descricao, String icone, String prompt, List<CampoBruto> campos,
            List<String> colunas, List<String> palavras) {
    }

    private ModelosTela() {
    }

    private static CampoBruto c(String chave, String rotulo, String tipo, boolean obrig) {
        return new CampoBruto(chave, rotulo, tipo, obrig, 1, null, null, null, null);
    }

    private static CampoBruto ref(String chave, String rotulo, String fonte, boolean obrig) {
        return new CampoBruto(chave, rotulo, "REFERENCIA", obrig, 1, fonte, null, null, null);
    }

    private static CampoBruto sel(String chave, String rotulo, boolean obrig, String... opcoes) {
        return new CampoBruto(chave, rotulo, "SELECAO", obrig, 1, null, List.of(opcoes), null, null);
    }

    private static CampoBruto longo(String chave, String rotulo, boolean obrig) {
        return new CampoBruto(chave, rotulo, "TEXTO_LONGO", obrig, 2, null, null, null, null);
    }

    static final List<Modelo> MODELOS = List.of(
            new Modelo("cadastro-importador", "Cadastro de Importador", "Dados do cliente no exterior e condi\u00e7\u00f5es comerciais.",
                    "person_add", "Preciso de uma tela para cadastrar importadores com raz\u00e3o social, tax ID, pa\u00eds, contato, "
                            + "incoterm preferido, moeda e limite de cr\u00e9dito.",
                    List.of(c("razaoSocial", "Raz\u00e3o social", "TEXTO", true), c("taxId", "Tax ID / VAT", "TEXTO", true),
                            ref("pais", "Pa\u00eds", "PAIS", true), c("cidade", "Cidade", "TEXTO", false),
                            c("email", "E-mail", "EMAIL", true), c("telefone", "Telefone", "TELEFONE", false),
                            ref("incotermPreferido", "Incoterm preferido", "INCOTERM", false),
                            ref("moeda", "Moeda", "MOEDA", false), c("limiteCredito", "Limite de cr\u00e9dito", "MOEDA", false),
                            longo("observacoes", "Observa\u00e7\u00f5es", false)),
                    List.of("razaoSocial", "pais", "email", "incotermPreferido", "limiteCredito"),
                    List.of("importador", "cliente", "comprador", "cadastro", "tax")),
            new Modelo("pedido-exportacao", "Pedido de Exporta\u00e7\u00e3o", "Pedido do cliente com produto, quantidades e entrega.",
                    "receipt_long", "Quero registrar pedidos de exporta\u00e7\u00e3o com cliente, produto, quantidade, unidade, pre\u00e7o, "
                            + "moeda, incoterm, portos, pa\u00eds de destino e data de entrega.",
                    List.of(ref("cliente", "Cliente", "CLIENTE", true), ref("produto", "Produto", "PRODUTO", true),
                            c("quantidade", "Quantidade", "NUMERO", true), ref("unidade", "Unidade", "UNIDADE", true),
                            c("precoUnitario", "Pre\u00e7o unit\u00e1rio", "MOEDA", true), ref("moeda", "Moeda", "MOEDA", true),
                            ref("incoterm", "Incoterm", "INCOTERM", true), ref("portoEmbarque", "Porto de embarque", "PORTO", false),
                            ref("portoDestino", "Porto de destino", "PORTO", false), ref("paisDestino", "Pa\u00eds de destino", "PAIS", true),
                            c("dataEntrega", "Data de entrega", "DATA", true), longo("observacoes", "Observa\u00e7\u00f5es", false)),
                    List.of("cliente", "produto", "quantidade", "incoterm", "dataEntrega"),
                    List.of("pedido", "venda", "proforma", "ordem", "quantidade", "preco")),
            new Modelo("checklist-documentos", "Checklist de Documentos", "Controle dos documentos de cada exporta\u00e7\u00e3o.",
                    "fact_check", "Monte um checklist de documentos de embarque por exporta\u00e7\u00e3o com tipo de documento, status, "
                            + "respons\u00e1vel, prazo e confer\u00eancia.",
                    List.of(ref("exportacao", "Exporta\u00e7\u00e3o", "EXPORTACAO", true),
                            sel("documento", "Documento", true, "Commercial Invoice", "Packing List", "Bill of Lading",
                                    "Certificado de Origem", "Certificado Fitossanit\u00e1rio", "DU-E"),
                            sel("status", "Status", true, "Pendente", "Em elabora\u00e7\u00e3o", "Emitido", "Enviado ao cliente"),
                            c("responsavel", "Respons\u00e1vel", "TEXTO", false), c("prazo", "Prazo", "DATA", true),
                            c("conferido", "Conferido", "BOOLEANO", false), longo("observacoes", "Observa\u00e7\u00f5es", false)),
                    List.of("exportacao", "documento", "status", "prazo", "conferido"),
                    List.of("documento", "checklist", "invoice", "certificado", "conferencia")),
            new Modelo("controle-embarque", "Controle de Embarque", "Booking, portos, datas e status do embarque.",
                    "directions_boat", "Crie uma tela de controle de embarque com exporta\u00e7\u00e3o, transportadora, booking, portos de "
                            + "origem e destino, ETD, ETA, containers, peso, frete e status.",
                    List.of(ref("exportacao", "Exporta\u00e7\u00e3o", "EXPORTACAO", true),
                            ref("transportadora", "Transportadora", "TRANSPORTADORA", false),
                            c("booking", "Booking", "TEXTO", true), ref("portoOrigem", "Porto de origem", "PORTO", true),
                            ref("portoDestino", "Porto de destino", "PORTO", true), c("etd", "ETD", "DATA", true),
                            c("eta", "ETA", "DATA", false), c("containers", "Containers", "NUMERO", false),
                            c("pesoBrutoKg", "Peso bruto (kg)", "NUMERO", false), c("frete", "Frete", "MOEDA", false),
                            sel("status", "Status", true, "Booking confirmado", "Carregado", "Em tr\u00e2nsito",
                                    "Chegou ao destino", "Entregue")),
                    List.of("exportacao", "booking", "portoDestino", "etd", "status"),
                    List.of("embarque", "booking", "navio", "porto", "etd", "eta", "container", "frete")),
            new Modelo("registro-ocorrencia", "Registro de Ocorr\u00eancia", "Atrasos, avarias e n\u00e3o conformidades com a\u00e7\u00e3o corretiva.",
                    "report", "Preciso registrar ocorr\u00eancias das exporta\u00e7\u00f5es: tipo, gravidade, data, descri\u00e7\u00e3o, a\u00e7\u00e3o "
                            + "corretiva, prazo e se foi resolvida.",
                    List.of(ref("exportacao", "Exporta\u00e7\u00e3o", "EXPORTACAO", false), ref("cliente", "Cliente", "CLIENTE", false),
                            c("dataOcorrencia", "Data da ocorr\u00eancia", "DATA", true),
                            sel("tipo", "Tipo", true, "Atraso", "Avaria", "Diverg\u00eancia documental",
                                    "Reclama\u00e7\u00e3o de qualidade", "Exig\u00eancia aduaneira"),
                            sel("gravidade", "Gravidade", true, "Baixa", "M\u00e9dia", "Alta", "Cr\u00edtica"),
                            longo("descricao", "Descri\u00e7\u00e3o", true), longo("acaoCorretiva", "A\u00e7\u00e3o corretiva", false),
                            c("prazoResolucao", "Prazo de resolu\u00e7\u00e3o", "DATA", false), c("resolvido", "Resolvido", "BOOLEANO", false)),
                    List.of("dataOcorrencia", "tipo", "gravidade", "exportacao", "resolvido"),
                    List.of("ocorrencia", "nao conformidade", "avaria", "atraso", "reclamacao", "incidente")));
}
