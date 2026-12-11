package com.eip.modules.superadmin.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.superadmin.application.ConvitesExperimentacaoService.Entrada;
import com.eip.modules.superadmin.application.ConvitesExperimentacaoService.Normalizado;
import com.eip.modules.superadmin.domain.port.out.ConvitesPort.Convite;
import com.eip.modules.superadmin.domain.port.out.ConvitesPort.Uso;

/** Regras puras dos Convites de Experimentação. */
class ConvitesExperimentacaoRegrasTest {

    private static Entrada entrada(String pais, String cnpj, Integer dias, List<String> modulos) {
        return new Entrada("Gilton Tavares dos Santos", " Gilton@PrimeADA.com.br ", "+55 (13) 99115-9624",
                "Prime Assessoria Aduaneira", pais, cnpj, null, null, "Assessoria aduaneira", dias, modulos, null, null,
                true, "Apresentação em 06/10");
    }

    private static Convite convite(String status, OffsetDateTime expira) {
        return new Convite(UUID.randomUUID(), "N", "a@b.com", null, "E", "BR", null, null, null, null, 30,
                Set.of("mod.export"), null, null, false, null, status, "h", expira, null, 1, null, null,
                UUID.randomUUID(), UUID.randomUUID(), null, null, null, null, null, OffsetDateTime.now(),
                OffsetDateTime.now(), 0);
    }

    @Test
    void normalizaEmailTelefoneInternacionalECnpjOpcional() {
        Normalizado n = ConvitesExperimentacaoService.normalizar(entrada("br", null, 30, List.of("mod.export")));
        assertThat(n.email()).isEqualTo("gilton@primeada.com.br");
        assertThat(n.telefone()).isEqualTo("+5513991159624");
        assertThat(n.pais()).isEqualTo("BR");
        assertThat(n.cnpj()).isNull();
        assertThat(ConvitesExperimentacaoService.erros(n, null)).isEmpty();
    }

    @Test
    void cnpjInformadoPrecisaSerValidoEEstrangeiraNaoUsaCnpj() {
        Normalizado invalido = ConvitesExperimentacaoService.normalizar(entrada("BR", "11.111.111/1111-11", 30,
                List.of("mod.export")));
        assertThat(ConvitesExperimentacaoService.erros(invalido, null)).containsKey("cnpj");
        Normalizado portugal = ConvitesExperimentacaoService.normalizar(entrada("PT", "12345678000195", 30,
                List.of("mod.export")));
        assertThat(portugal.cnpj()).isNull();
        assertThat(ConvitesExperimentacaoService.erros(portugal, null)).isEmpty();
    }

    @Test
    void periodoEModulosSaoValidados() {
        assertThat(ConvitesExperimentacaoService.erros(ConvitesExperimentacaoService.normalizar(
                entrada("BR", null, 45, List.of("mod.export"))), null)).containsKey("diasTeste");
        assertThat(ConvitesExperimentacaoService.erros(ConvitesExperimentacaoService.normalizar(
                entrada("BR", null, 30, List.of())), null)).containsKey("modulos");
        assertThat(ConvitesExperimentacaoService.erros(ConvitesExperimentacaoService.normalizar(
                entrada("BR", null, 30, List.of("mod.inexistente"))), null)).containsKey("modulos");
        assertThat(ConvitesExperimentacaoService.normalizar(entrada("BR", null, null, List.of("mod.export"))).dias())
                .isEqualTo(30);
    }

    @Test
    void limitesNegativosSaoRecusados() {
        Entrada e = new Entrada("Nome Teste", "a@b.com", null, "Empresa", "BR", null, null, null, null, 30,
                List.of("mod.export"), new BigDecimal("-1"), null, false, null);
        assertThat(ConvitesExperimentacaoService.erros(ConvitesExperimentacaoService.normalizar(e), e))
                .containsKey("limites");
    }

    @Test
    void statusDerivadoExpiraLinkVencidoEConverteAssinaturaPaga() {
        OffsetDateTime agora = OffsetDateTime.now();
        assertThat(ConvitesExperimentacaoService.statusDerivado(convite("PENDENTE", agora.minusMinutes(1)), agora,
                null)).isEqualTo("EXPIRADO");
        assertThat(ConvitesExperimentacaoService.statusDerivado(convite("PENDENTE", agora.plusDays(1)), agora, null))
                .isEqualTo("PENDENTE");
        Uso pago = new Uso(agora, 3, 10, 2, 5, 4, "ACTIVE", null, true);
        Uso trial = new Uso(agora, 3, 10, 2, 5, 4, "TRIALING", agora.plusDays(10), false);
        assertThat(ConvitesExperimentacaoService.statusDerivado(convite("ATIVADO", null), agora, pago))
                .isEqualTo("CONVERTIDO");
        assertThat(ConvitesExperimentacaoService.statusDerivado(convite("ATIVADO", null), agora, trial))
                .isEqualTo("ATIVADO");
        assertThat(ConvitesExperimentacaoService.statusDerivado(convite("REVOGADO", agora.minusDays(1)), agora, null))
                .isEqualTo("REVOGADO");
    }

    @Test
    void tokenAleatorioDeUsoUnicoGuardadoSoComoHash() {
        String a = ConvitesExperimentacaoService.novoToken();
        String b = ConvitesExperimentacaoService.novoToken();
        assertThat(a).hasSize(43).isNotEqualTo(b);
        assertThat(ConvitesExperimentacaoService.hash(a)).hasSize(64).isNotEqualTo(a)
                .isEqualTo(ConvitesExperimentacaoService.hash(a));
    }

    @Test
    void cnpjValido() {
        assertThat(ConvitesExperimentacaoService.cnpjValido("11.222.333/0001-81")).isTrue();
        assertThat(ConvitesExperimentacaoService.cnpjValido("11.222.333/0001-82")).isFalse();
    }
}
