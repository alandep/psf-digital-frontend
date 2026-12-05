package com.eip.modules.logistics.adapter.in.bff.dto.container;

import java.time.Instant;

/** URL assinada de curta duracao para baixar o anexo. */
public record ContainerArquivoDownloadDTO(String url, Instant expiresAt) {
}
