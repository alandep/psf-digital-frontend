package com.eip.modules.compliance.domain.motor;

import static org.assertj.core.api.Assertions.assertThat;

import com.eip.modules.compliance.domain.motor.MotorCompliance.Risco;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import org.junit.jupiter.api.Test;

class MotorComplianceRiscoTest {

    private final MotorCompliance motor = new MotorCompliance();

    @Test
    void faixasDeRiscoNosLimites() {
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 100).valor()).isEqualTo(Risco.MUITO_BAIXO);
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 90).valor()).isEqualTo(Risco.MUITO_BAIXO);
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 89).valor()).isEqualTo(Risco.BAIXO);
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 75).valor()).isEqualTo(Risco.BAIXO);
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 74).valor()).isEqualTo(Risco.MEDIO);
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 60).valor()).isEqualTo(Risco.MEDIO);
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 59).valor()).isEqualTo(Risco.ALTO);
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 40).valor()).isEqualTo(Risco.ALTO);
        assertThat(motor.derivarRisco(StatusLicenca.ATIVA, 39).valor()).isEqualTo(Risco.CRITICO);
    }

    @Test
    void statusImpeditivoECriticoMesmoSemScore() {
        assertThat(motor.derivarRisco(StatusLicenca.VENCIDA, null).valor()).isEqualTo(Risco.CRITICO);
        assertThat(motor.derivarRisco(StatusLicenca.SUSPENSA, 95).valor()).isEqualTo(Risco.CRITICO);
        assertThat(motor.derivarRisco(StatusLicenca.PENDENTE, null).semDados()).isTrue();
    }
}
