package com.eip.modules.compliance.application;

import java.util.List;

import com.eip.modules.compliance.domain.motor.MotorCompliance.ExigenciaPais;
import com.eip.modules.customs.api.CertificadosVigentesPort.Cobertura;

/**
 * Traducao da cobertura de exigencias (porta {@code customs.api}) para a entrada do Motor_Compliance.
 * Funcao pura. A traducao para a aba "Exigencias do Pais" e {@code ExigenciaPaisMapper} (camada BFF).
 */
public final class ExigenciasPais {

    /** Nivel que obriga certificado vigente (Formula F8, EXIGENCIAS_PAIS). */
    public static final String NIVEL_OBRIGATORIO = "OBRIGATORIO";

    private ExigenciasPais() {
    }

    /** Entrada do motor: obrigatoria = nivel OBRIGATORIO; vigente = existe certificado vigente. */
    public static List<ExigenciaPais> paraMotor(List<Cobertura> coberturas) {
        return coberturas.stream()
                .map(c -> new ExigenciaPais(c.exigencia().tipoCertificado(),
                        NIVEL_OBRIGATORIO.equals(c.exigencia().nivel()), !c.ausente()))
                .toList();
    }
}
