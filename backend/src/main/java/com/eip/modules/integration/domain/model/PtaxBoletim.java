package com.eip.modules.integration.domain.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Boletim PTAX (abertura, intermediario ou fechamento) como publicado pelo BCB. */
public record PtaxBoletim(LocalDateTime dataHoraCotacao, String tipoBoletim, BigDecimal cotacaoCompra,
        BigDecimal cotacaoVenda, BigDecimal paridadeCompra, BigDecimal paridadeVenda) {
}
