package com.eip.modules.logistics.adapter.in.bff.dto.porto;

import java.util.List;

/** "Embarques" tab: active shipments and the most recent delivered ones (max 20). */
public record PortoEmbarques(List<PortoEmbarque> ativos, List<PortoEmbarque> entreguesRecentes) {
}
