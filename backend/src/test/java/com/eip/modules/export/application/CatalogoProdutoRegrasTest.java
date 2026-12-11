package com.eip.modules.export.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.eip.modules.integration.application.NcmLookupService;

/** Filtros do catalogo, similaridade de duplicados e formatacao de NCM. */
class CatalogoProdutoRegrasTest {

    private static final Map<String, Object> SOJA = Map.of("commodity_type", "GRAO", "currency", "USD", "status", "ACTIVE", "active", true,
            "origin_country", "Brasil", "standard_price", new BigDecimal("420"), "ai_config", Map.of("ai_generated", true));

    @Test
    void filtrosCombinados() {
        assertThat(CatalogoProdutoService.casa(SOJA, Map.of())).isTrue();
        assertThat(CatalogoProdutoService.casa(SOJA, Map.of("commodity_types", List.of("GRAO")))).isTrue();
        assertThat(CatalogoProdutoService.casa(SOJA, Map.of("commodity_types", List.of("OLEO")))).isFalse();
        assertThat(CatalogoProdutoService.casa(SOJA, Map.of("ai_generated", false))).isFalse();
        assertThat(CatalogoProdutoService.casa(SOJA, Map.of("price_min", 400, "price_max", 500))).isTrue();
        assertThat(CatalogoProdutoService.casa(SOJA, Map.of("price_min", 500))).isFalse();
    }

    @Test
    void similaridadePorPalavras() {
        assertThat(CatalogoProdutoService.similaridade("soja em graos", "soja em graos")).isEqualTo(1.0);
        assertThat(CatalogoProdutoService.similaridade("soja em graos", "milho")).isZero();
        assertThat(CatalogoProdutoService.similaridade("", "soja")).isZero();
    }

    @Test
    void formataNcm() {
        assertThat(NcmLookupService.formatar("12019000")).isEqualTo("1201.90.00");
        assertThat(NcmLookupService.formatar("1201.90.00")).isEqualTo("1201.90.00");
        assertThat(NcmLookupService.formatar("1201")).isNull();
        assertThat(NcmLookupService.formatar(null)).isNull();
    }
}
