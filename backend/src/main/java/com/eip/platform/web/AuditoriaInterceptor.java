package com.eip.platform.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Trilha de Auditoria automatica: toda requisicao que altera dados no BFF (POST, PUT, PATCH, DELETE) e todo download
 * de relatorio (GET .csv/.pdf/.xlsx ou /relatorio, /exportar) e registrado com usuario, Tenant, IP, navegador, status e
 * duracao. Notificacoes e autenticacao ficam de fora (login vai para {@code security_event}).
 */
@Configuration
public class AuditoriaInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private static final String INICIO = AuditoriaInterceptor.class.getName() + ".inicio";
    private static final Pattern UUID_RE = Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
    private static final List<String> IGNORAR = List.of("/bff/notificacoes", "/bff/auth", "/bff/session", "/bff/public",
            "/bff/me", "/bff/access");
    private static final Map<String, String> MODULOS = Map.ofEntries(Map.entry("clientes", "CRM"), Map.entry("crm", "CRM"),
            Map.entry("supply-chain", "SUPPLY_CHAIN"), Map.entry("esg", "ESG"), Map.entry("compliance", "COMPLIANCE"),
            Map.entry("logistica", "LOGISTICA"), Map.entry("financeiro", "FINANCEIRO"), Map.entry("bi", "ANALYTICS"),
            Map.entry("relatorios", "RELATORIOS"), Map.entry("automacao", "AUTOMACAO"), Map.entry("construtor", "CONSTRUTOR"),
            Map.entry("admin", "ADMIN"), Map.entry("integracoes", "INTEGRACOES"), Map.entry("documentos", "DOCUMENTOS"),
            Map.entry("customs", "DOCUMENTOS"), Map.entry("exportacoes", "EXPORTACOES"), Map.entry("export", "EXPORTACOES"),
            Map.entry("produtos", "PRODUTOS"), Map.entry("conhecimento", "CONHECIMENTO"), Map.entry("marketplace", "MARKETPLACE"),
            Map.entry("ai", "IA"), Map.entry("command-center", "COMMAND_CENTER"), Map.entry("rentabilidade", "FINANCEIRO"),
            Map.entry("cms", "ADMIN"), Map.entry("super-admin", "SUPER_ADMIN"), Map.entry("configuracoes", "ADMIN"));

    private final ObjectProvider<RegistroAuditoria> registro;

    public AuditoriaInterceptor(ObjectProvider<RegistroAuditoria> registro) {
        this.registro = registro;
    }

    @Override
    public void addInterceptors(InterceptorRegistry r) {
        r.addInterceptor(this).addPathPatterns("/bff/**");
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) {
        req.setAttribute(INICIO, System.nanoTime());
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest req, HttpServletResponse res, Object handler, Exception ex) {
        try {
            String metodo = req.getMethod().toUpperCase(Locale.ROOT);
            String caminho = req.getRequestURI();
            if (!auditavel(metodo, caminho)) {
                return;
            }
            OrganizationContext ctx = OrganizationContextHolder.currentOrNull();
            RegistroAuditoria r = registro.getIfAvailable();
            if (ctx == null || r == null) {
                return;
            }
            Object ini = req.getAttribute(INICIO);
            long ms = ini instanceof Long l ? (System.nanoTime() - l) / 1_000_000 : 0;
            Classificacao c = classificar(metodo, caminho);
            int status = ex != null && res.getStatus() < 400 ? 500 : res.getStatus();
            String desc = c.acaoRotulo() + " em " + c.entidade().replace('-', ' ') + (status >= 400 ? " (falhou: HTTP " + status + ")" : "");
            r.registrar(new RegistroAuditoria.Evento(ctx.organizationId().value(), ctx.userId(), c.acao(), c.modulo(), c.entidade(),
                    c.entidadeId(), desc, metodo, limitar(caminho, 300), status, ip(req), limitar(req.getHeader("User-Agent"), 300), ms,
                    MDC.get("correlationId")));
        } catch (RuntimeException e) {
            // auditoria nunca interrompe a resposta
        }
    }

    static boolean auditavel(String metodo, String caminho) {
        if (caminho == null || !caminho.startsWith("/bff/") || IGNORAR.stream().anyMatch(caminho::startsWith)) {
            return false;
        }
        if ("GET".equals(metodo)) {
            String c = caminho.toLowerCase(Locale.ROOT);
            return c.endsWith(".csv") || c.endsWith(".pdf") || c.endsWith(".xlsx") || c.contains("/exportar");
        }
        return "POST".equals(metodo) || "PUT".equals(metodo) || "PATCH".equals(metodo) || "DELETE".equals(metodo);
    }

    record Classificacao(String acao, String acaoRotulo, String modulo, String entidade, String entidadeId) {
    }

    static Classificacao classificar(String metodo, String caminho) {
        String[] seg = caminho.substring("/bff/".length()).split("/");
        String modulo = MODULOS.getOrDefault(seg.length > 0 ? seg[0] : "", seg.length > 0 ? seg[0].toUpperCase(Locale.ROOT) : "BFF");
        List<String> nomes = new ArrayList<>();
        String id = null;
        for (String s : seg) {
            if (UUID_RE.matcher(s).matches()) {
                id = s;
            } else if (!s.isBlank()) {
                nomes.add(s);
            }
        }
        String ultimo = nomes.isEmpty() ? "" : nomes.get(nomes.size() - 1).toLowerCase(Locale.ROOT);
        String todo = caminho.toLowerCase(Locale.ROOT);
        String acao;
        if ("GET".equals(metodo) || todo.contains("/exportar") || todo.contains("relatorio.")) {
            acao = "EXPORTACAO";
        } else if ("DELETE".equals(metodo)) {
            acao = "EXCLUSAO";
        } else if ("PUT".equals(metodo) || "PATCH".equals(metodo)) {
            acao = "ATUALIZACAO";
        } else if (todo.contains("/ia/") || todo.contains("/ocr") || ultimo.equals("perguntar") || ultimo.equals("planejar")
                || ultimo.equals("gerar") || ultimo.equals("simular")) {
            acao = "IA";
        } else if (ultimo.startsWith("aprov")) {
            acao = "APROVACAO";
        } else if (ultimo.startsWith("rejeit") || ultimo.startsWith("reprov")) {
            acao = "REJEICAO";
        } else if (ultimo.startsWith("assin")) {
            acao = "ASSINATURA";
        } else if (ultimo.startsWith("import") || ultimo.contains("upload")) {
            acao = "IMPORTACAO";
        } else if (ultimo.startsWith("execut") || ultimo.startsWith("testar") || ultimo.startsWith("sincron")) {
            acao = "EXECUCAO";
        } else if (ultimo.contains("credenc") || ultimo.contains("token") || ultimo.contains("senha") || ultimo.contains("mfa")) {
            acao = "SEGURANCA";
        } else if (id != null) {
            acao = "ATUALIZACAO";
        } else {
            acao = "CRIACAO";
        }
        String entidade = nomes.size() >= 2 ? nomes.get(1).replaceAll("\\.(csv|pdf|xlsx)$", "") : modulo.toLowerCase(Locale.ROOT);
        Map<String, String> rot = Map.ofEntries(Map.entry("EXPORTACAO", "Exporta\u00e7\u00e3o de relat\u00f3rio"),
                Map.entry("EXCLUSAO", "Exclus\u00e3o"), Map.entry("ATUALIZACAO", "Atualiza\u00e7\u00e3o"), Map.entry("IA", "Uso de IA"),
                Map.entry("APROVACAO", "Aprova\u00e7\u00e3o"), Map.entry("REJEICAO", "Rejei\u00e7\u00e3o"), Map.entry("ASSINATURA", "Assinatura"),
                Map.entry("IMPORTACAO", "Importa\u00e7\u00e3o"), Map.entry("EXECUCAO", "Execu\u00e7\u00e3o"),
                Map.entry("SEGURANCA", "Altera\u00e7\u00e3o de seguran\u00e7a"), Map.entry("CRIACAO", "Cria\u00e7\u00e3o"));
        return new Classificacao(acao, rot.get(acao), modulo, limitar(entidade, 60), id == null ? null : UUID.fromString(id).toString());
    }

    private static String ip(HttpServletRequest req) {
        String f = req.getHeader("X-Forwarded-For");
        String ip = f != null && !f.isBlank() ? f.split(",")[0].trim() : req.getRemoteAddr();
        return limitar(ip, 64);
    }

    private static String limitar(String s, int n) {
        return s == null ? null : s.length() > n ? s.substring(0, n) : s;
    }

}
