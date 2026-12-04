package com.eip.modules.logistics.adapter.in.bff;

import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueDTO;
import com.eip.modules.logistics.application.EmbarqueTransicaoService;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;

import lombok.RequiredArgsConstructor;

/** Transicao de status do embarque (docs/embarques-contract.md secao 5.3). */
@RestController
@RequestMapping("/bff/logistica/embarques/{id}/transicoes")
@RequiredArgsConstructor
public class EmbarqueTransicaoBffController {

    private final EmbarqueTransicaoService transicaoService;

    /** Corpo da requisicao; {@code destino} e lido como texto para devolver 422 (e nao 400) se invalido. */
    public record TransicaoInput(String destino) {
    }

    @PostMapping
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public EmbarqueDTO transicionar(@PathVariable UUID id, @RequestBody TransicaoInput input) {
        return EmbarqueListaMapper.toDto(transicaoService.transicionar(id, parse(input)));
    }

    private static ShipmentStatus parse(TransicaoInput input) {
        String valor = input == null ? null : input.destino();
        if (valor == null || valor.isBlank()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "shipmentStatus", "Campo obrigat\u00f3rio");
        }
        try {
            return ShipmentStatus.valueOf(valor.trim());
        } catch (IllegalArgumentException ex) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "shipmentStatus",
                    "Status de embarque inv\u00e1lido");
        }
    }
}
