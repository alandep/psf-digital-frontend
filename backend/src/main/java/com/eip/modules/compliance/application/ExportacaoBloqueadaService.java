package com.eip.modules.compliance.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.ExportacaoBloqueadaPort;
import com.eip.modules.compliance.domain.motor.MotorCompliance.ClassificacaoBloqueio;
import com.eip.modules.compliance.api.ExportacaoLeituraPort;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Exportacao;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Exportacoes bloqueadas (Formula F12): mesma funcao {@code classificarBloqueio} de Validar Exportacao, aplicada as
 * exportacoes nao concluidas do Tenant (shipped = false e status diferente de CANCELADA). Sem exportacao, zero e
 * lista vazia. Nao altera {@code ComplianceAlertCountPort}.
 */
@Service
public class ExportacaoBloqueadaService implements ExportacaoBloqueadaPort {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final ExportacaoLeituraPort exportacoes;
    private final ValidacaoExportacaoService validacao;
    private final Clock clock;

    @Autowired
    public ExportacaoBloqueadaService(ExportacaoLeituraPort exportacoes, ValidacaoExportacaoService validacao) {
        this(exportacoes, validacao, Clock.system(FUSO));
    }

    public ExportacaoBloqueadaService(ExportacaoLeituraPort exportacoes, ValidacaoExportacaoService validacao,
            Clock clock) {
        this.exportacoes = exportacoes;
        this.validacao = validacao;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public long contarBloqueadas() {
        return listarBloqueadas().size();
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExportacaoBloqueada> listarBloqueadas() {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        LocalDate hoje = LocalDate.now(clock);
        List<ExportacaoBloqueada> out = new ArrayList<>();
        for (Exportacao e : exportacoes.naoConcluidas(org)) {
            ClassificacaoBloqueio c = validacao.classificar(org, e, hoje);
            if (c.bloqueada()) {
                out.add(new ExportacaoBloqueada(e.id(), e.referencia(), c.motivos().stream()
                        .map(m -> new Motivo(m.regra().name(), m.descricao(), m.sourceKind(), m.sourceId()))
                        .toList()));
            }
        }
        return List.copyOf(out);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean estaBloqueada(UUID exportId) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        return exportacoes.porId(org, exportId).filter(Exportacao::naoConcluida)
                .map(e -> validacao.classificar(org, e, LocalDate.now(clock)).bloqueada()).orElse(false);
    }
}
