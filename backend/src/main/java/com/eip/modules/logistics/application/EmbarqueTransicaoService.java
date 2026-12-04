package com.eip.modules.logistics.application;

import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.application.EmbarqueQueryService.ItemLista;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Transicao de status do embarque (docs/embarques-contract.md secoes 5.3 e 7) pela matriz de
 * {@link ShipmentStatus#canTransitionTo}; transicao invalida gera 422 no campo shipmentStatus.
 * Registra a acao {@code TRANSICAO} no historico. Ao concluir (ENTREGUE) nao inventa ATA.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueTransicaoService {

    private final EmbarqueEscritaPort escrita;
    private final EmbarqueApplicationService embarqueService;
    private final HistoricoAlteracoesService historico;

    @Transactional
    public ItemLista transicionar(UUID id, ShipmentStatus destino) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        if (destino == null) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "shipmentStatus",
                    "Campo obrigat\u00f3rio");
        }
        EmbarqueDados atual = escrita.buscar(org, id).orElseThrow(
                () -> LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + id));
        if (!atual.status().canTransitionTo(destino)) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "shipmentStatus",
                    "Transi\u00e7\u00e3o de status n\u00e3o permitida: " + atual.status() + " para " + destino);
        }
        EmbarqueDados dados = new EmbarqueDados(atual.id(), atual.shipmentNumber(), atual.contractId(),
                atual.exporterId(), atual.importerId(), atual.commodityId(), atual.quantity(), atual.unit(),
                atual.incoterm(), atual.transportMode(), atual.vesselId(), atual.shippingCompanyId(),
                atual.bookingNumber(), atual.billOfLadingId(), atual.freightType(), atual.portOriginId(),
                atual.portDestinationId(), atual.transshipmentPortId(), atual.routeDescription(), atual.etd(),
                atual.eta(), atual.ata(), atual.trackingUrl(), destino, atual.freightCost(),
                atual.insuranceCost(), atual.portCharges(), atual.currency(), atual.containers(),
                atual.version());
        EmbarqueDados salvo;
        try {
            salvo = escrita.atualizar(org, OrganizationContextHolder.current().userId(), dados);
        } catch (ConcurrentModificationConflictException ex) {
            throw new LogisticsException("CONCURRENT_MODIFICATION", EmbarqueApplicationService.MSG_VERSAO, 409,
                    List.of(new FieldIssue("version", EmbarqueApplicationService.MSG_VERSAO)));
        }
        var alterados = EmbarqueApplicationService.diff(atual, salvo);
        if (!alterados.isEmpty()) {
            historico.registrar(Tipo.EMBARQUE, id, "TRANSICAO", alterados);
        }
        return embarqueService.obter(id);
    }
}
