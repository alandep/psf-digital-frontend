package com.eip.modules.configuracoes.domain;

import java.util.List;
import java.util.Optional;

/**
 * Catalogo fechado das Configuracoes do Sistema. Cada item informa onde e aplicado ({@code aplicadoEm}); itens INFO
 * sao somente leitura (mostram o comportamento fixo da plataforma). Nao ha configuracao sem efeito.
 */
public final class CatalogoConfiguracoes {

    public enum Tipo { BOOLEANO, INTEIRO, OPCAO, INFO }

    public record Categoria(String codigo, String rotulo, String descricao, String icone) {
    }

    public record Item(String chave, String categoria, String rotulo, String descricao, Tipo tipo, String padrao, Integer minimo,
            Integer maximo, List<String> opcoes, String aplicadoEm, String rota) {
    }

    public static final List<Categoria> CATEGORIAS = List.of(
            new Categoria("GERAL", "Geral", "Configura\u00e7\u00f5es gerais da plataforma", "settings"),
            new Categoria("SEGURANCA", "Seguran\u00e7a", "Pol\u00edticas de seguran\u00e7a e sess\u00e3o", "security"),
            new Categoria("NOTIFICACOES", "Notifica\u00e7\u00f5es", "Canais de notifica\u00e7\u00e3o", "notifications"),
            new Categoria("INTEGRACOES", "Integra\u00e7\u00f5es", "APIs externas e webhooks", "hub"),
            new Categoria("DOCUMENTOS", "Documentos", "OCR e armazenamento de documentos", "description"),
            new Categoria("FINANCEIRO", "Financeiro", "Par\u00e2metros financeiros e cambiais", "account_balance"),
            new Categoria("LOGISTICA", "Log\u00edstica", "Transporte e embarques", "local_shipping"),
            new Categoria("IA", "Intelig\u00eancia Artificial", "Assistente de IA (Google Vertex AI)", "smart_toy"));

    public static final List<String> INCOTERMS = List.of("EXW", "FCA", "FAS", "FOB", "CFR", "CIF", "CPT", "CIP", "DAP", "DPU",
            "DDP");

