package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.LogisticaIndicadoresPort;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.api.MotorIndicadoresService.CargaFrete;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.FiltroBase;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Implements {@link LogisticaIndicadoresPort}: thin adapter over {@link EmbarqueConsultaPort}
 * that feeds {@link MotorIndicadoresService}; delay and freight per tonne are computed by the
 * engine, never re-implemented here. Freight follows the carriers screen: delivered shipments
 * with freight in BRL (or without currency) and a known quantity in tonnes.
 */
@Service
@RequiredArgsConstructor
public class LogisticaIndicadoresService implements LogisticaIndicadoresPort {

    static final String SEM_ATRASO = "Sem embarques com ETA no periodo";

    private final EmbarqueConsultaPort consulta;
    private final MotorIndicadoresService motor;

    @Override
    @Transactional(readOnly = true)
    public ResumoLogistico resumo(LocalDate inicio, LocalDate fim) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        List<EmbarqueLinha> linhas = consulta.buscar(org,
                new FiltroBase(null, null, null, null, null, inicio, fim));
        LocalDate hoje = LocalDate.now();

        long ativos = motor.contarEmbarquesAtivos(linhas.stream().map(EmbarqueLinha::status).toList());

        BigDecimal somaAtraso = BigDecimal.ZERO;
        long comEta = 0;
        List<CargaFrete> cargas = new ArrayList<>();
        for (EmbarqueLinha l : linhas) {
            if (l.status() == ShipmentStatus.CANCELADO) {
                continue;
            }
            if (l.eta() != null) {
                somaAtraso = somaAtraso.add(BigDecimal.valueOf(motor.calcularDiasAtraso(l.eta(), l.ata(), hoje)));
                comEta++;
            }
            if (l.status() == ShipmentStatus.ENTREGUE && l.freightCost() != null && emBrl(l.currency())) {
                BigDecimal ton = motor.converterParaToneladas(l.quantity(), l.unit());
                if (ton != null && ton.signum() > 0) {
                    cargas.add(new CargaFrete(l.freightCost(), ton));
                }
            }
        }
        Indicador<BigDecimal> atraso = comEta == 0
                ? Indicador.semDados(SEM_ATRASO)
                : Indicador.de(somaAtraso.divide(BigDecimal.valueOf(comEta), 2, RoundingMode.HALF_UP));
        return new ResumoLogistico(linhas.size(), ativos, atraso, motor.calcularCustoPorTonelada(cargas));
    }

    private static boolean emBrl(String moeda) {
        return moeda == null || moeda.isBlank() || "BRL".equalsIgnoreCase(moeda.trim());
    }
}
