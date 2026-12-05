package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.eip.modules.compliance.application.ExigenciasPais;
import com.eip.modules.compliance.domain.motor.MotorCompliance;
import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusVerificacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.TipoVerificacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao;
import com.eip.modules.customs.api.CertificadosVigentesPort.Cobertura;
import com.eip.modules.customs.api.CertificadosVigentesPort.CertificadoVigente;
import com.eip.modules.customs.api.CertificadosVigentesPort.Exigencia;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 15: exigencias por pais cobertas
 * por certificado vigente ou "Ausente".
 *
 * <p>**Validates: Requirements 12.3**
 */
class ExigenciasPaisPropertyTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 15);

    @Provide
    Arbitrary<List<Cobertura>> coberturas() {
        Arbitrary<Cobertura> uma = net.jqwik.api.Combinators.combine(
                Arbitraries.of("FITOSSANITARIO", "ORIGEM", "QUALIDADE", "HALAL", "SANITARIO"),
                Arbitraries.of("OBRIGATORIO", "RECOMENDADO", "OPCIONAL"),
                Arbitraries.of(true, false))
                .as((tipo, nivel, coberta) -> new Cobertura(
                        new Exigencia(tipo, nivel, "MAPA", 5, 12),
                        coberta ? new CertificadoVigente(UUID.randomUUID(), "CERT-1", tipo, "VALIDO",
                                HOJE.plusDays(10)) : null));
        return uma.list().ofMinSize(0).ofMaxSize(8);
    }

    @Property(tries = 200)
    void cadaExigenciaApareceComCertificadoVigenteOuAusente(@ForAll("coberturas") List<Cobertura> entrada) {
        List<ExigenciaPaisDTO> dtos = ExigenciaPaisMapper.paraDto(entrada);

        assertThat(dtos).hasSameSizeAs(entrada);
        for (int i = 0; i < entrada.size(); i++) {
            Cobertura c = entrada.get(i);
            ExigenciaPaisDTO d = dtos.get(i);
            assertThat(d.certificateType()).isEqualTo(c.exigencia().tipoCertificado());
            assertThat(d.level()).isEqualTo(c.exigencia().nivel());
            if (c.certificado() != null) {
                assertThat(d.missing()).isFalse();
                assertThat(d.currentCertificateId()).isEqualTo(c.certificado().id().toString());
            } else {
                assertThat(d.missing()).isTrue();
                assertThat(d.currentCertificateId()).isNull();
            }
        }
    }

    @Property(tries = 200)
    void verificacaoExigenciasFalhaSeEApenasSeObrigatoriaEstaAusente(
            @ForAll("coberturas") List<Cobertura> entrada) {
        EntradaLicenca licenca = new EntradaLicenca("L1", StatusLicenca.ATIVA, HOJE.minusDays(30), HOJE.plusDays(30),
                "empresa", "produto", "CN", "orgao", 1, ExigenciasPais.paraMotor(entrada), List.of(), false, null);

        Verificacao v = new MotorCompliance().executarVerificacoes(licenca, HOJE).stream()
                .filter(x -> x.tipo() == TipoVerificacao.EXIGENCIAS_PAIS).findFirst().orElseThrow();

        boolean obrigatoriaAusente = entrada.stream()
                .anyMatch(c -> "OBRIGATORIO".equals(c.exigencia().nivel()) && c.ausente());
        assertThat(v.aplicavel()).isEqualTo(!entrada.isEmpty());
        if (!entrada.isEmpty()) {
            assertThat(v.status()).isEqualTo(
                    obrigatoriaAusente ? StatusVerificacao.NAO_CONFORME : StatusVerificacao.CONFORME);
        }
    }
}
