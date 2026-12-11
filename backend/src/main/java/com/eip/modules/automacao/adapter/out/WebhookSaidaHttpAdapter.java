package com.eip.modules.automacao.adapter.out;

import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.stereotype.Component;

import com.eip.modules.automacao.domain.WebhookSaidaPort;

/**
 * Webhook de saida das automacoes: somente HTTPS, sem redirecionamento, host com IP publico (bloqueia loopback,
 * privado, link-local e multicast), timeout de 10 s e corpo JSON.
 */
@Component
class WebhookSaidaHttpAdapter implements WebhookSaidaPort {

    private com.eip.platform.config.ConfiguracoesTenant configuracoes;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setConfiguracoes(com.eip.platform.config.ConfiguracoesTenant c) {
        this.configuracoes = c;
    }

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    @Override
    public int enviar(String url, String json) {
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Webhook exige URL HTTPS");
        }
        try {
            for (InetAddress a : InetAddress.getAllByName(uri.getHost())) {
                byte[] b = a.getAddress();
                if (a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                        || a.isMulticastAddress() || (b.length == 16 && (b[0] & 0xFE) == 0xFC)) {
                    throw new IllegalArgumentException("Webhook para endere\u00e7o interno bloqueado");
                }
            }
            int seg = configuracoes == null ? 10 : Math.max(3, Math.min(30, configuracoes.inteiro(
                    com.eip.platform.config.ConfiguracoesTenant.Chaves.WEBHOOK_TIMEOUT, 10)));
            HttpResponse<Void> r = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(seg))
                    .header("Content-Type", "application/json").header("User-Agent", "EIP-Automacao/1.0")
                    .POST(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.discarding());
            return r.statusCode();
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("Host do webhook n\u00e3o encontrado");
        } catch (IOException e) {
            throw new IllegalStateException("Falha de conex\u00e3o com o webhook: " + e.getClass().getSimpleName());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Webhook interrompido");
        }
    }
}
