package com.eip.modules.compliance.adapter.out.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.springframework.stereotype.Component;

import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.port.out.FonteSancoesPort;

/**
 * Leitura somente por GET de uma Fonte_Oficial_Configurada de sancoes (Requisito 10.3 e 24): apenas HTTPS, sem
 * redirecionamento, host que resolve para IP publico (bloqueia loopback, link-local, privado e multicast), timeout
 * e limite de tamanho (413 quando excede).
 */
@Component
class FonteSancoesHttpAdapter implements FonteSancoesPort {

    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER).build();

    @Override
    public byte[] baixar(String url, long maxBytes) {
        URI uri = validar(url);
        HttpRequest req = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(60)).GET()
                .header("Accept", "text/csv, text/plain, */*").header("User-Agent", "EIP-Compliance/1.0").build();
        try {
            HttpResponse<InputStream> resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() != 200) {
                throw ComplianceException.unprocessable("SOURCE_UNAVAILABLE", "fonteUrl",
                        "A fonte oficial respondeu HTTP " + resp.statusCode() + ".");
            }
            try (InputStream in = resp.body()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                long total = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > maxBytes) {
                        throw new ComplianceException("PAYLOAD_TOO_LARGE",
                                "A resposta da fonte oficial excede o tamanho m\u00e1ximo.", 413);
                    }
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        } catch (IOException e) {
            throw ComplianceException.unprocessable("SOURCE_UNAVAILABLE", "fonteUrl",
                    "N\u00e3o foi poss\u00edvel ler a fonte oficial.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ComplianceException.unprocessable("SOURCE_UNAVAILABLE", "fonteUrl", "Leitura interrompida.");
        }
    }

    static URI validar(String url) {
        URI uri;
        try {
            uri = URI.create(url == null ? "" : url.trim());
        } catch (IllegalArgumentException e) {
            throw invalida();
        }
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null) {
            throw invalida();
        }
        try {
            for (InetAddress a : InetAddress.getAllByName(uri.getHost())) {
                if (a.isLoopbackAddress() || a.isAnyLocalAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                        || a.isMulticastAddress() || isUniqueLocalV6(a)) {
                    throw invalida();
                }
            }
        } catch (UnknownHostException e) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "fonteUrl", "Host da fonte n\u00e3o encontrado.");
        }
        return uri;
    }

    private static boolean isUniqueLocalV6(InetAddress a) {
        byte[] b = a.getAddress();
        return b.length == 16 && (b[0] & 0xFE) == 0xFC;
    }

    private static ComplianceException invalida() {
        return ComplianceException.unprocessable("VALIDATION_ERROR", "fonteUrl",
                "Informe uma URL HTTPS p\u00fablica para a fonte oficial.");
    }
}
