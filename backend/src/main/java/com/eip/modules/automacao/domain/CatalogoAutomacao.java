package com.eip.modules.automacao.domain;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Vocabulario fechado das regras de automacao: gatilhos, fatos do EIP (condicoes avaliadas sobre dados reais) e
 * acoes. A IA e o usuario so escolhem itens deste catalogo; nada vira codigo, SQL ou expressao livre. Dominio puro.
 */
public final class CatalogoAutomacao {

    public enum Gatilho { AGENDAMENTO, EVENTO, CONDICAO, WEBHOOK }

    public enum Frequencia { DIARIA, SEMANAL, HORAS, MINUTOS }

    public enum TipoAcao { NOTIFICAR, EMAIL, WEBHOOK }

    /** Parametro numerico de um fato: nome, rotulo, minimo, maximo e padrao. */
    public record Parametro(String chave, String rotulo, int minimo, int maximo, int padrao) {
    }

    /**
     * Fato do EIP avaliado pelo motor. {@code expressao} e a leitura humana exibida na tela (ex.: "certificado.validade
     * <= hoje + 30d"); {@code categoria} sugere a categoria da regra.
     */
    public record Fato(String codigo, String rotulo, String descricao, String categoria, String expressao,
            List<Parametro> parametros) {
    }

    public static final List<Fato> FATOS = List.of(
            new Fato("CERTIFICADO_VENCENDO", "Certificado vencendo", "Certificados vigentes com validade nos pr\u00f3ximos N dias.",
                    "DOCUMENTOS", "certificado.validade <= hoje + {dias}d", List.of(new Parametro("dias", "Dias", 1, 180, 30))),
            new Fato("LICENCA_VENCENDO", "Licen\u00e7a vencendo", "Licen\u00e7as ativas com validade nos pr\u00f3ximos N dias.",
                    "COMPLIANCE", "licenca.validade <= hoje + {dias}d", List.of(new Parametro("dias", "Dias", 1, 180, 30))),
            new Fato("EMBARQUE_ATRASADO", "Embarque atrasado", "Embarques n\u00e3o entregues com ETA vencida h\u00e1 mais de N dias.",
                    "LOGISTICA", "embarque.atraso > {dias} dias", List.of(new Parametro("dias", "Dias de atraso", 0, 90, 5))),
            new Fato("RECEBIMENTO_VENCIDO", "Recebimento vencido", "Recebimentos pendentes vencidos h\u00e1 mais de N dias.",
                    "FINANCEIRO", "recebimento.vencimento < hoje - {dias}d", List.of(new Parametro("dias", "Dias", 0, 180, 0))),
            new Fato("EXPORTACAO_BLOQUEADA", "Exporta\u00e7\u00e3o bloqueada", "Exporta\u00e7\u00f5es n\u00e3o conclu\u00eddas bloqueadas pelo Motor de Compliance.",
                    "COMPLIANCE", "exportacao.bloqueada == true", List.of()),
            new Fato("SCREENING_RISCO_ALTO", "Screening de risco alto", "Screenings abertos com risco ALTO ou CR\u00cdTICO (Due Diligence).",
                    "COMPLIANCE", "screening.risco IN (ALTO, CRITICO)", List.of()),
            new Fato("MATCH_SANCAO", "Match em lista de san\u00e7\u00f5es", "Verifica\u00e7\u00f5es com match potencial ou confirmado.",
                    "COMPLIANCE", "sancao.status IN (MATCH_POTENCIAL, MATCH_CONFIRMADO)", List.of()),
            new Fato("REGULAMENTACAO_CRITICA", "Regulamenta\u00e7\u00e3o cr\u00edtica ativa", "Regulamenta\u00e7\u00f5es ativas com criticidade CR\u00cdTICA.",
                    "COMPLIANCE", "regulamentacao.criticidade == CRITICA", List.of()),
            new Fato("PTAX_ACIMA", "D\u00f3lar PTAX acima de", "Cota\u00e7\u00e3o de venda PTAX (BACEN) do dia acima do limite (centavos).",
                    "FINANCEIRO", "ptax.usd > {limiteCentavos}/100", List.of(new Parametro("limiteCentavos", "Limite (centavos de R$)", 100, 2000, 600))),
            new Fato("PTAX_ABAIXO", "D\u00f3lar PTAX abaixo de", "Cota\u00e7\u00e3o de venda PTAX (BACEN) do dia abaixo do limite (centavos).",
                    "FINANCEIRO", "ptax.usd < {limiteCentavos}/100", List.of(new Parametro("limiteCentavos", "Limite (centavos de R$)", 100, 2000, 500))));

