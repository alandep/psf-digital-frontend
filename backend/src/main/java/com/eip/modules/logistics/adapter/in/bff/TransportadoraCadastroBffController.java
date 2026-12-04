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

import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraCadastrais;
import com.eip.modules.logistics.adapter.in.bff.dto.transportadora.TransportadoraCadastroRequest;
import com.eip.modules.logistics.application.TransportadoraCadastroService;
import com.eip.modules.logistics.application.TransportadoraCadastroService.Comando;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;

import lombok.RequiredArgsConstructor;

/**
 * Cadastro de transportadora (docs/transportadoras-contract.md, secoes 2 e 4). A validacao de campos
 * obrigatorios e formatos fica no servico (422 com a lista de campos).
 */
@RestController
@RequestMapping("/bff/logistica/transportadoras")
@RequiredArgsConstructor
public class TransportadoraCadastroBffController {

    private final TransportadoraCadastroService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@rbac.can('logistica/transportadoras','create')")
    public TransportadoraCadastrais criar(@RequestBody TransportadoraCadastroRequest req) {
        return cadastrais(service.criar(comando(req)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/transportadoras','edit')")
    public TransportadoraCadastrais editar(@PathVariable UUID id, @RequestBody TransportadoraCadastroRequest req) {
        return cadastrais(service.editar(id, comando(req)));
    }

    private static Comando comando(TransportadoraCadastroRequest r) {
        return new Comando(r.razaoSocial(), r.nomeFantasia(), r.cnpj(), r.modalPrincipal(), r.country(),
                r.state(), r.city(), r.address(), r.commercialContact(), r.phone(), r.email(), r.website(),
                r.status(), r.version());
    }

    private static TransportadoraCadastrais cadastrais(CadastroLinha c) {
        return new TransportadoraCadastrais(
                c.id().toString(), c.razaoSocial(), c.nomeFantasia(), c.cnpj(), c.modalPrincipal(),
                c.country(), c.state(), c.city(), c.address(), c.contactName(), c.phone(), c.email(),
                c.website(), c.status(), c.createdAt(), c.updatedAt(), c.version());
    }
}