    public static final List<Item> ITENS = List.of(
            new Item("geral.moeda_padrao", "GERAL", "Moeda Padr\u00e3o", "Moeda sugerida ao criar oportunidades.", Tipo.OPCAO,
                    "USD", null, null, List.of("USD", "EUR", "BRL", "CNY", "GBP", "JPY"),
                    "Valor inicial do campo Moeda em Nova Oportunidade.", null),
            new Item("seguranca.timeout_sessao_min", "SEGURANCA", "Timeout de Sess\u00e3o (min)",
                    "Tempo de inatividade antes de desconectar o usu\u00e1rio.", Tipo.INTEIRO, "30", 5, 480, List.of(),
                    "Encerramento autom\u00e1tico da sess\u00e3o por inatividade em todas as telas.", null),
            new Item("seguranca.auditoria", "SEGURANCA", "Trilha de Auditoria",
                    "Toda inclus\u00e3o, altera\u00e7\u00e3o, exclus\u00e3o, exporta\u00e7\u00e3o e uso de IA \u00e9 registrada com usu\u00e1rio, IP e data.",
                    Tipo.INFO, "Sempre ativa", null, null, List.of(), "Admin > Trilha de Auditoria.", "/home-logged/admin/auditoria"),
            new Item("notificacoes.email_habilitado", "NOTIFICACOES", "E-mail Habilitado",
                    "Enviar notifica\u00e7\u00f5es por e-mail.", Tipo.BOOLEANO, "true", null, null, List.of(),
                    "A\u00e7\u00e3o E-mail das regras de Automa\u00e7\u00e3o (desligado: a a\u00e7\u00e3o \u00e9 ignorada e registrada no hist\u00f3rico).",
                    "/home-logged/automacao/regras-ativas"),
            new Item("integracoes.webhook_timeout_seg", "INTEGRACOES", "Timeout de Webhook (seg)",
                    "Tempo m\u00e1ximo de espera dos webhooks de sa\u00edda.", Tipo.INTEIRO, "10", 3, 30, List.of(),
                    "A\u00e7\u00e3o Webhook das regras de Automa\u00e7\u00e3o.", null),
            new Item("integracoes.siscomex", "INTEGRACOES", "Portal \u00danico Siscomex",
                    "Credencial e testes de conex\u00e3o ficam na tela de Integra\u00e7\u00f5es.", Tipo.INFO, "Gerenciar credencial",
                    null, null, List.of(), "Consultas de DU-E e LPCO.", "/home-logged/integracoes/siscomex"),
            new Item("documentos.ocr_ativo", "DOCUMENTOS", "OCR de Documentos",
                    "Permitir \"Preencher com IA\" a partir de documentos enviados (Gemini).", Tipo.BOOLEANO, "true", null, null,
                    List.of(), "Upload de documentos para OCR em todas as telas de cadastro.", null),
            new Item("financeiro.fonte_cambio", "FINANCEIRO", "Fonte de C\u00e2mbio", "Cota\u00e7\u00f5es oficiais do Banco Central.",
                    Tipo.INFO, "BACEN PTAX", null, null, List.of(), "Cota\u00e7\u00f5es, gatilhos PTAX e relat\u00f3rios.",
                    "/home-logged/integracoes/status"),
            new Item("financeiro.meta_margem_pct", "FINANCEIRO", "Meta de Margem (%)",
                    "Margem m\u00ednima esperada por opera\u00e7\u00e3o.", Tipo.INTEIRO, "15", 0, 90, List.of(),
                    "Relat\u00f3rio de Rentabilidade (acima/abaixo da meta).", "/home-logged/relatorios/rentabilidade"),
            new Item("logistica.antecedencia_documentos_dias", "LOGISTICA", "Anteced\u00eancia de Documentos (dias)",
                    "Dias antes do ETD em que documentos incompletos viram risco.", Tipo.INTEIRO, "7", 1, 30, List.of(),
                    "Command Center: opera\u00e7\u00f5es com documentos pendentes ficam Em Risco.", "/home-logged/command-center"),
            new Item("ia.assistente_ativo", "IA", "Assistente IA Ativo",
                    "Usar a IA generativa (Vertex AI) para sugest\u00f5es, consultas e geradores.", Tipo.BOOLEANO, "true", null, null,
                    List.of(), "Preencher por texto, Pergunte \u00e0 Central, Data Explorer, geradores de dashboards, telas e regras "
                            + "(desligado: usam o planejamento local, sem IA).", null),
            new Item("ia.modelo", "IA", "Modelo de IA", "Modelo configurado para o Tenant.", Tipo.INFO, "Gemini (Vertex AI)", null,
                    null, List.of(), "Todas as funcionalidades de IA e OCR.", "/home-logged/ai-hub"));

    private CatalogoConfiguracoes() {
    }

    public static Optional<Item> item(String chave) {
        return ITENS.stream().filter(i -> i.chave().equals(chave)).findFirst();
    }

    /** Valor normalizado ou {@code null} se invalido para o item. */
    public static String validar(Item i, String valor) {
        String v = valor == null ? "" : valor.trim();
        return switch (i.tipo()) {
            case BOOLEANO -> "true".equalsIgnoreCase(v) || "false".equalsIgnoreCase(v) ? v.toLowerCase() : null;
            case INTEIRO -> {
                try {
                    int n = Integer.parseInt(v);
                    yield (i.minimo() != null && n < i.minimo()) || (i.maximo() != null && n > i.maximo()) ? null
                            : String.valueOf(n);
                } catch (NumberFormatException e) {
                    yield null;
                }
            }
            case OPCAO -> i.opcoes().contains(v) ? v : null;
            case INFO -> null;
        };
    }
}
