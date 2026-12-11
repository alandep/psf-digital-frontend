package com.eip.modules.integration.application;

import com.eip.modules.integration.api.NcmLookupApi;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Nomenclatura NCM vigente do Portal Unico Siscomex, baixada sob demanda e mantida em memoria por 24 h. Falha de rede
 * mantem a ultima base valida; sem base, as consultas retornam vazio (a tela informa que a validacao oficial esta
 * indisponivel).
 */
@Service
public class NcmLookupService implements NcmLookupApi {

    private static final Logger log = LoggerFactory.getLogger(NcmLookupService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Duration TTL = Duration.ofHours(24);
    private static final Duration RETRY = Duration.ofMinutes(10);

    private record Base(Map<String, Ncm> itens, String vigencia, Instant carregadaEm) {
    }

    private final RestClient client;
    private final String url;
    private final AtomicReference<Base> base = new AtomicReference<>();
    private volatile Instant ultimaFalha;

    public NcmLookupService(
            @Value("${eip.integration.siscomex.ncm-url:https://portalunico.siscomex.gov.br/classif/api/publico/nomenclatura/download/json}") String url,
            @Value("${eip.integration.siscomex.ncm-timeout:30s}") Duration timeout) {
        this.url = url;
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(5));
        f.setReadTimeout(timeout);
        this.client = RestClient.builder().requestFactory(f).defaultHeader("User-Agent", "EIP-Backend/1.0").build();
    }

    @Override
    public Optional<Ncm> consultar(String codigo) {
        String c = formatar(codigo);
        Base b = base();
        return c == null || b == null ? Optional.empty() : Optional.ofNullable(b.itens().get(c));
    }

    @Override
    public List<Ncm> buscar(String termo, int limite) {
        Base b = base();
        if (b == null || termo == null || termo.isBlank()) {
            return List.of();
        }
        int max = Math.max(1, Math.min(limite, 50));
        String digitos = termo.replaceAll("\\D", "");
        List<Ncm> out = new ArrayList<>();
        if (digitos.length() >= 2 && digitos.length() == termo.replaceAll("[\\s.]", "").length()) {
            for (Ncm n : b.itens().values()) {
                if (n.codigo().replace(".", "").startsWith(digitos)) {
                    out.add(n);
                    if (out.size() >= max) {
                        break;
                    }
                }
            }
            return out;
        }
        String[] palavras = norm(termo).split("\\s+");
        for (Ncm n : b.itens().values()) {
            String d = norm(n.descricaoCompleta());
            boolean todas = true;
            for (String p : palavras) {
                if (p.length() >= 2 && !d.contains(p)) {
                    todas = false;
                    break;
                }
            }
            if (todas) {
                out.add(n);
                if (out.size() >= max) {
                    break;
                }
            }
        }
        return out;
    }

    @Override
    public Optional<String> vigencia() {
        Base b = base();
        return b == null ? Optional.empty() : Optional.ofNullable(b.vigencia());
    }

    /** {@code 12019000} ou {@code 1201.90.00} -> {@code 1201.90.00}; outros formatos -> null. */
    public static String formatar(String codigo) {
        String d = codigo == null ? "" : codigo.replaceAll("\\D", "");
        return d.length() == 8 ? d.substring(0, 4) + "." + d.substring(4, 6) + "." + d.substring(6) : null;
    }

    private Base base() {
        Base b = base.get();
        Instant agora = Instant.now();
        boolean vencida = b == null || b.carregadaEm().plus(TTL).isBefore(agora);
        boolean podeTentar = ultimaFalha == null || ultimaFalha.plus(RETRY).isBefore(agora);
        if (vencida && podeTentar) {
            synchronized (this) {
                b = base.get();
                if (b == null || b.carregadaEm().plus(TTL).isBefore(Instant.now())) {
                    try {
                        b = carregar();
                        base.set(b);
                        ultimaFalha = null;
                    } catch (RuntimeException e) {
                        ultimaFalha = Instant.now();
                        log.warn("Nomenclatura NCM do Portal Unico indisponivel: {}", e.getClass().getSimpleName());
                    }
                }
            }
        }
        return base.get();
    }

    Base carregar() {
        String body = client.get().uri(url).retrieve().body(String.class);
        try {
            return montar(JSON.readTree(body));
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Resposta NCM ilegivel", e);
        }
    }

    /** Monta o indice: guarda os niveis superiores para compor a descricao completa dos itens de 8 digitos. */
    static Base montar(JsonNode raiz) {
        Map<String, String> niveis = new LinkedHashMap<>();
        Map<String, Ncm> itens = new LinkedHashMap<>();
        for (JsonNode n : raiz.path("Nomenclaturas")) {
            String cod = n.path("Codigo").asText("").trim();
            String desc = n.path("Descricao").asText("").trim();
            String fim = n.path("Data_Fim").asText("");
            if (cod.isEmpty() || (!fim.isEmpty() && !fim.endsWith("9999"))) {
                continue;
            }
            String digitos = cod.replaceAll("\\D", "");
            niveis.put(digitos, limpar(desc));
            if (digitos.length() == 8) {
                StringBuilder sb = new StringBuilder();
                for (int len : new int[] {2, 4, 5, 6, 7}) {
                    String p = niveis.get(digitos.substring(0, len));
                    if (p != null && !p.isBlank() && !p.equalsIgnoreCase("Outros") && !p.equalsIgnoreCase("Outras")) {
                        sb.append(sb.length() > 0 ? " > " : "").append(p);
                    }
                }
                String item = limpar(desc);
                sb.append(sb.length() > 0 ? " > " : "").append(item);
                String f = formatar(digitos);
                itens.put(f, new Ncm(f, item, sb.toString()));
            }
        }
        String vig = (raiz.path("Ato").asText("") + " - " + raiz.path("Data_Ultima_Atualizacao_NCM").asText("")).trim();
        log.info("Nomenclatura NCM carregada: {} itens ({})", itens.size(), vig);
        return new Base(itens, vig, Instant.now());
    }

    private static String limpar(String d) {
        String s = d.replaceFirst("^[-\\s]+", "").trim();
        return s.endsWith(":") ? s.substring(0, s.length() - 1) : s;
    }

    private static String norm(String s) {
        return Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
