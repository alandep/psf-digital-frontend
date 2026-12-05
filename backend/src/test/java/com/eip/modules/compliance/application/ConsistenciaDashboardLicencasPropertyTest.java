package com.eip.modules.compliance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.eip.modules.compliance.api.ExportacaoBloqueadaPort;
import com.eip.modules.compliance.api.LicencaIndicadoresPort.Indicadores;
import com.eip.modules.compliance.application.LicencaApplicationService.Kpis;
import com.eip.modules.compliance.application.LicencaFiltroMotor.Filtro;
import com.eip.modules.compliance.domain.model.LicencaStatus;
import com.eip.modules.compliance.domain.motor.MotorCompliance;
import com.eip.modules.compliance.domain.motor.MotorCompliance.KpisLicencas;
import com.eip.modules.compliance.domain.motor.MotorCompliance.LicencaResumo;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Linha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 16 (parte compliance): para conjuntos
 * aleatorios de licencas, os indicadores que o dashboard consome pela porta {@code LicencaIndicadoresPort} e o
 * KPI de exportacoes bloqueadas ({@code ExportacaoBloqueadaPort}) coincidem com os KPIs da Tela_Licencas e com o
 * calculo direto do Motor_Compliance (F7). Os embarques ativos de Navios, Containers e Embarques coincidem em
 * {@code ConsistenciaIndicadoresPropertyTest}, {@code NavioApplicationServicePropertyTest} e
 * {@code MotorIndicadoresContainersPropertyTest}.
 *
 * <p><b>Validates: Requirements 3.9, 27.2, 27.3, 27.4, 27.9</b>
 */
class ConsistenciaDashboardLicencasPropertyTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final LocalDate HOJE = LocalDate.of(2025, 6, 15);
    private static final Clock RELOGIO = Clock.fixed(Instant.parse("2025-06-15T12:00:00Z"), ZoneOffset.UTC);
    private final MotorCompliance motor = new MotorCompliance();

    @Property(tries = 200)
    void indicadoresDoDashboardIguaisAosKpisDaTelaLicencas(@ForAll long seed) {
        Random r = new Random(seed);
        List<Linha> linhas = new ArrayList<>();
        int n = r.nextInt(25);
        for (int i = 0; i < n; i++) {
            linhas.add(linha(r));
        }
        long bloqueadas = r.nextInt(6);

        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), UUID.randomUUID()));
        try {
            LicencaGestaoPort gestao = (LicencaGestaoPort) Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[] {LicencaGestaoPort.class}, (p, m, a) -> {
                        if (m.getName().equals("listar")) {
                            return linhas;
                        }
                        if (m.getName().equals("verificacoesRecentes")) {
                            return Map.of();
                        }
                        throw new UnsupportedOperationException(m.getName());
                    });
            ExportacaoBloqueadaPort porta = new ExportacaoBloqueadaPort() {
                @Override
                public long contarBloqueadas() {
                    return bloqueadas;
                }

                @Override
                public List<ExportacaoBloqueada> listarBloqueadas() {
                    return List.of();
                }

                @Override
                public boolean estaBloqueada(UUID exportId) {
                    return false;
                }
            };
            LicencaApplicationService service = new LicencaApplicationService(gestao, null, null, null, null, null,
                    null, porta, RELOGIO);

            Indicadores dash = service.indicadores();
            Kpis tela = service.kpis(Filtro.vazio());

            List<LicencaResumo> resumos = linhas.stream().map(l -> new LicencaResumo(l.id().toString(),
                    LicencaDados.status(l.status()), l.validade(), l.score(), List.of())).toList();
            KpisLicencas esperado = motor.calcularKpis(resumos, HOJE);

            assertThat(dash.total()).isEqualTo(tela.licencas().total()).isEqualTo(esperado.total()).isEqualTo(n);
            assertThat(dash.ativas()).isEqualTo(tela.licencas().ativas()).isEqualTo(esperado.ativas());
            assertThat(dash.vencidas()).isEqualTo(tela.licencas().vencidas()).isEqualTo(esperado.vencidas());
            assertThat(dash.vencendo30Dias()).isEqualTo(tela.licencas().vencendo30Dias())
                    .isEqualTo(esperado.vencendo30Dias());
            assertThat(dash.naoConformidades()).isEqualTo(tela.licencas().naoConformidades())
                    .isEqualTo(esperado.naoConformidades());
            assertThat(tela.exportacoesBloqueadas()).isEqualTo(porta.contarBloqueadas()).isEqualTo(bloqueadas);
            if (esperado.scoreComplianceMedio().semDados()) {
                assertThat(dash.scoreComplianceMedio()).isNull();
            } else {
                assertThat(dash.scoreComplianceMedio())
                        .isEqualByComparingTo(esperado.scoreComplianceMedio().valor());
            }
        } finally {
            OrganizationContextHolder.clear();
        }
    }

    private static Linha linha(Random r) {
        LicencaStatus[] st = LicencaStatus.values();
        UUID id = new UUID(r.nextLong(), r.nextLong());
        LocalDate validade = r.nextInt(5) == 0 ? null : HOJE.plusDays(r.nextInt(200) - 100);
        Integer score = r.nextInt(4) == 0 ? null : r.nextInt(101);
        return new Linha(id, ORG, "LIC-" + id, null, "EXPORTACAO", st[r.nextInt(st.length)].name(), null, "Empresa",
                null, "Soja", null, "US", "Estados Unidos", null, "MAPA", null, null, null, null, null, null,
                HOJE.minusDays(400), validade, score, null, null, null, null, null, null, 0L);
    }
}
