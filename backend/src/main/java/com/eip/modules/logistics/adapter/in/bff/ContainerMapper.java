package com.eip.modules.logistics.adapter.in.bff;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerChipsDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerDatasDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerDemurrageDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerDetalheDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerEntradaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerIaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerInformacoesDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerKpisDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerResumoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerResumoListaDTO;
import com.eip.modules.logistics.application.ContainerApplicationService.Avaliado;
import com.eip.modules.logistics.application.ContainerApplicationService.Comando;
import com.eip.modules.logistics.application.ContainerApplicationService.Detalhe;
import com.eip.modules.logistics.application.ContainerApplicationService.IaResultado;
import com.eip.modules.logistics.application.ContainerApplicationService.Resumo;
import com.eip.modules.logistics.domain.model.ContainerSize;
import com.eip.modules.logistics.domain.model.ContainerStatus;
import com.eip.modules.logistics.domain.model.EquipmentType;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerLinha;

/** Conversao entre os resultados do servico de containers e os DTOs de {@code camelCase} do contrato. */
final class ContainerMapper {

    private ContainerMapper() {
    }

    static ContainerResumoDTO toResumo(Avaliado a) {
        ContainerLinha l = a.linha();
        return new ContainerResumoDTO(str(l.id()), l.numero(), ContainerSize.fromCode(l.tamanho()).orElse(null),
                parseEquip(l.tipoEquipamento()), ContainerStatus.valueOf(l.status()),
                a.localizacao().semDados() ? null : a.localizacao().valor(), str(l.navioId()), l.navioNome(),
                l.bookingNumber(), str(l.embarqueId()), l.embarqueNumero(), l.freeDays(), a.dias().freeRestantes(),
                a.risco(), instant(l), l.version());
    }

    static ContainerResumoListaDTO toResumoLista(Resumo r) {
        var k = r.kpis();
        return new ContainerResumoListaDTO(
                new ContainerKpisDTO(k.totalAtivos(), k.riscoDemurrage(), k.custoDemurrageTotal(), "USD",
                        k.dwellTimeMedio().semDados() ? null : k.dwellTimeMedio().valor()),
                new ContainerChipsDTO(r.todos(), r.porStatus()));
    }

    static ContainerDetalheDTO toDetalhe(Detalhe d, IaResultado ia) {
        Avaliado a = d.avaliado();
        ContainerLinha l = a.linha();
        ContainerResumoDTO r = toResumo(a);
        var dem = d.demurrage();
        Map<String, String> sem = new LinkedHashMap<>(dem.semDados());
        return new ContainerDetalheDTO(r.id(), r.containerNumber(), r.size(), r.equipmentType(), r.status(),
                r.location(), r.vesselId(), r.vesselName(), r.bookingNumber(), r.shipmentId(), r.shipmentNumber(),
                r.freeDays(), r.freeDaysRemaining(), r.demurrageRisk(), r.updatedAt(), r.version(),
                new ContainerInformacoesDTO(str(l.shipperId()), l.shipperNome(), str(l.consigneeId()),
                        l.consigneeNome(), str(l.commodityId()), l.commodityNome(), l.grossWeight(), l.sealNumber(),
                        str(l.billOfLadingId()), l.billOfLadingNumero(), str(l.portoOrigemId()),
                        l.portoOrigemNome(), str(l.portoDestinoId()), l.portoDestinoNome(), str(l.exportId()),
                        l.exportReferencia()),
                new ContainerDatasDTO(l.gateIn(), l.embarque(), l.descarga(), l.gateOut(), l.devolucao(),
                        r.updatedAt()),
                new ContainerDemurrageDTO(l.freeDays(), dem.dias().diasUsados(), dem.dias().freeRestantes(),
                        dem.dias().excedentes(), dem.taxaDemurrage(), dem.custos().custoDemurrage(),
                        dem.custos().diasDetention(), dem.custos().custoDetention(), dem.custos().custoAcumulado(),
                        dem.projecao().semDados() ? null : dem.projecao().valor(), "USD", sem),
                ia == null ? null : new ContainerIaDTO(ia.text(), ia.model(), ia.generatedAt(), ia.cached(),
                        ia.aiNotice()));
    }

    static ContainerIaDTO toIa(IaResultado ia) {
        return new ContainerIaDTO(ia.text(), ia.model(), ia.generatedAt(), ia.cached(), ia.aiNotice());
    }

    static Comando toComando(ContainerEntradaDTO e) {
        return new Comando(e.containerNumber(), e.size(), e.equipmentType(), e.shipmentId(), e.vesselId(),
                e.bookingNumber(), e.billOfLadingId(), e.commodityId(), e.shipperId(), e.consigneeId(),
                e.grossWeight(), e.sealNumber(), e.originPortId(), e.destinationPortId(), e.freeDays(),
                e.demurrageDailyRate(), e.detentionDailyRate(), e.detentionFreeDays(), e.version());
    }

    private static EquipmentType parseEquip(String v) {
        try {
            return v == null ? null : EquipmentType.valueOf(v);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static Instant instant(ContainerLinha l) {
        return l.updatedAt() == null ? null : l.updatedAt().toInstant();
    }

    private static String str(UUID id) {
        return id == null ? null : id.toString();
    }
}