    public static final List<String> CATEGORIAS = List.of("DOCUMENTOS", "FINANCEIRO", "COMPLIANCE", "LOGISTICA",
            "QUALIDADE", "EXPORTACOES");
    public static final List<String> PRIORIDADES = List.of("BAIXA", "MEDIA", "ALTA", "CRITICA");
    public static final int MAX_ACOES = 5;
    public static final int MAX_DESTINATARIOS = 10;
    private static final Pattern EMAIL = Pattern.compile("[^@\\s,;]+@[^@\\s,;]+\\.[^@\\s,;]+");
    private static final Pattern HORA = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");

    private CatalogoAutomacao() {
    }

    public static Fato fato(String codigo) {
        return FATOS.stream().filter(f -> f.codigo().equals(codigo)).findFirst()
                .orElseThrow(() -> new RegraInvalidaException("condicao.fato", "Condi\u00e7\u00e3o fora do cat\u00e1logo"));
    }

    // ------------------------------------------------------------ valores validados

    public record ConfigGatilho(Gatilho tipo, Frequencia frequencia, String hora, Integer diaSemana, Integer intervalo) {
    }

    public record Condicao(String fato, Map<String, Integer> parametros) {
    }

    public record Acao(TipoAcao tipo, String titulo, String mensagem, List<String> destinatarios, String url) {
    }

    public static final class RegraInvalidaException extends RuntimeException {
        private final String campo;

        public RegraInvalidaException(String campo, String mensagem) {
            super(mensagem);
            this.campo = campo;
        }

        public String campo() {
            return campo;
        }
    }

    public static ConfigGatilho validarGatilho(ConfigGatilho g) {
        if (g == null || g.tipo() == null) {
            throw new RegraInvalidaException("gatilho.tipo", "Informe o gatilho");
        }
        return switch (g.tipo()) {
            case AGENDAMENTO -> {
                Frequencia f = g.frequencia() == null ? Frequencia.DIARIA : g.frequencia();
                String hora = g.hora() == null ? "08:00" : g.hora();
                if ((f == Frequencia.DIARIA || f == Frequencia.SEMANAL) && !HORA.matcher(hora).matches()) {
                    throw new RegraInvalidaException("gatilho.hora", "Hora inv\u00e1lida (HH:mm)");
                }
                Integer dia = f == Frequencia.SEMANAL ? limitar(g.diaSemana(), 1, 7, 1) : null;
                Integer iv = f == Frequencia.HORAS ? limitar(g.intervalo(), 1, 24, 1)
                        : f == Frequencia.MINUTOS ? limitar(g.intervalo(), 15, 720, 60) : null;
                yield new ConfigGatilho(g.tipo(), f, f == Frequencia.DIARIA || f == Frequencia.SEMANAL ? hora : null, dia, iv);
            }
            case EVENTO, CONDICAO -> new ConfigGatilho(g.tipo(), Frequencia.MINUTOS, null, null,
                    limitar(g.intervalo(), 5, 1440, 15));
            case WEBHOOK -> new ConfigGatilho(g.tipo(), null, null, null, null);
        };
    }

    public static Condicao validarCondicao(Condicao c) {
        if (c == null) {
            throw new RegraInvalidaException("condicao.fato", "Informe a condi\u00e7\u00e3o");
        }
        Fato f = fato(c.fato());
        Map<String, Integer> p = new LinkedHashMap<>();
        for (Parametro par : f.parametros()) {
            Integer v = c.parametros() == null ? null : c.parametros().get(par.chave());
            p.put(par.chave(), limitar(v, par.minimo(), par.maximo(), par.padrao()));
        }
        return new Condicao(f.codigo(), p);
    }

