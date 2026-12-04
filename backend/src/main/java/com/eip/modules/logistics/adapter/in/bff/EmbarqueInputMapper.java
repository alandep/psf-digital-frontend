package com.eip.modules.logistics.adapter.in.bff;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.ContainerInput;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueInput;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueInput.FinanceiroInput;
import com.eip.modules.logistics.application.EmbarqueApplicationService.Comando;
import com.eip.modules.logistics.application.EmbarqueApplicationService.ContainerComando;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;

/** Converts the wire input (string ids) to the application command; bad UUIDs become 422 on the field. */
final class EmbarqueInputMapper {

    private EmbarqueInputMapper() {
    }

    static Comando toComando(EmbarqueInput in) {
        List<FieldIssue> erros = new ArrayList<>();
        UUID contractId = uuid(erros, "contractId", in.contractId());
        UUID exporterId = uuid(erros, "exporterId", in.exporterId());
        UUID importerId = uuid(erros, "importerId", in.importerId());
        UUID commodityId = uuid(erros, "commodityId", in.commodityId());
        UUID vesselId = uuid(erros, "vesselId", in.vesselId());
        UUID shippingCompanyId = uuid(erros, "shippingCompanyId", in.shippingCompanyId());
        UUID billOfLadingId = uuid(erros, "billOfLadingId", in.billOfLadingId());
        UUID portOriginId = uuid(erros, "portOriginId", in.portOriginId());
        UUID portDestinationId = uuid(erros, "portDestinationId", in.portDestinationId());
        UUID transshipmentPortId = uuid(erros, "transshipmentPortId", in.transshipmentPortId());
        List<ContainerComando> containers = null;
        if (in.containers() != null) {
            containers = new ArrayList<>();
            for (int i = 0; i < in.containers().size(); i++) {
                ContainerInput c = in.containers().get(i);
                containers.add(new ContainerComando(uuid(erros, "containers[" + i + "].id", c.id()),
                        c.containerNumber(), c.containerType() == null ? null : c.containerType().code(),
                        c.sealNumber(), c.tareWeight(), c.grossWeight(), c.netWeight(), c.stuffingDate()));
            }
        }
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        FinanceiroInput f = in.financeiro();
        return new Comando(in.shipmentNumber(), contractId, exporterId, importerId, commodityId,
                in.quantity(), in.unit(), in.incoterm(), in.transportMode(), vesselId, shippingCompanyId,
                in.bookingNumber(), billOfLadingId, in.freightType(), containers, portOriginId,
                portDestinationId, transshipmentPortId, in.routeDescription(), in.etd(), in.eta(), in.ata(),
                in.trackingUrl(), in.shipmentStatus(),
                f == null ? null : f.freightCost(), f == null ? null : f.insuranceCost(),
                f == null ? null : f.portCharges(), f == null ? null : f.currency(), in.version());
    }

    private static UUID uuid(List<FieldIssue> erros, String campo, String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(valor.trim());
        } catch (IllegalArgumentException ex) {
            erros.add(new FieldIssue(campo, "Identificador inv\u00e1lido"));
            return null;
        }
    }
}
