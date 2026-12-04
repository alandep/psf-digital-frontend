package com.eip.modules.integration.application;

import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.integration.api.DueLookupApi.LookupException;
import com.eip.modules.integration.api.DueLookupApi.LookupResult;
import com.eip.modules.integration.api.LpcoLookupApi;
import com.eip.modules.integration.domain.model.IntegrationException;
import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;

/** Implementa {@link LpcoLookupApi} delegando ao {@link SiscomexQueryService} (somente GET). */
@Service
@RequiredArgsConstructor
public class LpcoLookupService implements LpcoLookupApi {

    private final SiscomexQueryService query;

    @Override
    public LookupResult lpco(UUID org, UUID user, String ip, String numero) {
        try {
            SiscomexQueryService.QueryView v = query.lpco(org, user, ip, numero);
            JsonNode data = v.data();
            return new LookupResult(v.httpStatus(), v.consultedAt(), v.environment(),
                    data == null ? null : data.toString());
        } catch (IntegrationException ex) {
            throw new LookupException(ex.code(), ex.httpStatus(), ex.getMessage());
        }
    }
}
