package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.util.List;

import com.eip.modules.customs.api.CertificadosVigentesPort.Cobertura;

/** Traducao da cobertura de exigencias (porta {@code customs.api}) para a aba "Exigencias do Pais". */
public final class ExigenciaPaisMapper {

    private ExigenciaPaisMapper() {
    }

    /**
     * Uma linha por exigencia: com o certificado vigente que a cobre ({@code currentCertificateId}) ou
     * "Ausente" ({@code missing = true}) quando nao existe certificado vigente.
     */
    public static List<ExigenciaPaisDTO> paraDto(List<Cobertura> coberturas) {
        return coberturas.stream().map(ExigenciaPaisMapper::paraDto).toList();
    }

    public static ExigenciaPaisDTO paraDto(Cobertura c) {
        return new ExigenciaPaisDTO(c.exigencia().tipoCertificado(), c.exigencia().nivel(),
                c.exigencia().orgaoEmissor(), c.exigencia().prazoEstimadoDias(), c.exigencia().validadeMeses(),
                c.ausente() ? null : c.certificado().id().toString(), c.ausente());
    }
}
