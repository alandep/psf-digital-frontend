package com.eip.modules.reference.application;

import java.util.List;

import org.springframework.stereotype.Service;

import com.eip.modules.reference.api.ReferenciasComerciaisPort;
import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase;

/** Implementa a porta publica {@link ReferenciasComerciaisPort} sobre o caso de uso interno de referencias. */
@Service
class ReferenciasComerciaisService implements ReferenciasComerciaisPort {

    private final ConsultarReferenciasUseCase referencias;

    ReferenciasComerciaisService(ConsultarReferenciasUseCase referencias) {
        this.referencias = referencias;
    }

    @Override
    public List<Item> portos() {
        return referencias.portos(null, null, null).stream().map(p -> new Item(p.codigo(), p.nome(), p.pais())).toList();
    }

    @Override
    public List<Item> incoterms() {
        return referencias.incoterms().stream().map(i -> new Item(i.codigo(), i.descricao(), i.codigo())).toList();
    }

    @Override
    public List<Item> moedas() {
        return referencias.moedas().stream().map(i -> new Item(i.codigo(), i.descricao(), i.codigo())).toList();
    }

    @Override
    public List<Item> unidades() {
        return referencias.unidades().stream().map(i -> new Item(i.codigo(), i.descricao(), i.codigo())).toList();
    }
}
