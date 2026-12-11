package com.eip.modules.superadmin.application;

import com.eip.modules.superadmin.domain.model.ProductEventName;
import com.eip.modules.superadmin.domain.port.out.SaasPainelPort;
import com.eip.platform.validation.Campos;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Eventos de produto cross-tenant (somente leitura). Eventos de negocio sao derivados das tabelas de origem
 * (organizacao, assinatura, fatura, produto, cliente, exportacao, documento e uso de IA), entao refletem o historico
 * real sem depender de instrumentacao; {@code product_event} complementa com eventos de interface.
 */
@Service
public class EventosProdutoService {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    public static final int LIMITE = 500;
    static final Map<String, String> ROTULOS = new LinkedHashMap<>();
    private static final Map<String, String> OPERACOES_IA = Map.ofEntries(Map.entry("NCM_CLASSIFICATION", "Classifica\u00e7\u00e3o NCM"),
            Map.entry("CHAT", "Assistente de IA"), Map.entry("RISK_ANALYSIS", "An\u00e1lise de risco"),
            Map.entry("DOCUMENT_SUMMARY", "Resumo de documento"), Map.entry("TRANSLATION", "Tradu\u00e7\u00e3o IA"),
            Map.entry("DOCUMENT_EXTRACTION", "Extra\u00e7\u00e3o de documento"), Map.entry("OCR_DOCUMENT", "OCR de documento"),
            Map.entry("TRANSPORT_SIMULATION", "Simula\u00e7\u00e3o de transporte"),
            Map.entry("EXPORT_NL_CREATION", "Exporta\u00e7\u00e3o criada por IA"));

    static {
        ROTULOS.put("AI_USED", "IA utilizada");
        ROTULOS.put("PLAN_VIEWED", "Plano visualizado");
        ROTULOS.put("DOCUMENT_GENERATED", "Documento gerado");
        ROTULOS.put("PRODUCT_CREATED", "Produto criado");
        ROTULOS.put("SIGNUP_STARTED", "Cadastro iniciado");
        ROTULOS.put("CUSTOMER_CREATED", "Cliente criado");
        ROTULOS.put("EXPORT_CREATED", "Exporta\u00e7\u00e3o criada");
        ROTULOS.put("SIGNUP_COMPLETED", "Cadastro conclu\u00eddo");
        ROTULOS.put("CHECKOUT_STARTED", "Checkout iniciado");
        ROTULOS.put("CHECKOUT_COMPLETED", "Pagamento confirmado");
        ROTULOS.put("ONBOARDING_STARTED", "Assinatura iniciada");
        ROTULOS.put("FIRST_EXPORT_CREATED", "Primeira exporta\u00e7\u00e3o");
    }

    public record Evento(OffsetDateTime quando, UUID orgId, String empresa, String evento, String rotulo, String detalhe,
            String usuario) {
    }

    public record Tipo(String evento, String rotulo, long total) {
    }

    public record Resumo(long total, String maisFrequente, String maisFrequenteRotulo, long tenantsAtivos, long primeirasExportacoes,
            List<Tipo> porTipo, int dias) {
    }

    private final SaasPainelPort port;

    public EventosProdutoService(SaasPainelPort port) {
        this.port = port;
    }

    public List<Tipo> tipos() {
        List<Tipo> l = new ArrayList<>();
        ROTULOS.forEach((k, v) -> l.add(new Tipo(k, v, 0)));
        return l;
    }

    public Resumo resumo(int dias) {
        int d = dias(dias);
        OffsetDateTime desde = OffsetDateTime.now(FUSO).minusDays(d);
        Map<String, Long> cont = port.contagemEventos(desde);
        List<Tipo> porTipo = cont.entrySet().stream().map(e -> new Tipo(e.getKey(), rotulo(e.getKey()), e.getValue()))
                .sorted(Comparator.comparingLong(Tipo::total).reversed()).toList();
        long total = porTipo.stream().mapToLong(Tipo::total).sum();
        Tipo top = porTipo.isEmpty() ? null : porTipo.get(0);
        return new Resumo(total, top == null ? null : top.evento(), top == null ? null : top.rotulo(), port.tenantsComEventos(desde),
                cont.getOrDefault("FIRST_EXPORT_CREATED", 0L), porTipo, d);
    }

    public List<Evento> eventos(int dias, String tipo, String q) {
        OffsetDateTime desde = OffsetDateTime.now(FUSO).minusDays(dias(dias));
        String t = Campos.vazio(tipo) ? null : tipo.trim().toUpperCase(java.util.Locale.ROOT);
        if (t != null) {
            try {
                ProductEventName.valueOf(t);
            } catch (IllegalArgumentException e) {
                t = null;
            }
        }
        String busca = Campos.texto(q, 120);
        return port.eventos(desde, t, busca, LIMITE).stream().map(e -> new Evento(e.quando(), e.orgId(), e.empresa(), e.evento(),
                rotulo(e.evento()), detalhe(e.detalhe()), e.usuario())).toList();
    }

    static int dias(int dias) {
        return dias == 7 || dias == 90 ? dias : 30;
    }

    static String rotulo(String evento) {
        return ROTULOS.getOrDefault(evento, evento);
    }

    /** Detalhe legivel: uso de IA vem como {@code AI|OPERACAO|tokens}; JSON de product_event vira texto curto. */
    static String detalhe(String bruto) {
        if (bruto == null) {
            return "";
        }
        if (bruto.startsWith("AI|")) {
            String[] p = bruto.split("\\|", 3);
            String op = p.length > 1 ? OPERACOES_IA.getOrDefault(p[1], p[1]) : "IA";
            String tokens = p.length > 2 && !p[2].isBlank() && !"0".equals(p[2]) ? " \u2022 " + p[2] + " tokens" : "";
            return op + tokens;
        }
        String s = bruto.trim();
        if (s.startsWith("{")) {
            s = s.replaceAll("[{}\"]", "").replace(",", " \u2022 ").replace(":", ": ");
        }
        return s.length() > 200 ? s.substring(0, 200) + "\u2026" : s;
    }
}
