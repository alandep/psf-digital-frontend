package com.eip.modules.compliance.application;

import com.eip.modules.compliance.application.LicencaVerificacaoService.DadosLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Linha;

/** Traducoes puras da linha persistida da licenca para as entradas do Motor_Compliance. */
public final class LicencaDados {

    private LicencaDados() {
    }

    /** Status persistido no vocabulario do motor; valor fora do vocabulario conta como PENDENTE (V68). */
    public static StatusLicenca status(String persistido) {
        if (persistido == null) {
            return StatusLicenca.PENDENTE;
        }
        try {
            return StatusLicenca.valueOf(persistido.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return StatusLicenca.PENDENTE;
        }
    }

    /** Dados das verificacoes de uma licenca. */
    public static DadosLicenca de(Linha l) {
        return new DadosLicenca(l.id(), status(l.status()), l.emissao(), l.validade(), l.empresaId(), l.productId(),
                l.paisDestino(), l.orgaoId(), l.exportId(), l.statusOficial());
    }
}
