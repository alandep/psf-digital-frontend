package com.eip.modules.automacao.adapter.in;

import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.eip.modules.automacao.application.AutomacaoExecutor;
import com.eip.modules.automacao.domain.AutomacaoPort;
import com.eip.modules.automacao.domain.AutomacaoPort.Agendada;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

/**
 * Executor agendado das automacoes. Le a agenda (sem dado de negocio), reserva cada regra vencida com UPDATE
 * condicional (seguro com varias instancias do Cloud Run) e executa no Tenant da regra, ligando o contexto antes da
 * transacao (RLS) e limpando depois, no mesmo padrao do {@code DocumentJobWorker}.
 */
@Component
public class AutomacaoWorker {

    private static final Logger LOG = LoggerFactory.getLogger(AutomacaoWorker.class);
    private static final int LOTE = 50;
    private static final long LEASE_SEGUNDOS = 600;

    private final AutomacaoPort port;
    private final AutomacaoExecutor executor;

    public AutomacaoWorker(AutomacaoPort port, AutomacaoExecutor executor) {
        this.port = port;
        this.executor = executor;
    }

    @Scheduled(fixedDelayString = "${eip.automacao.worker.poll-ms:60000}", initialDelayString = "${eip.automacao.worker.initial-ms:30000}")
    public void executarVencidas() {
        List<Agendada> vencidas;
        try {
            vencidas = port.vencidas(Instant.now(), LOTE);
        } catch (RuntimeException e) {
            LOG.warn("automacao: falha ao ler agenda: {}", e.toString());
            return;
        }
        for (Agendada a : vencidas) {
            if (!port.reservar(a.regraId(), a.proximaExecucao(), Instant.now().plusSeconds(LEASE_SEGUNDOS))) {
                continue;
            }
            OrganizationContextHolder.set(OrganizationContext.anonymous(OrganizationId.of(a.organizationId())));
            try {
                executor.executar(a.organizationId(), a.regraId(), origem(a), null);
            } catch (RuntimeException e) {
                LOG.warn("automacao: erro ao executar regra {}: {}", a.regraId(), e.toString());
            } finally {
                OrganizationContextHolder.clear();
            }
        }
    }

    private static String origem(Agendada a) {
        return "AGENDADA";
    }
}