    public static List<Acao> validarAcoes(List<Acao> acoes) {
        if (acoes == null || acoes.isEmpty()) {
            throw new RegraInvalidaException("acoes", "Informe ao menos uma a\u00e7\u00e3o");
        }
        if (acoes.size() > MAX_ACOES) {
            throw new RegraInvalidaException("acoes", "No m\u00e1ximo " + MAX_ACOES + " a\u00e7\u00f5es");
        }
        List<Acao> out = new ArrayList<>();
        for (Acao a : acoes) {
            if (a == null || a.tipo() == null) {
                throw new RegraInvalidaException("acoes", "Tipo de a\u00e7\u00e3o inv\u00e1lido");
            }
            String titulo = texto(a.titulo(), 120);
            String msg = texto(a.mensagem(), 1000);
            switch (a.tipo()) {
                case NOTIFICAR -> out.add(new Acao(a.tipo(), titulo == null ? "Automa\u00e7\u00e3o" : titulo, msg, List.of(), null));
                case EMAIL -> {
                    List<String> ds = new ArrayList<>();
                    for (String d : a.destinatarios() == null ? List.<String>of() : a.destinatarios()) {
                        String e = d == null ? "" : d.trim().toLowerCase();
                        if (!e.isEmpty() && !ds.contains(e)) {
                            if (!EMAIL.matcher(e).matches()) {
                                throw new RegraInvalidaException("acoes.destinatarios", "E-mail inv\u00e1lido: " + e);
                            }
                            ds.add(e);
                        }
                    }
                    if (ds.isEmpty() || ds.size() > MAX_DESTINATARIOS) {
                        throw new RegraInvalidaException("acoes.destinatarios", "Informe de 1 a " + MAX_DESTINATARIOS + " e-mails");
                    }
                    out.add(new Acao(a.tipo(), titulo == null ? "Alerta de automa\u00e7\u00e3o" : titulo, msg, List.copyOf(ds), null));
                }
                case WEBHOOK -> {
                    String url = a.url() == null ? "" : a.url().trim();
                    if (!url.matches("(?i)https://[^\\s]{4,500}")) {
                        throw new RegraInvalidaException("acoes.url", "Webhook exige URL HTTPS");
                    }
                    out.add(new Acao(a.tipo(), titulo, msg, List.of(), url));
                }
            }
        }
        return List.copyOf(out);
    }

    /** Proxima execucao a partir de {@code agora} (fuso America/Sao_Paulo); nula para WEBHOOK. */
    public static ZonedDateTime proximaExecucao(ConfigGatilho g, ZonedDateTime agora) {
        return switch (g.tipo()) {
            case WEBHOOK -> null;
            case EVENTO, CONDICAO -> agora.plusMinutes(g.intervalo());
            case AGENDAMENTO -> switch (g.frequencia()) {
                case MINUTOS -> agora.plusMinutes(g.intervalo());
                case HORAS -> agora.plusHours(g.intervalo());
                case DIARIA -> {
                    ZonedDateTime t = agora.with(hora(g.hora())).withSecond(0).withNano(0);
                    yield t.isAfter(agora) ? t : t.plusDays(1);
                }
                case SEMANAL -> {
                    ZonedDateTime t = agora.with(hora(g.hora())).withSecond(0).withNano(0);
                    DayOfWeek alvo = DayOfWeek.of(g.diaSemana());
                    int delta = (alvo.getValue() - t.getDayOfWeek().getValue() + 7) % 7;
                    t = t.plusDays(delta);
                    yield t.isAfter(agora) ? t : t.plusWeeks(1);
                }
            };
        };
    }

    /** Texto do gatilho para a listagem (ex.: "Diariamente \u00e0s 08:30"). */
    public static String descreverGatilho(ConfigGatilho g) {
        return switch (g.tipo()) {
            case WEBHOOK -> "Ao receber chamada no webhook";
            case EVENTO -> "Novos casos, verificado a cada " + g.intervalo() + " min";
            case CONDICAO -> "Enquanto a condi\u00e7\u00e3o persistir, a cada " + g.intervalo() + " min";
            case AGENDAMENTO -> switch (g.frequencia()) {
                case DIARIA -> "Diariamente \u00e0s " + g.hora();
                case SEMANAL -> "Semanalmente (" + DayOfWeek.of(g.diaSemana()).getDisplayName(java.time.format.TextStyle.FULL,
                        new java.util.Locale("pt", "BR")) + ") \u00e0s " + g.hora();
                case HORAS -> "A cada " + g.intervalo() + " h";
                case MINUTOS -> "A cada " + g.intervalo() + " min";
            };
        };
    }

    public static String descreverCondicao(Condicao c) {
        String e = fato(c.fato()).expressao();
        for (Map.Entry<String, Integer> p : c.parametros().entrySet()) {
            e = e.replace("{" + p.getKey() + "}", String.valueOf(p.getValue()));
        }
        return e;
    }

    public static String descreverAcoes(List<Acao> acoes) {
        List<String> l = new ArrayList<>();
        for (Acao a : acoes) {
            l.add(switch (a.tipo()) {
                case NOTIFICAR -> "Notifica\u00e7\u00e3o no EIP";
                case EMAIL -> "E-mail para " + a.destinatarios().size() + " destinat\u00e1rio(s)";
                case WEBHOOK -> "Webhook HTTPS";
            });
        }
        return String.join(" + ", l);
    }

    private static LocalTime hora(String h) {
        try {
            return LocalTime.parse(h);
        } catch (DateTimeParseException e) {
            return LocalTime.of(8, 0);
        }
    }

    private static Integer limitar(Integer v, int min, int max, int padrao) {
        int x = v == null ? padrao : v;
        return Math.max(min, Math.min(max, x));
    }

    private static String texto(String s, int max) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String t = s.replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

}
