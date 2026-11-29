package com.eip.modules.integration.adapter.out.bacen;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import com.eip.modules.integration.domain.model.IntegrationException;
import com.eip.modules.integration.domain.model.IntegrationStatus;
import com.eip.modules.integration.domain.model.PtaxBoletim;
import com.eip.modules.integration.domain.model.PtaxMoeda;
import com.eip.modules.integration.domain.port.out.BacenPort;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * API PTAX (Olinda OData) do Banco Central, publica e sem credencial. Funcoes
 * confirmadas no $metadata real: {@code CotacaoMoedaPeriodo(moeda, dataInicial,
 * dataFinalCotacao)} e entity set {@code Moedas}. Datas no formato {@code MM-dd-yyyy}.
 */
@Component
public class BacenClient implements BacenPort {

    private static final DateTimeFormatter ODATA_DATE = DateTimeFormatter.ofPattern("MM-dd-yyyy");

    private final RestClient client;
    private final String baseUrl;

    public BacenClient(
            @Value("${eip.integration.bacen.ptax-url:https://olinda.bcb.gov.br/olinda/servico/PTAX/versao/v1/odata}") String baseUrl,
            @Value("${eip.integration.bacen.connect-timeout:3s}") Duration connectTimeout,
            @Value("${eip.integration.bacen.read-timeout:8s}") Duration readTimeout) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().requestFactory(factory)
                .defaultHeader("User-Agent", "EIP-Backend/1.0").build();
    }

    @Override
    public List<PtaxMoeda> moedas() {
        JsonNode root = fetch(baseUrl + "/Moedas?$format=json");
        List<PtaxMoeda> out = new ArrayList<>();
        for (JsonNode n : values(root)) {
            out.add(new PtaxMoeda(n.path("simbolo").asText(null), n.path("nomeFormatado").asText(null),
                    n.path("tipoMoeda").asText(null)));
        }
        return out;
    }

    @Override
    public List<PtaxBoletim> boletins(String moeda, LocalDate inicio, LocalDate fim) {
        String url = baseUrl + "/CotacaoMoedaPeriodo(moeda=@moeda,dataInicial=@dataInicial,dataFinalCotacao=@dataFinalCotacao)"
                + "?@moeda='" + moeda + "'&@dataInicial='" + inicio.format(ODATA_DATE)
                + "'&@dataFinalCotacao='" + fim.format(ODATA_DATE) + "'&$orderby=dataHoraCotacao&$format=json";
        List<PtaxBoletim> out = new ArrayList<>();
        for (JsonNode n : values(fetch(url))) {
            String raw = n.path("dataHoraCotacao").asText("");
            LocalDateTime at = raw.isBlank() ? null : LocalDateTime.parse(raw.replace(' ', 'T'));
            out.add(new PtaxBoletim(at, n.path("tipoBoletim").asText(null), decimal(n, "cotacaoCompra"),
                    decimal(n, "cotacaoVenda"), decimal(n, "paridadeCompra"), decimal(n, "paridadeVenda")));
        }
        return out;
    }

    private static BigDecimal decimal(JsonNode n, String field) {
        JsonNode v = n.get(field);
        return v == null || v.isNull() ? null : v.decimalValue();
    }

    private static Iterable<JsonNode> values(JsonNode root) {
        JsonNode v = root == null ? null : root.path("value");
        if (v == null || !v.isArray()) {
            throw IntegrationException.upstream(IntegrationStatus.UNAVAILABLE,
                    "Resposta inesperada da API PTAX do Banco Central.");
        }
        return v;
    }

    private JsonNode fetch(String url) {
        try {
            return client.get().uri(URI.create(url)).retrieve().body(JsonNode.class);
        } catch (HttpStatusCodeException ex) {
            int s = ex.getStatusCode().value();
            if (s == 429) {
                throw IntegrationException.upstream(IntegrationStatus.RATE_LIMITED,
                        "O Banco Central limitou as requisições. Tente novamente em instantes.", s);
            }
            throw IntegrationException.upstream(IntegrationStatus.UNAVAILABLE,
                    "A API PTAX do Banco Central respondeu HTTP " + s + ".", s);
        } catch (ResourceAccessException ex) {
            if (isTimeout(ex)) {
                throw IntegrationException.upstream(IntegrationStatus.TIMEOUT,
                        "A API PTAX do Banco Central não respondeu a tempo.");
            }
            throw IntegrationException.upstream(IntegrationStatus.UNAVAILABLE,
                    "Não foi possível conectar à API PTAX do Banco Central.");
        } catch (IntegrationException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw IntegrationException.upstream(IntegrationStatus.UNAVAILABLE,
                    "Resposta inválida da API PTAX do Banco Central.");
        }
    }

    private static boolean isTimeout(Throwable t) {
        for (Throwable c = t; c != null; c = c.getCause()) {
            if (c instanceof SocketTimeoutException || c instanceof java.net.http.HttpTimeoutException) {
                return true;
            }
            if (c instanceof IOException io && io.getMessage() != null
                    && io.getMessage().toLowerCase().contains("timed out")) {
                return true;
            }
        }
        return false;
    }
}
