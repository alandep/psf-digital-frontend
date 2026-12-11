package com.eip.modules.marketplace.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Catalogo fechado de conectores do Marketplace. NATIVO = implementado no EIP (funciona hoje); PARCEIRO = no roadmap,
 * exibido como "Em breve" e com registro de interesse do Tenant. Nenhum conector parceiro simula funcionamento.
 */
public final class CatalogoConectores {

    public enum Tipo { NATIVO, PARCEIRO }

    /**
     * {@code provedorIntegracao}: provedor do modulo integration cujo status/credencial define o estado no Tenant;
     * nulo = recurso incluido no EIP (sempre ativo). {@code rota}: tela de configuracao ou uso.
     */
    public record Conector(String codigo, String nome, String categoria, String descricao, Tipo tipo,
            String provedorIntegracao, boolean exigeCredencial, String rota, String icone, LocalDate lancadoEm,
            List<String> recursos) {
    }

    public static final List<String> CATEGORIAS = List.of("ERP", "LOGISTICA", "FINANCEIRO", "COMPLIANCE", "ANALYTICS",
            "COMUNICACAO");

    public static final List<Conector> CONECTORES = List.of(
            new Conector("SISCOMEX", "Portal \u00danico Siscomex", "COMPLIANCE",
                    "Consulta de DU-E, LPCO e tratamento administrativo direto no Portal \u00danico.", Tipo.NATIVO, "SISCOMEX",
                    true, "/home-logged/integracoes/siscomex", "verified_user", LocalDate.of(2026, 6, 1),
                    List.of("Situa\u00e7\u00e3o da DU-E", "Consulta de LPCO", "Credencial criptografada por Tenant")),
            new Conector("MAPA", "MAPA \u2014 LPCO Agropecu\u00e1rio", "COMPLIANCE",
                    "Licen\u00e7as e certificados do Minist\u00e9rio da Agricultura via Portal \u00danico.", Tipo.NATIVO, "MAPA",
                    true, "/home-logged/integracoes/mapa", "agriculture", LocalDate.of(2026, 6, 1),
                    List.of("Modelos de LPCO", "Consulta por n\u00famero", "Usa a credencial do Siscomex")),
            new Conector("BACEN_PTAX", "Banco Central \u2014 PTAX", "FINANCEIRO",
                    "Cota\u00e7\u00f5es PTAX oficiais e hist\u00f3rico de moedas para c\u00e2mbio e relat\u00f3rios.", Tipo.NATIVO, "BACEN",
                    false, "/home-logged/integracoes/status", "account_balance", LocalDate.of(2026, 6, 1),
                    List.of("PTAX di\u00e1ria", "Hist\u00f3rico", "Gatilhos de automa\u00e7\u00e3o PTAX")),
            new Conector("SANCOES", "Listas de San\u00e7\u00f5es", "COMPLIANCE",
                    "Verifica\u00e7\u00e3o de clientes e fornecedores contra listas internacionais de san\u00e7\u00f5es.", Tipo.NATIVO,
                    null, false, "/home-logged/compliance/sancoes", "gpp_maybe", LocalDate.of(2026, 9, 1),
                    List.of("Screening de contrapartes", "Bloqueio autom\u00e1tico de exporta\u00e7\u00e3o", "Hist\u00f3rico")),
            new Conector("GCP_VERTEX_AI", "Google Vertex AI (Gemini)", "ANALYTICS",
                    "OCR de documentos, preenchimento por IA e geradores de dashboards e telas.", Tipo.NATIVO, null, false,
                    "/home-logged/ai-hub", "auto_awesome", LocalDate.of(2026, 6, 1),
                    List.of("OCR de documentos", "Preencher com IA", "Gerador de dashboards e telas")),
            new Conector("GCP_STORAGE", "Google Cloud Storage", "ANALYTICS",
                    "Armazenamento seguro dos documentos e anexos por Tenant.", Tipo.NATIVO, null, false,
                    "/home-logged/documentos/due", "cloud", LocalDate.of(2026, 6, 1),
                    List.of("Anexos de documentos", "Isolamento por Tenant")),
            new Conector("EMAIL", "E-mail transacional", "COMUNICACAO",
                    "Envio de alertas e notifica\u00e7\u00f5es por e-mail a partir das regras de automa\u00e7\u00e3o.", Tipo.NATIVO,
                    null, false, "/home-logged/automacao/criar-regra", "mail", LocalDate.of(2026, 6, 1),
                    List.of("A\u00e7\u00e3o EMAIL nas automa\u00e7\u00f5es")),
            new Conector("WEBHOOKS", "Webhooks (entrada e sa\u00edda)", "COMUNICACAO",
                    "Integre qualquer sistema: dispare regras por webhook e envie eventos HTTPS para seu ERP.", Tipo.NATIVO,
                    null, false, "/home-logged/automacao/criar-regra", "webhook", LocalDate.of(2026, 11, 1),
                    List.of("Webhook de entrada com token", "Webhook de sa\u00edda HTTPS", "Prote\u00e7\u00e3o SSRF")),
            new Conector("SAP_B1", "SAP Business One", "ERP", "Sincroniza\u00e7\u00e3o de pedidos, clientes e faturamento com o SAP B1.",
                    Tipo.PARCEIRO, null, true, null, "business", null, List.of()),
            new Conector("TOTVS_PROTHEUS", "TOTVS Protheus", "ERP", "Conector para os m\u00f3dulos fiscal e financeiro do Protheus.",
                    Tipo.PARCEIRO, null, true, null, "dns", null, List.of()),
            new Conector("MAERSK", "Maersk Track & Trace", "LOGISTICA", "Rastreamento de containers Maersk em tempo real.",
                    Tipo.PARCEIRO, null, true, null, "directions_boat", null, List.of()),
            new Conector("MSC", "MSC Tracking", "LOGISTICA", "Rastreamento de containers da MSC.", Tipo.PARCEIRO, null, true,
                    null, "directions_boat", null, List.of()),
            new Conector("CMA_CGM", "CMA CGM Tracking", "LOGISTICA", "Rastreamento de embarques CMA CGM.", Tipo.PARCEIRO, null,
                    true, null, "sailing", null, List.of()),
            new Conector("WHATSAPP", "WhatsApp Business API", "COMUNICACAO", "Notifica\u00e7\u00f5es e atendimento via WhatsApp Business.",
                    Tipo.PARCEIRO, null, true, null, "chat", null, List.of()),
            new Conector("DOCUSIGN", "DocuSign", "COMUNICACAO", "Assinatura digital de contratos e documentos.", Tipo.PARCEIRO,
                    null, true, null, "draw", null, List.of()),
            new Conector("POWER_BI", "Power BI Connector", "ANALYTICS", "Dados do EIP em dashboards Microsoft Power BI.",
                    Tipo.PARCEIRO, null, true, null, "bar_chart", null, List.of()),
            new Conector("RECEITA_FEDERAL", "Receita Federal \u2014 CNPJ", "COMPLIANCE", "Consulta cadastral de CNPJ para valida\u00e7\u00e3o de contrapartes.",
                    Tipo.PARCEIRO, null, true, null, "account_balance", null, List.of()),
            new Conector("ANVISA", "ANVISA", "COMPLIANCE", "Anu\u00eancias para produtos regulados pela ANVISA.", Tipo.PARCEIRO, null,
                    true, null, "health_and_safety", null, List.of()),
            new Conector("BANCO_CAMBIO", "Bancos \u2014 C\u00e2mbio e ACC/ACE", "FINANCEIRO", "Contrata\u00e7\u00e3o e acompanhamento de c\u00e2mbio com bancos parceiros.",
                    Tipo.PARCEIRO, null, true, null, "currency_exchange", null, List.of()));

    private CatalogoConectores() {
    }

    public static Optional<Conector> porCodigo(String codigo) {
        return CONECTORES.stream().filter(c -> c.codigo().equals(codigo)).findFirst();
    }
}
