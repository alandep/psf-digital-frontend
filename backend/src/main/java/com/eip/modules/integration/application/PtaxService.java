package com.eip.modules.integration.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.PtaxBoletim;
import com.eip.modules.integration.domain.model.PtaxMoeda;
import com.eip.modules.integration.domain.port.out.BacenPort;

/**
 * Cotacoes PTAX do Banco Central. Nunca inventa valor: sem publicacao ate 7 dias
 * antes da data pedida o resultado e 404 {@code PTAX_NOT_AVAILABLE}. Cache em
 * memoria com TTL para nao martelar o Olinda.
 */
@Service
public class PtaxService {

    static final int MAX_LOOKBACK_DAYS = 7;
    static final int MAX_HISTORY_DAYS = 31;
    static final Duration TTL_MOEDAS = Duration.ofHours(12);
    static final Duration TTL_CURRENT = Duration.ofMinutes(5);
    static final Duration TTL_PAST = Duration.ofHours(6);

    private static final ZoneId SP = ZoneId.of("America/Sao_Paulo");
    private static final Pattern CURRENCY = Pattern.compile("^[A-Z]{3}$");
    private static final int CACHE_MAX = 1000;

    /** Cotacao do dia (ou do ultimo dia com publicacao, informando as duas datas). */
    public record PtaxCotacaoView(String moeda, LocalDate dataSolicitada, LocalDate dataCotacao,
            BigDecimal cotacaoCompra, BigDecimal cotacaoVenda, BigDecimal paridadeCompra,
            BigDecimal paridadeVenda, LocalDateTime dataHoraCotacao, String tipoBoletim,
            List<PtaxBoletim> boletins) {
    }

    private record CacheEntry(Object value, Instant expiresAt) {
    }

    private final BacenPort port;
    private final Clock clock;
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    @Autowired
    public PtaxService(BacenPort port) {
        this(port, Clock.system(SP));
    }

    public PtaxService(BacenPort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    public List<PtaxMoeda> moedas() {
        return cached("moedas", TTL_MOEDAS, port::moedas);
    }

    public PtaxCotacaoView cotacao(String moeda, LocalDate data) {
        String code = currency(moeda);
        LocalDate today = today();
        LocalDate requested = data == null ? today : data;
        if (requested.isAfter(today)) {
            throw IntegrationException.validation("A data da cotação não pode estar no futuro.");
        }
        LocalDate from = requested.minusDays(MAX_LOOKBACK_DAYS);
        Map<LocalDate, List<PtaxBoletim>> byDay = group(boletins(code, from, requested));
        if (byDay.isEmpty()) {
            throw IntegrationException.notFound("PTAX_NOT_AVAILABLE",
                    "O Banco Central não publicou cotação PTAX de " + code + " entre " + from + " e " + requested + ".");
        }
        LocalDate last = ((TreeMap<LocalDate, List<PtaxBoletim>>) byDay).lastKey();
        return view(code, requested, last, byDay.get(last));
    }

    public List<PtaxCotacaoView> historico(String moeda, LocalDate inicio, LocalDate fim) {
        String code = currency(moeda);
        if (inicio == null || fim == null) {
            throw IntegrationException.validation("Informe inicio e fim (yyyy-MM-dd).");
        }
        if (fim.isBefore(inicio)) {
            throw IntegrationException.validation("A data final não pode ser anterior à inicial.");
        }
        if (fim.isAfter(today())) {
            throw IntegrationException.validation("A data final não pode estar no futuro.");
        }
        if (ChronoUnit.DAYS.between(inicio, fim) + 1 > MAX_HISTORY_DAYS) {
            throw IntegrationException.validation("O período máximo do histórico é de " + MAX_HISTORY_DAYS + " dias.");
        }
        List<PtaxCotacaoView> out = new ArrayList<>();
        group(boletins(code, inicio, fim)).forEach((day, list) -> out.add(view(code, null, day, list)));
        return out;
    }

    private List<PtaxBoletim> boletins(String code, LocalDate from, LocalDate to) {
        Duration ttl = to.isBefore(today()) ? TTL_PAST : TTL_CURRENT;
        return cached("p|" + code + "|" + from + "|" + to, ttl, () -> port.boletins(code, from, to));
    }

    private static Map<LocalDate, List<PtaxBoletim>> group(List<PtaxBoletim> all) {
        Map<LocalDate, List<PtaxBoletim>> byDay = new TreeMap<>();
        for (PtaxBoletim b : all) {
            if (b.dataHoraCotacao() == null || b.cotacaoCompra() == null || b.cotacaoVenda() == null) {
                continue; // nunca completar valor ausente
            }
            byDay.computeIfAbsent(b.dataHoraCotacao().toLocalDate(), d -> new ArrayList<>()).add(b);
        }
        byDay.values().forEach(l -> l.sort(Comparator.comparing(PtaxBoletim::dataHoraCotacao)));
        return byDay;
    }

    /** Fechamento PTAX quando existe; senao o ultimo boletim do dia. */
    static PtaxBoletim representative(List<PtaxBoletim> day) {
        return day.stream()
                .filter(b -> b.tipoBoletim() != null && b.tipoBoletim().toLowerCase(Locale.ROOT).contains("fechamento"))
                .reduce((a, b) -> b)
                .orElse(day.get(day.size() - 1));
    }

    private static PtaxCotacaoView view(String code, LocalDate requested, LocalDate day, List<PtaxBoletim> list) {
        PtaxBoletim b = representative(list);
        return new PtaxCotacaoView(code, requested, day, b.cotacaoCompra(), b.cotacaoVenda(), b.paridadeCompra(),
                b.paridadeVenda(), b.dataHoraCotacao(), b.tipoBoletim(), List.copyOf(list));
    }

    private static String currency(String moeda) {
        String code = moeda == null ? "" : moeda.trim().toUpperCase(Locale.ROOT);
        if (!CURRENCY.matcher(code).matches()) {
            throw IntegrationException.validation("Moeda inválida: use o código de 3 letras (ex.: USD).");
        }
        return code;
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    @SuppressWarnings("unchecked")
    private <T> T cached(String key, Duration ttl, Supplier<T> loader) {
        Instant now = clock.instant();
        CacheEntry hit = cache.get(key);
        if (hit != null && hit.expiresAt().isAfter(now)) {
            return (T) hit.value();
        }
        T value = loader.get();
        if (cache.size() >= CACHE_MAX) {
            cache.clear();
        }
        cache.put(key, new CacheEntry(value, now.plus(ttl)));
        return value;
    }
}