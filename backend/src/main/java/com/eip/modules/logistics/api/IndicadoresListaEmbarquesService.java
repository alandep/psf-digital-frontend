package com.eip.modules.logistics.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;

/**
 * Parte do Motor_Indicadores dedicada a lista de embarques: deriva atraso, score e status de
 * tracking (via {@link MotorIndicadoresService}, unica fonte de calculo), resume o conjunto
 * filtrado e gera os alertas da lista. Funcoes puras; a data atual e sempre parametro.
 */
@Component
public class IndicadoresListaEmbarquesService {

    /** Documentos considerados obrigatorios por embarque: DU-E, RE, Invoice, Packing List e BL. */
    public static final int DOCUMENTOS_OBRIGATORIOS = 5;

    public static final String ALERTA_ETA_VENCIDA = "ETA_VENCIDA";
    public static final String ALERTA_ATRASO = "ATRASO";
    public static final String ALERTA_DOCUMENTOS_PENDENTES = "DOCUMENTOS_PENDENTES";
    public static final String ALERTA_CERTIFICADO_VENCIDO = "CERTIFICADO_VENCIDO";

    private static final String SEM_UNIDADE = "SEM_UNIDADE";

    private final MotorIndicadoresService motor;

    public IndicadoresListaEmbarquesService(MotorIndicadoresService motor) {
        this.motor = motor;
    }

    /** Dados brutos de um embarque necessarios para os indicadores da lista. */
    public record Entrada(
            UUID id,
            String numero,
            ShipmentStatus status,
            LocalDate eta,
            LocalDate ata,
            BigDecimal quantidade,
            String unidade,
            int documentosPresentes,
            LocalDate certificadoValidade,
            Double taxaAtrasoTransportadora,
            Double taxaAtrasoPorto) {
    }

    /** Embarque com os indicadores derivados. */
    public record Avaliado(
            Entrada entrada,
            int diasAtraso,
            int scoreRisco,
            TrackingStatus tracking,
            int documentosObrigatorios) {
    }

    /** Resumo do conjunto filtrado. */
    public record Resumo(
            int total,
            Map<String, Integer> porStatusEmbarque,
            Map<String, Integer> porStatusTracking,
            int embarquesAtivos,
            Map<String, BigDecimal> somaQuantidadePorUnidade) {
    }

    /** Alerta de um embarque. */
    public record Alerta(UUID embarqueId, String numero, String tipo, String mensagem) {
    }

    public Avaliado avaliar(Entrada e, LocalDate hoje) {
        int dias = motor.calcularDiasAtraso(e.eta(), e.ata(), hoje);
        int score = motor.calcularScoreRiscoEmbarque(dias, e.eta(), hoje, DOCUMENTOS_OBRIGATORIOS,
                e.documentosPresentes(), e.taxaAtrasoTransportadora(), e.taxaAtrasoPorto());
        return new Avaliado(e, dias, score, motor.derivarStatusTracking(dias, score), DOCUMENTOS_OBRIGATORIOS);
    }

    /**
     * Resume o conjunto: total, contagens por status de embarque e de tracking (todas as chaves
     * presentes, com zero), embarques ativos (nem ENTREGUE nem CANCELADO) e soma das
     * quantidades por unidade. As somas por status sempre fecham no total.
     */
    public Resumo resumir(Collection<Avaliado> itens) {
        Map<ShipmentStatus, Integer> porStatus = new EnumMap<>(ShipmentStatus.class);
        for (ShipmentStatus s : ShipmentStatus.values()) {
            porStatus.put(s, 0);
        }
        Map<TrackingStatus, Integer> porTracking = new EnumMap<>(TrackingStatus.class);
        for (TrackingStatus t : TrackingStatus.values()) {
            porTracking.put(t, 0);
        }
        Map<String, BigDecimal> soma = new LinkedHashMap<>();
        List<ShipmentStatus> statuses = new ArrayList<>();
        for (Avaliado a : itens) {
            Entrada e = a.entrada();
            porStatus.merge(e.status(), 1, Integer::sum);
            porTracking.merge(a.tracking(), 1, Integer::sum);
            statuses.add(e.status());
            if (e.quantidade() != null) {
                String unidade = e.unidade() == null || e.unidade().isBlank() ? SEM_UNIDADE : e.unidade();
                soma.merge(unidade, e.quantidade(), BigDecimal::add);
            }
        }
        Map<String, Integer> status = new LinkedHashMap<>();
        porStatus.forEach((k, v) -> status.put(k.name(), v));
        Map<String, Integer> tracking = new LinkedHashMap<>();
        porTracking.forEach((k, v) -> tracking.put(k.label(), v));
        return new Resumo(itens.size(), status, tracking,
                (int) motor.contarEmbarquesAtivos(statuses), soma);
    }

    /**
     * Alertas dos embarques ativos: ETA vencida sem ATA, atraso &gt; 0, documentos obrigatorios
     * pendentes e certificado vencido.
     */
    public List<Alerta> gerarAlertas(Collection<Avaliado> itens, LocalDate hoje) {
        List<Alerta> alertas = new ArrayList<>();
        for (Avaliado a : itens) {
            Entrada e = a.entrada();
            if (e.status() == ShipmentStatus.ENTREGUE || e.status() == ShipmentStatus.CANCELADO) {
                continue;
            }
            String ref = e.numero() == null ? e.id().toString() : e.numero();
            if (e.eta() != null && e.ata() == null && e.eta().isBefore(hoje)) {
                alertas.add(new Alerta(e.id(), e.numero(), ALERTA_ETA_VENCIDA,
                        "ETA vencida sem ATA no embarque " + ref));
            }
            if (a.diasAtraso() > 0) {
                alertas.add(new Alerta(e.id(), e.numero(), ALERTA_ATRASO,
                        "Embarque " + ref + " com " + a.diasAtraso() + " dia(s) de atraso"));
            }
            int pendentes = a.documentosObrigatorios() - Math.min(e.documentosPresentes(), a.documentosObrigatorios());
            if (pendentes > 0) {
                alertas.add(new Alerta(e.id(), e.numero(), ALERTA_DOCUMENTOS_PENDENTES,
                        "Embarque " + ref + " com " + pendentes + " documento(s) pendente(s)"));
            }
            if (e.certificadoValidade() != null && e.certificadoValidade().isBefore(hoje)) {
                alertas.add(new Alerta(e.id(), e.numero(), ALERTA_CERTIFICADO_VENCIDO,
                        "Certificado vencido no embarque " + ref));
            }
        }
        return alertas;
    }
}
