package com.eip.modules.compliance.domain.motor;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaExportacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.ExigenciaPais;
import com.eip.modules.compliance.domain.motor.MotorCompliance.MotivoBloqueio;
import com.eip.modules.compliance.domain.motor.MotorCompliance.RestricaoRegulatoria;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.TipoRestricao;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/** Feature: logistica-compliance-navios-containers-licencas-producao, Property 14 (export block). */
class MotorComplianceBloqueioPropertyTest {

    private final MotorCompliance motor = new MotorCompliance();

    @Provide
    Arbitrary<EntradaExportacao> exportacoes() {
        return MotorComplianceGen.exportacoes();
    }

    @Provide
    Arbitrary<LocalDate> datas() {
        return MotorComplianceGen.datas();
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 14: Bloqueio de exportação equivale a canProceed falso
    // **Validates: Requirements 14.3, 14.4, 18.1, 18.4**
    @Property(tries = 300)
    void bloqueioEquivaleAOuDasTresRegrasECanProceedFalso(
            @ForAll("exportacoes") EntradaExportacao e, @ForAll("datas") LocalDate hoje) {
        // Oracle written independently of the engine: the three rules of F12.
        List<String> esperados = new ArrayList<>();
        for (RestricaoRegulatoria r : e.restricoes()) {
            boolean vigente = (r.vigenteDesde() == null || !r.vigenteDesde().isAfter(hoje))
                    && (r.vigenteAte() == null || !r.vigenteAte().isBefore(hoje));
            if (vigente && (r.tipo() == TipoRestricao.EMBARGO || r.tipo() == TipoRestricao.PROIBICAO)) {
                esperados.add("RESTRICAO:" + r.id());
            }
        }
        for (EntradaLicenca l : e.licencasVinculadas()) {
            boolean vencida = l.validade() != null && l.validade().isBefore(hoje)
                    && (l.statusPersistido() == StatusLicenca.ATIVA || l.statusPersistido() == StatusLicenca.PENDENTE
                            || l.statusPersistido() == StatusLicenca.EM_RENOVACAO);
            if (vencida || l.statusPersistido() == StatusLicenca.VENCIDA
                    || l.statusPersistido() == StatusLicenca.SUSPENSA
                    || l.statusPersistido() == StatusLicenca.CANCELADA) {
                esperados.add("LICENCA:" + l.id());
            }
        }
        for (ExigenciaPais x : e.exigencias()) {
            if (x.obrigatorio() && !x.certificadoVigente()) {
                esperados.add("EXIGENCIA:" + x.id());
            }
        }

        var bloqueio = motor.classificarBloqueio(e, hoje);
        assertThat(bloqueio.bloqueada()).isEqualTo(!esperados.isEmpty());
        assertThat(bloqueio.motivos()).extracting(m -> m.sourceKind() + ":" + m.sourceId())
                .containsExactlyInAnyOrderElementsOf(esperados);
        for (MotivoBloqueio m : bloqueio.motivos()) {
            assertThat(existeNaEntrada(e, m)).as("origem %s:%s", m.sourceKind(), m.sourceId()).isTrue();
        }

        var validacao = motor.validarExportacao(e, hoje);
        assertThat(validacao.canProceed()).isEqualTo(!bloqueio.bloqueada());
        assertThat(validacao.bloqueio()).isEqualTo(bloqueio);
    }

    private static boolean existeNaEntrada(EntradaExportacao e, MotivoBloqueio m) {
        return switch (m.sourceKind()) {
            case "RESTRICAO" -> e.restricoes().stream().anyMatch(r -> r.id().equals(m.sourceId()));
            case "LICENCA" -> e.licencasVinculadas().stream().anyMatch(l -> l.id().equals(m.sourceId()));
            case "EXIGENCIA" -> e.exigencias().stream().anyMatch(x -> x.id().equals(m.sourceId()));
            default -> false;
        };
    }
}
