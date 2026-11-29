package com.eip.modules.integration.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.eip.modules.integration.domain.model.IntegrationStatus;

class SiscomexStatusMapperTest {

    @Test
    void authenticationMapping() {
        assertThat(SiscomexStatusMapper.forAuthentication(200)).isEqualTo(IntegrationStatus.CONNECTED);
        assertThat(SiscomexStatusMapper.forAuthentication(422)).isEqualTo(IntegrationStatus.INVALID_CREDENTIALS);
        assertThat(SiscomexStatusMapper.forAuthentication(401)).isEqualTo(IntegrationStatus.INVALID_CREDENTIALS);
        assertThat(SiscomexStatusMapper.forAuthentication(403)).isEqualTo(IntegrationStatus.UNAUTHORIZED);
        assertThat(SiscomexStatusMapper.forAuthentication(429)).isEqualTo(IntegrationStatus.RATE_LIMITED);
        assertThat(SiscomexStatusMapper.forAuthentication(500)).isEqualTo(IntegrationStatus.UNAVAILABLE);
        assertThat(SiscomexStatusMapper.forAuthentication(503)).isEqualTo(IntegrationStatus.UNAVAILABLE);
    }

    @Test
    void queryMapping() {
        assertThat(SiscomexStatusMapper.forQuery(200)).isEqualTo(IntegrationStatus.CONNECTED);
        assertThat(SiscomexStatusMapper.forQuery(401)).isEqualTo(IntegrationStatus.INVALID_CREDENTIALS);
        assertThat(SiscomexStatusMapper.forQuery(403)).isEqualTo(IntegrationStatus.UNAUTHORIZED);
        assertThat(SiscomexStatusMapper.forQuery(429)).isEqualTo(IntegrationStatus.RATE_LIMITED);
        assertThat(SiscomexStatusMapper.forQuery(502)).isEqualTo(IntegrationStatus.UNAVAILABLE);
        assertThat(SiscomexStatusMapper.forQuery(404)).isEqualTo(IntegrationStatus.PARTIAL_SUPPORT);
        assertThat(SiscomexStatusMapper.forQuery(422)).isEqualTo(IntegrationStatus.PARTIAL_SUPPORT);
    }

    @Test
    void labelsAreBrazilianPortugueseAndHttpIsNeverMisleading() {
        assertThat(IntegrationStatus.CONNECTED.label()).isEqualTo("Conectado");
        assertThat(IntegrationStatus.NOT_CONFIGURED.label()).isEqualTo("Não configurado");
        assertThat(IntegrationStatus.RATE_LIMITED.httpStatus()).isEqualTo(429);
        assertThat(IntegrationStatus.UNAUTHORIZED.httpStatus()).isEqualTo(403);
        assertThat(IntegrationStatus.UNAVAILABLE.httpStatus()).isEqualTo(503);
    }
}