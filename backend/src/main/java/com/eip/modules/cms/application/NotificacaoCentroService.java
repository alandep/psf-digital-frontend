package com.eip.modules.cms.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.cms.domain.port.out.NotificacaoCentroPort;
import com.eip.modules.cms.domain.port.out.NotificacaoCentroPort.Linha;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;

/**
 * Central de Notificacoes (docs/notificacoes-contract.md): notificacoes do usuario e do Tenant (automacoes, alertas
 * do sistema), com leitura individual. KPIs: nao lidas, criticas nao lidas, recebidas hoje e nos ultimos 7 dias.
 */
@Service
public class NotificacaoCentroService {

    private static final int JANELA = 500;
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final NotificacaoCentroPort port;

    public NotificacaoCentroService(NotificacaoCentroPort port) {
        this.port = port;
    }

    /** {@code status}: TODAS, NAO_LIDAS ou LIDAS. */
    public record Filtro(String q, String canal, String prioridade, String categoria, String status) {
    }

    public record Kpis(long naoLidas, long criticas, long hoje, long semana) {
    }

    @Transactional(readOnly = true)
    public List<Linha> listar(Filtro f) {
        String q = Campos.norm(f == null ? null : f.q());
        return port.listar(org(), usuario(), JANELA).stream()
                .filter(n -> f == null || Campos.vazio(f.canal()) || f.canal().equals(n.canal()))
                .filter(n -> f == null || Campos.vazio(f.prioridade()) || f.prioridade().equals(n.prioridade()))
                .filter(n -> f == null || Campos.vazio(f.categoria()) || f.categoria().equals(n.categoria()))
                .filter(n -> f == null || Campos.vazio(f.status()) || "TODAS".equals(f.status())
                        || ("NAO_LIDAS".equals(f.status()) ? !n.lida() : n.lida()))
                .filter(n -> q.isEmpty() || Campos.norm(n.titulo()).contains(q) || Campos.norm(n.mensagem()).contains(q)
                        || Campos.norm(n.origem()).contains(q))
                .toList();
    }

    @Transactional(readOnly = true)
    public Kpis kpis() {
        List<Linha> l = port.listar(org(), usuario(), JANELA);
        Instant inicioHoje = LocalDate.now(FUSO).atStartOfDay(FUSO).toInstant();
        Instant semana = Instant.now().minus(7, ChronoUnit.DAYS);
        return new Kpis(l.stream().filter(n -> !n.lida()).count(),
                l.stream().filter(n -> !n.lida() && "CRITICA".equals(n.prioridade())).count(),
                l.stream().filter(n -> !n.criadaEm().isBefore(inicioHoje)).count(),
                l.stream().filter(n -> !n.criadaEm().isBefore(semana)).count());
    }

    @Transactional(readOnly = true)
    public List<Linha> recentes(int limite) {
        return port.listar(org(), usuario(), Math.max(1, Math.min(limite, 20)));
    }

    @Transactional(readOnly = true)
    public long naoLidas() {
        return port.naoLidas(org(), usuario());
    }

    @Transactional
    public void marcar(UUID id, boolean lida) {
        if (!port.marcar(org(), usuario(), id, lida)) {
            throw new ResourceNotFoundException("NOTIFICATION_NOT_FOUND", "Notifica\u00e7\u00e3o n\u00e3o encontrada");
        }
    }

    @Transactional
    public int marcarTodas() {
        long antes = port.naoLidas(org(), usuario());
        port.marcarTodas(org(), usuario());
        return (int) antes;
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
