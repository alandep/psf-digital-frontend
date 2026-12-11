package com.eip.platform.security;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Catalogo de telas governadas por perfis de acesso personalizados. Espelha
 * {@code src/services/catalogo-telas.ts} do frontend (mesmos ids e acoes). Telas fora do catalogo
 * nao sao governadas por perfil: seguem a regra operacional (liberadas, exceto admin/ e integracoes/).
 */
public final class CatalogoTelas {

    public static final List<String> CRUD = List.of("view", "create", "edit", "delete", "export");
    public static final List<String> REP = List.of("view", "export");
    public static final List<String> VIEW = List.of("view");

    /** Tela do catalogo. */
    public record Tela(String modulo, String id, List<String> acoes) {
    }

    private static final Map<String, Tela> TELAS;
    /** Ids usados nos endpoints do backend que correspondem a uma tela do catalogo. */
    static final Map<String, String> ALIASES = Map.of(
            "ai-operations/painel", "ai-operations/dashboard",
            "ai-operations/router", "ai-operations/dashboard",
            "crm/clientes", "clientes/visao-360",
            "crm/leads", "clientes/oportunidades",
            "crm/oportunidades", "clientes/oportunidades",
            "orders", "exportacoes/pedidos");

    static {
        Map<String, Tela> m = new LinkedHashMap<>();
        add(m, "dashboards", "dashboards/principal", REP, "dashboards/criar", CRUD, "dashboards/meus", CRUD,
                "dashboards/compartilhados", REP);
        add(m, "exportacoes", "exportacoes/gerenciar", CRUD, "exportacoes/pedidos", CRUD, "exportacoes/status", REP);
        add(m, "contratos", "contratos/ativos", CRUD, "contratos/novo", CRUD, "contratos/templates", CRUD);
        add(m, "produtos", "produtos/catalogo", CRUD, "produtos/ncm", CRUD, "produtos/certificacoes", CRUD);
        add(m, "lotes", "lotes/controle", CRUD, "lotes/rastreabilidade", REP);
        add(m, "documentos", "documentos/due", CRUD, "documentos/re", CRUD, "documentos/certificados", CRUD,
                "documentos/invoice", CRUD, "documentos/packing-list", CRUD, "documentos/bill-of-lading", CRUD);
        add(m, "logistica", "logistica/embarque", CRUD, "logistica/portos", CRUD, "logistica/transportadoras", CRUD,
                "logistica/navios", CRUD, "logistica/containers", CRUD);
        add(m, "financeiro", "financeiro/contas-receber", CRUD, "financeiro/cambio", CRUD, "financeiro/pagamentos", CRUD,
                "financeiro/trade-finance", CRUD, "financeiro/hedge", CRUD);
        add(m, "compliance", "compliance/licencas", CRUD, "compliance/regulamentacoes", CRUD,
                "compliance/due-diligence", CRUD, "compliance/sancoes", CRUD);
        add(m, "rentabilidade", "rentabilidade/analise", REP, "rentabilidade/simulador", REP, "rentabilidade/cenarios", CRUD);
        add(m, "integracoes", "integracoes/siscomex", CRUD, "integracoes/mapa", CRUD, "integracoes/status", REP);
        add(m, "automacao", "automacao/criar-regra", CRUD, "automacao/regras-ativas", CRUD, "automacao/historico", REP);
        add(m, "construtor", "construtor/nova-tela", CRUD, "construtor/minhas-telas", CRUD, "construtor/templates", CRUD);
        add(m, "clientes", "clientes/visao-360", CRUD, "clientes/contatos", CRUD, "clientes/oportunidades", CRUD);
        add(m, "supply-chain", "supply-chain/fornecedores", CRUD);
        add(m, "esg", "esg/sustentabilidade", REP);
        add(m, "ai-operations", "ai-operations/dashboard", REP);
        add(m, "command-center", "command-center", VIEW);
        add(m, "marketplace", "marketplace", VIEW);
        add(m, "analytics", "analytics/data-explorer", REP);
        add(m, "relatorios", "relatorios/exportacoes", REP, "relatorios/rentabilidade", REP, "relatorios/compliance", REP,
                "relatorios/logistica", REP);
        add(m, "admin", "admin/usuarios", CRUD, "admin/empresas", CRUD, "admin/configuracoes", CRUD, "admin/auditoria", REP,
                "admin/perfis-acesso", CRUD);
        TELAS = Collections.unmodifiableMap(m);
    }

    private CatalogoTelas() {
    }

    @SuppressWarnings("unchecked")
    private static void add(Map<String, Tela> m, String modulo, Object... pares) {
        for (int i = 0; i < pares.length; i += 2) {
            String id = (String) pares[i];
            m.put(id, new Tela(modulo, id, (List<String>) pares[i + 1]));
        }
    }

    public static Map<String, Tela> telas() {
        return TELAS;
    }

    public static int totalTelas() {
        return TELAS.size();
    }

    public static int totalPermissoes() {
        return TELAS.values().stream().mapToInt(t -> t.acoes().size()).sum();
    }

    /** Normaliza um screenId (aceita '_' do frontend e ids-alias do backend) para o id do catalogo. */
    public static String normalizar(String screenId) {
        String s = screenId == null ? "" : screenId.trim().replace('_', '/').replaceAll("^/+|/+$", "")
                .toLowerCase(Locale.ROOT);
        return ALIASES.getOrDefault(s, s);
    }

    /** Acao do endpoint para o vocabulario do catalogo ({@code validate} conta como {@code edit}). */
    public static String normalizarAcao(String acao) {
        String a = acao == null ? "" : acao.trim().toLowerCase(Locale.ROOT);
        return "validate".equals(a) ? "edit" : a;
    }

    public static boolean governada(String screenId) {
        return TELAS.containsKey(normalizar(screenId));
    }

    /** Todas as telas com todas as acoes. */
    public static Map<String, Set<String>> todas() {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        TELAS.values().forEach(t -> m.put(t.id(), new LinkedHashSet<>(t.acoes())));
        return m;
    }

    /** Telas operacionais (sem admin/ e integracoes/), somente {@code view}: regra dos papeis de leitura. */
    public static Map<String, Set<String>> somenteLeitura() {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        TELAS.values().stream().filter(t -> !t.id().startsWith("admin/") && !t.id().startsWith("integracoes/"))
                .forEach(t -> m.put(t.id(), new LinkedHashSet<>(List.of("view"))));
        return m;
    }

    /** Telas operacionais (tudo, exceto admin/ e integracoes/), com todas as acoes. */
    public static Map<String, Set<String>> operacional() {
        Map<String, Set<String>> m = new LinkedHashMap<>();
        TELAS.values().stream().filter(t -> !t.id().startsWith("admin/") && !t.id().startsWith("integracoes/"))
                .forEach(t -> m.put(t.id(), new LinkedHashSet<>(t.acoes())));
        return m;
    }
}
