package com.eip.modules.logistics.adapter.in.bff;

import java.math.BigDecimal;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.AuditoriaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.ContainerDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.DocumentacaoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueAlertaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueListaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueResumoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.FinanceiroDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.OpcaoReferenciaDTO;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Alerta;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Resumo;
import com.eip.modules.logistics.application.EmbarqueQueryService.ItemLista;
import com.eip.modules.logistics.application.EmbarqueQueryService.Resultado;
import com.eip.modules.logistics.domain.model.ContainerType;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.Opcao;

/** Maps the query-service result to the list DTOs. */
final class EmbarqueListaMapper {

    private EmbarqueListaMapper() {
    }

    static EmbarqueListaDTO toDto(Resultado r) {
        return new EmbarqueListaDTO(
                r.itens().stream().map(EmbarqueListaMapper::toDto).toList(),
                toDto(r.resumo()),
                r.alertas().stream().map(EmbarqueListaMapper::toDto).toList(),
                r.page(), r.size(), r.totalElements(), r.totalPages());
    }

    static EmbarqueResumoDTO toDto(Resumo s) {
        return new EmbarqueResumoDTO(s.total(), s.porStatusEmbarque(), s.porStatusTracking(),
                s.embarquesAtivos(), s.somaQuantidadePorUnidade());
    }

    static EmbarqueAlertaDTO toDto(Alerta a) {
        return new EmbarqueAlertaDTO(str(a.embarqueId()), a.numero(), a.tipo(), a.mensagem());
    }

    static OpcaoReferenciaDTO toDto(Opcao o) {
        return new OpcaoReferenciaDTO(str(o.id()), o.nome());
    }

    static EmbarqueDTO toDto(ItemLista item) {
        EmbarqueLinha l = item.linha();
        List<ContainerDTO> containers = item.containers().stream().map(EmbarqueListaMapper::toDto).toList();
        var av = item.avaliado();
        return new EmbarqueDTO(
                str(l.id()), l.shipmentNumber(), str(l.exportId()),
                str(l.exporterId()), l.exporterName(), str(l.importerId()), l.importerName(),
                str(l.commodityId()), l.commodity(), l.quantity(), l.unit(), l.incoterm(), l.modal(),
                str(l.navioId()), l.navioNome(), l.navioImo(),
                str(l.transportadoraId()), l.shippingCompany(), l.bookingNumber(),
                str(l.billOfLadingId()), l.freightType(),
                containers, containers.size(),
                str(l.portoOrigemId()), l.portoOrigemNome(), str(l.portoDestinoId()), l.portoDestinoNome(),
                str(l.transshipmentPortId()), l.routeDescription(),
                l.etd(), l.eta(), l.ata(), av.diasAtraso(), l.trackingUrl(),
                l.status(), av.tracking(), av.scoreRisco(),
                new DocumentacaoDTO(str(l.dueId()), str(l.reId()), str(l.invoiceId()),
                        str(l.packingListId()), str(l.certificateId()), str(l.billOfLadingId()),
                        av.documentosObrigatorios(), av.entrada().documentosPresentes()),
                null,
                new FinanceiroDTO(l.freightCost(), l.insuranceCost(), l.portCharges(),
                        total(l.freightCost(), l.insuranceCost(), l.portCharges()), l.currency()),
                new AuditoriaDTO(str(l.createdBy()), item.nomeUsuario(l.createdBy()),
                        l.createdAt() == null ? null : l.createdAt().toInstant(),
                        str(l.updatedBy()), item.nomeUsuario(l.updatedBy()),
                        l.updatedAt() == null ? null : l.updatedAt().withOffsetSameInstant(ZoneOffset.UTC).toInstant()),
                l.version());
    }

    private static ContainerDTO toDto(ContainerLinha c) {
        return new ContainerDTO(str(c.id()), c.numero(), ContainerType.fromCode(c.tipo()).orElse(null),
                c.sealNumber(), c.tara(), c.grossWeight(), c.netWeight(), c.stuffingDate());
    }

    /** Sum of the informed costs; null when none is informed. */
    private static BigDecimal total(BigDecimal... valores) {
        BigDecimal soma = null;
        for (BigDecimal v : valores) {
            if (v != null) {
                soma = soma == null ? v : soma.add(v);
            }
        }
        return soma;
    }

    private static String str(UUID id) {
        return id == null ? null : id.toString();
    }
}
