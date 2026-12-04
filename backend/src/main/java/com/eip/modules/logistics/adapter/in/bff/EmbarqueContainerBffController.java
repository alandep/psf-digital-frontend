package com.eip.modules.logistics.adapter.in.bff;

import java.util.List;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.ContainerInput;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueDTO;
import com.eip.modules.logistics.application.EmbarqueApplicationService.ContainerComando;
import com.eip.modules.logistics.application.EmbarqueContainerService;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Inclusao e remocao de container do embarque (docs/embarques-contract.md secao 5.3). */
@RestController
@RequestMapping("/bff/logistica/embarques/{id}/containers")
@RequiredArgsConstructor
public class EmbarqueContainerBffController {

    private final EmbarqueContainerService containerService;

    @PostMapping
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public EmbarqueDTO adicionar(@PathVariable UUID id, @Valid @RequestBody ContainerInput input) {
        return EmbarqueListaMapper.toDto(containerService.adicionar(id, toComando(input)));
    }

    @DeleteMapping("/{containerId}")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public EmbarqueDTO remover(@PathVariable UUID id, @PathVariable UUID containerId) {
        return EmbarqueListaMapper.toDto(containerService.remover(id, containerId));
    }

    private static ContainerComando toComando(ContainerInput c) {
        UUID cid = null;
        if (c.id() != null && !c.id().isBlank()) {
            try {
                cid = UUID.fromString(c.id().trim());
            } catch (IllegalArgumentException ex) {
                throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.",
                        List.of(new FieldIssue("containers[0].id", "Identificador inv\u00e1lido")));
            }
        }
        return new ContainerComando(cid, c.containerNumber(),
                c.containerType() == null ? null : c.containerType().code(),
                c.sealNumber(), c.tareWeight(), c.grossWeight(), c.netWeight(), c.stuffingDate());
    }
}
