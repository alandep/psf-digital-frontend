package com.eip.modules.logistics.adapter.in.bff;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoCadastroRequest;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoDadosGerais;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoDetalhe;
import com.eip.modules.logistics.adapter.in.bff.dto.porto.PortoInfraestrutura;
import com.eip.modules.logistics.application.PortoCadastroService;
import com.eip.modules.logistics.application.PortoCadastroService.Comando;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoCadastro;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Cadastro de portos (docs/portos-contract.md, secoes 3 e 3.2): POST e PUT de {@code /bff/logistica/portos}. */
@RestController
@RequestMapping("/bff/logistica/portos")
@RequiredArgsConstructor
public class PortoCadastroBffController {

    private final PortoCadastroService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@rbac.can('logistica/portos','create')")
    public PortoDetalhe criar(@Valid @RequestBody PortoCadastroRequest req) {
        return detalhe(service.criar(comando(req)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/portos','edit')")
    public PortoDetalhe editar(@PathVariable UUID id, @Valid @RequestBody PortoCadastroRequest req) {
        return detalhe(service.editar(id, comando(req)));
    }

    static Comando comando(PortoCadastroRequest r) {
        PortoInfraestrutura i = r.infraestrutura();
        if (i == null) {
            i = new PortoInfraestrutura(null, null, null, null, null, null, null, null, null, null);
        }
        return new Comando(r.portoReferenciaId(), r.city(), r.latitude(), r.longitude(), r.portType(),
                r.operator(), r.annualCapacity(), r.operationalStatus(), r.operatingHours(),
                i.berthCount(), i.maxDraft(), i.storageCapacity(), i.siloCount(), i.warehouseCount(),
                i.containerYardCapacity(), i.equipment(), i.dailyMovementCapacity(), i.supportedModals(),
                i.customsServices(), r.version());
    }

    static PortoDetalhe detalhe(PortoCadastro c) {
        PortoLinha p = c.linha();
        return new PortoDetalhe(
                new PortoDadosGerais(p.id().toString(), p.portoReferenciaId(), p.name(), p.unLocode(),
                        p.country(), p.city(), p.latitude(), p.longitude(), p.portType(), p.operator(),
                        p.annualCapacity(), p.operationalStatus(), p.operatingHours(), p.updatedAt(),
                        c.version()),
                new PortoInfraestrutura(p.berthCount(), p.maxDraft(), p.storageCapacity(), c.silosCount(),
                        c.warehousesCount(), p.containerYardCapacity(), c.equipment(), p.dailyThroughput(),
                        c.supportedModals(), c.customsServices()));
    }
}
