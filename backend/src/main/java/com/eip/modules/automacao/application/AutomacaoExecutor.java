package com.eip.modules.automacao.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.automacao.domain.AutomacaoPort;
import com.eip.modules.automacao.domain.AutomacaoPort.Alvo;
import com.eip.modules.automacao.domain.AutomacaoPort.NovaExecucao;
import com.eip.modules.automacao.domain.AutomacaoPort.Regra;
import com.eip.modules.automacao.domain.CatalogoAutomacao;
import com.eip.modules.automacao.domain.CatalogoAutomacao.Acao;
import com.eip.modules.automacao.domain.CatalogoAutomacao.Condicao;
import com.eip.modules.automacao.domain.CatalogoAutomacao.ConfigGatilho;
import com.eip.modules.automacao.domain.CatalogoAutomacao.Gatilho;
import com.eip.modules.automacao.domain.WebhookSaidaPort;
import com.eip.modules.compliance.api.ExportacaoBloqueadaPort;
import com.eip.modules.integration.api.PtaxLookupApi;
import com.eip.platform.mail.EmailSender;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Executa uma regra no Tenant ja vinculado ao contexto: avalia o fato sobre dados reais, filtra novos casos (gatilho
 * EVENTO), executa as acoes, grava a execucao e reagenda. Falha em uma acao nao impede as demais (status PARCIAL);
 * tres falhas seguidas passam a regra para ERRO e geram notificacao.
 */
@Service
public class AutomacaoExecutor {

    /** Configuracoes do Tenant (opcional nos testes). */
    private com.eip.platform.config.ConfiguracoesTenant configuracoes;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setConfiguracoes(com.eip.platform.config.ConfiguracoesTenant c) {
        this.configuracoes = c;
    }

    private static final Logger LOG = LoggerFactory.getLogger(AutomacaoExecutor.class);
    static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    static final int LIMITE_FALHAS = 3;
    static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_ITENS_TEXTO = 10;

    private final AutomacaoPort port;
    private final ExportacaoBloqueadaPort bloqueadas;
    private final PtaxLookupApi ptax;
    private final EmailSender email;
    private final WebhookSaidaPort webhook;
    private final Clock clock;

    @Autowired
    public AutomacaoExecutor(AutomacaoPort port, ExportacaoBloqueadaPort bloqueadas, PtaxLookupApi ptax,
            EmailSender email, WebhookSaidaPort webhook) {
        this(port, bloqueadas, ptax, email, webhook, Clock.system(FUSO));
    }

    public AutomacaoExecutor(AutomacaoPort port, ExportacaoBloqueadaPort bloqueadas, PtaxLookupApi ptax,
            EmailSender email, WebhookSaidaPort webhook, Clock clock) {
        this.port = port;
        this.bloqueadas = bloqueadas;
        this.ptax = ptax;
        this.email = email;
        this.webhook = webhook;
        this.clock = clock;
    }

    public record Resultado(String status, int entidades, String resumo, String erro, List<Alvo> alvos) {
    }

    /** Somente avalia a condicao (Simular), sem acoes, sem gravar execucao. */
    @Transactional(readOnly = true)
    public List<Alvo> simular(UUID org, Condicao c) {
        return avaliar(org, c, LocalDate.now(clock));
    }

