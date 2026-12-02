package com.eip.modules.reference.domain.port.out;

import java.util.List;

import com.eip.modules.reference.domain.port.in.ConsultarReferenciasUseCase.PortoView;

/** Porta de saída: leitura de portos globais e da organização atual (via RLS). */
public interface PortoReferenciaPort {

    /** Portos de {@code porto_referencia} ativos. {@code tipo} ORIGEM/DESTINO (AMBOS sempre incluso) ou null. */
    List<PortoView> globais(String tipo);

    /** Portos da tabela {@code porto} visíveis à organização atual. */
    List<PortoView> daOrganizacao();
}
