package com.eip.modules.logistics.adapter.in.bff.dto.embarque;

import java.time.OffsetDateTime;

/** URL assinada de curta duracao para baixar o anexo. */
public record ArquivoDownloadDTO(String url, OffsetDateTime expiresAt) {
}