    @Transactional
    public Resultado executar(UUID org, UUID regraId, String origem, String payload) {
        Instant inicio = Instant.now(clock);
        long t0 = System.nanoTime();
        Regra r = port.porId(org, regraId).orElse(null);
        if (r == null) {
            port.desagendar(regraId);
            return new Resultado("FALHA", 0, null, "Regra n\u00e3o encontrada", List.of());
        }
        ConfigGatilho g;
        Condicao c;
        List<Acao> acoes;
        try {
            g = JSON.readValue(r.gatilhoJson(), ConfigGatilho.class);
            c = JSON.readValue(r.condicaoJson(), Condicao.class);
            acoes = JSON.readValue(r.acoesJson(), new TypeReference<List<Acao>>() {
            });
        } catch (Exception e) {
            return gravar(org, r, null, origem, inicio, t0, "FALHA", 0, null, "Defini\u00e7\u00e3o da regra corrompida", List.of());
        }
        if ("AGENDADA".equals(origem) && (g.tipo() == Gatilho.EVENTO || g.tipo() == Gatilho.CONDICAO)) {
            origem = "MONITOR";
        }
        if (!"MANUAL".equals(origem) && !"ATIVA".equals(r.status())) {
            reagendar(org, r, g);
            return new Resultado("SEM_ALVOS", 0, "Regra n\u00e3o ativa", null, List.of());
        }
        List<Alvo> alvos;
        try {
            alvos = avaliar(org, c, LocalDate.now(clock));
        } catch (RuntimeException e) {
            LOG.warn("automacao {}: falha ao avaliar {}: {}", regraId, c.fato(), e.toString());
            return gravar(org, r, g, origem, inicio, t0, "FALHA", 0, null, "Falha ao avaliar a condi\u00e7\u00e3o: "
                    + e.getClass().getSimpleName(), List.of());
        }
        if (g.tipo() == Gatilho.EVENTO && !"MANUAL".equals(origem)) {
            alvos = port.novosAlvos(org, regraId, alvos);
        }
        if (alvos.isEmpty()) {
            return gravar(org, r, g, origem, inicio, t0, "SEM_ALVOS", 0, "Nenhum caso encontrado", null, alvos);
        }
        String titulo = r.nome();
        String corpo = corpo(r, c, alvos, payload);
        List<String> ok = new ArrayList<>();
        List<String> erros = new ArrayList<>();
        for (Acao a : acoes) {
            try {
                switch (a.tipo()) {
                    case NOTIFICAR -> {
                        port.notificar(org, tipoNotificacao(r.prioridade()), r.prioridade(), r.categoria(), a.titulo() == null ? titulo : a.titulo(),
                                (a.mensagem() == null ? "" : a.mensagem() + "\n") + corpo);
                        ok.add("notifica\u00e7\u00e3o enviada");
                    }
                    case EMAIL -> {
                        if (configuracoes != null && !configuracoes.ativo(
                                com.eip.platform.config.ConfiguracoesTenant.Chaves.EMAIL_AUTOMACAO, true)) {
                            ok.add("e-mail desativado nas Configura\u00e7\u00f5es (n\u00e3o enviado)");
                            continue;
                        }
                        for (String d : a.destinatarios()) {
                            email.send(d, "[EIP] " + (a.titulo() == null ? titulo : a.titulo()),
                                    (a.mensagem() == null ? "" : a.mensagem() + "\n\n") + corpo, null);
                        }
                        ok.add(a.destinatarios().size() + " e-mail(s) " + (email.isDeliveryEnabled() ? "enviado(s)" : "registrado(s)"));
                    }
                    case WEBHOOK -> {
                        Map<String, Object> body = new LinkedHashMap<>();
                        body.put("regraId", r.id().toString());
                        body.put("regra", r.nome());
                        body.put("prioridade", r.prioridade());
                        body.put("condicao", CatalogoAutomacao.descreverCondicao(c));
                        body.put("quantidade", alvos.size());
                        body.put("itens", alvos.stream().limit(100).map(x -> Map.of("rotulo", x.rotulo(),
                                "detalhe", x.detalhe() == null ? "" : x.detalhe())).toList());
                        int st = webhook.enviar(a.url(), JSON.writeValueAsString(body));
                        if (st >= 200 && st < 300) {
                            ok.add("webhook HTTP " + st);
                        } else {
                            erros.add("webhook respondeu HTTP " + st);
                        }
                    }
                }
            } catch (Exception e) {
                erros.add(a.tipo() + ": " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
            }
        }
        String status = erros.isEmpty() ? "SUCESSO" : ok.isEmpty() ? "FALHA" : "PARCIAL";
        String resumo = alvos.size() + " caso(s): " + String.join(", ", ok);
        return gravar(org, r, g, origem, inicio, t0, status, alvos.size(), ok.isEmpty() ? null : resumo,
                erros.isEmpty() ? null : String.join("; ", erros), alvos);
    }

    private Resultado gravar(UUID org, Regra r, ConfigGatilho g, String origem, Instant inicio, long t0, String status,
            int entidades, String resumo, String erro, List<Alvo> alvos) {
        long ms = Math.max(1, (System.nanoTime() - t0) / 1_000_000);
        String detalhes;
        try {
            detalhes = JSON.writeValueAsString(Map.of("itens", alvos.stream().limit(50).map(Alvo::rotulo).toList()));
        } catch (Exception e) {
            detalhes = null;
        }
        port.inserirExecucao(org, new NovaExecucao(r.id(), origem, status, inicio, ms, entidades,
                limitar(resumo, 1000), limitar(erro, 1000), detalhes));
        boolean sucesso = !"FALHA".equals(status) && !"TIMEOUT".equals(status);
        port.registrarResultado(org, r.id(), sucesso, inicio, LIMITE_FALHAS);
        if (!sucesso && r.falhasConsecutivas() + 1 >= LIMITE_FALHAS && "ATIVA".equals(r.status())) {
            port.notificar(org, "ERROR", "ALTA", "SISTEMA", "Automa\u00e7\u00e3o pausada por erro", "A regra \"" + r.nome() + "\" falhou "
                    + LIMITE_FALHAS + " vezes seguidas e foi marcada com erro. \u00daltimo erro: " + limitar(erro, 300));
        }
        if (g != null) {
            reagendar(org, r, g);
        }
        return new Resultado(status, entidades, resumo, erro, alvos);
    }

    void reagendar(UUID org, Regra r, ConfigGatilho g) {
        ZonedDateTime prox = CatalogoAutomacao.proximaExecucao(g, ZonedDateTime.now(clock.withZone(FUSO)));
        if (prox == null) {
            port.agendar(org, r.id(), Instant.parse("9999-12-31T00:00:00Z"));
        } else {
            port.agendar(org, r.id(), prox.toInstant());
        }
    }

    List<Alvo> avaliar(UUID org, Condicao c, LocalDate hoje) {
        return switch (c.fato()) {
            case "EXPORTACAO_BLOQUEADA" -> bloqueadas.listarBloqueadas().stream().map(b -> new Alvo("EXP:" + b.exportId(),
                    b.referencia() == null ? b.exportId().toString() : b.referencia(),
                    b.motivos().stream().map(ExportacaoBloqueadaPort.Motivo::descricao).findFirst().orElse("Bloqueada")))
                    .toList();
            case "PTAX_ACIMA", "PTAX_ABAIXO" -> {
                BigDecimal limite = BigDecimal.valueOf(c.parametros().getOrDefault("limiteCentavos", 500), 2);
                yield ptax.cotacaoVenda("USD", hoje).filter(q -> q.taxaVenda() != null)
                        .filter(q -> "PTAX_ACIMA".equals(c.fato()) ? q.taxaVenda().compareTo(limite) > 0
                                : q.taxaVenda().compareTo(limite) < 0)
                        .map(q -> List.of(new Alvo("PTAX:" + q.dataCotacao() + ":" + c.fato(), "USD/BRL " + q.taxaVenda(),
                                "PTAX de " + q.dataCotacao() + " (limite R$ " + limite + ")")))
                        .orElse(List.of());
            }
            default -> port.avaliar(org, c.fato(), c.parametros(), hoje);
        };
    }

    private static String corpo(Regra r, Condicao c, List<Alvo> alvos, String payload) {
        StringBuilder sb = new StringBuilder();
        sb.append("Condi\u00e7\u00e3o: ").append(CatalogoAutomacao.descreverCondicao(c)).append('\n');
        sb.append(alvos.size()).append(" caso(s):\n");
        alvos.stream().limit(MAX_ITENS_TEXTO).forEach(a -> sb.append("\u2022 ").append(a.rotulo())
                .append(a.detalhe() == null ? "" : " \u2014 " + a.detalhe()).append('\n'));
        if (alvos.size() > MAX_ITENS_TEXTO) {
            sb.append("\u2026 e mais ").append(alvos.size() - MAX_ITENS_TEXTO).append('\n');
        }
        if (payload != null && !payload.isBlank()) {
            sb.append("Dados do webhook: ").append(limitar(payload, 500)).append('\n');
        }
        return sb.toString();
    }

    private static String tipoNotificacao(String prioridade) {
        return switch (prioridade) {
            case "CRITICA", "ALTA" -> "WARNING";
            default -> "INFO";
        };
    }

    static String limitar(String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }
}
