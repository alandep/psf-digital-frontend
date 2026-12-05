package com.eip.modules.compliance.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.eip.modules.compliance.domain.port.out.SequenciaLicencaPort;

/**
 * Gera o numero interno da licenca (Formula F11): {@code LIC-AAAA-NNNNN}, com AAAA o ano da data atual
 * e NNNNN a sequencia do Tenant no ano, com zeros a esquerda (5 digitos). A sequencia passa de 99999
 * sem erro: o numero apenas cresce para mais digitos. Deve rodar na transacao do cadastro.
 */
@Component
public class NumeroLicencaGenerator {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final SequenciaLicencaPort sequencia;
    private final Clock clock;

    @Autowired
    public NumeroLicencaGenerator(SequenciaLicencaPort sequencia) {
        this(sequencia, Clock.system(FUSO));
    }

    public NumeroLicencaGenerator(SequenciaLicencaPort sequencia, Clock clock) {
        this.sequencia = sequencia;
        this.clock = clock;
    }

    /** Proximo numero do Tenant no ano corrente. */
    public String gerar(UUID organizationId) {
        int ano = LocalDate.now(clock).getYear();
        return formatar(ano, sequencia.proximo(organizationId, ano));
    }

    /** Formata {@code LIC-AAAA-NNNNN}. */
    public static String formatar(int ano, long valor) {
        return String.format("LIC-%04d-%05d", ano, valor);
    }
}
