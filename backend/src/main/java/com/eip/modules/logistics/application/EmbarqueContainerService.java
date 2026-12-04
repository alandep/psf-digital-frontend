package com.eip.modules.logistics.application;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.application.EmbarqueApplicationService.ContainerComando;
import com.eip.modules.logistics.application.EmbarqueQueryService.ItemLista;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.ContainerDados;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Inclusao e remocao de um container do embarque (docs/embarques-contract.md secoes 5.3 e 7).
 * Aplica as mesmas regras do PUT (ISO 6346, pesos, tipo, duplicidade 409) e grava no historico.
 * O {@code containerCount} do retorno e o numero de containers persistidos.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueContainerService {

    private final EmbarqueEscritaPort escrita;
    private final EmbarqueApplicationService embarqueService;
    private final HistoricoAlteracoesService historico;

    @Transactional
    public ItemLista adicionar(UUID embarqueId, ContainerComando cmd) {
        UUID org = currentOrg();
        EmbarqueDados atual = escrita.buscar(org, embarqueId).orElseThrow(() -> naoEncontrado(embarqueId));
        List<FieldIssue> erros = new ArrayList<>();
        EmbarqueApplicationService.validarContainers(erros, List.of(cmd));
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        String numero = cmd.containerNumber().trim();
        for (ContainerDados existente : atual.containers()) {
            if (numero.equals(existente.numero())) {
                String msg = "Container j\u00e1 informado neste embarque";
                throw new LogisticsException("DUPLICATE_CONTAINER", msg, 409,
                        List.of(new FieldIssue("containers[0].containerNumber", msg)));
            }
        }
        List<ContainerDados> novos = new ArrayList<>(atual.containers());
        novos.add(new ContainerDados(cmd.id() != null ? cmd.id() : UUID.randomUUID(), numero, cmd.containerType(),
                cmd.sealNumber(), cmd.tareWeight(), cmd.grossWeight(), cmd.netWeight(), cmd.stuffingDate()));
        gravar(org, atual, novos, "CONTAINER_ADICIONADO");
        return embarqueService.obter(embarqueId);
    }

    @Transactional
    public ItemLista remover(UUID embarqueId, UUID containerId) {
        UUID org = currentOrg();
        EmbarqueDados atual = escrita.buscar(org, embarqueId).orElseThrow(() -> naoEncontrado(embarqueId));
        List<ContainerDados> novos = new ArrayList<>(atual.containers());
        if (!novos.removeIf(c -> containerId.equals(c.id()))) {
            throw LogisticsException.notFound("NOT_FOUND", "Container n\u00e3o encontrado: " + containerId);
        }
        gravar(org, atual, novos, "CONTAINER_REMOVIDO");
        return embarqueService.obter(embarqueId);
    }

    private void gravar(UUID org, EmbarqueDados atual, List<ContainerDados> containers, String acao) {
        EmbarqueDados dados = new EmbarqueDados(atual.id(), atual.shipmentNumber(), atual.contractId(),
                atual.exporterId(), atual.importerId(), atual.commodityId(), atual.quantity(), atual.unit(),
                atual.incoterm(), atual.transportMode(), atual.vesselId(), atual.shippingCompanyId(),
                atual.bookingNumber(), atual.billOfLadingId(), atual.freightType(), atual.portOriginId(),
                atual.portDestinationId(), atual.transshipmentPortId(), atual.routeDescription(), atual.etd(),
                atual.eta(), atual.ata(), atual.trackingUrl(), atual.status(), atual.freightCost(),
                atual.insuranceCost(), atual.portCharges(), atual.currency(), containers, atual.version());
        EmbarqueDados salvo;
        try {
            salvo = escrita.atualizar(org, OrganizationContextHolder.current().userId(), dados);
        } catch (ConcurrentModificationConflictException ex) {
            throw new LogisticsException("CONCURRENT_MODIFICATION", EmbarqueApplicationService.MSG_VERSAO, 409,
                    List.of(new FieldIssue("version", EmbarqueApplicationService.MSG_VERSAO)));
        }
        var alterados = EmbarqueApplicationService.diff(atual, salvo);
        if (!alterados.isEmpty()) {
            historico.registrar(Tipo.EMBARQUE, atual.id(), acao, alterados);
        }
    }

    private static LogisticsException naoEncontrado(UUID id) {
        return LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + id);
    }

    private static UUID currentOrg() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
