package com.eip.modules.admin.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

import com.eip.modules.admin.TenantSignupApi.InvitedTenant;

/** Validações da ativação por convite: CPF ou documento estrangeiro; CNPJ só para empresa brasileira. */
class ConviteSignupValidacaoTest {

    private static InvitedTenant brasileiro(String cpf, String cnpj) {
        return new InvitedTenant("Gilton Tavares dos Santos", "gilton@primeada.com.br", "+5513991159624", "SenhaForte1",
                cpf, null, null, null, "Prime Assessoria Aduaneira Ltda", "Prime", "Assessoria", "BR", cnpj, null, null,
                30, Set.of("mod.export"), null, null);
    }

    private static InvitedTenant estrangeiro(String docTipo, String docNumero, String docPais, String taxIdType,
            String taxId) {
        return new InvitedTenant("Douglas de Lima", "douglas@brazilianlook.com.br", null, "SenhaForte1", null, docTipo,
                docNumero, docPais, "Brazilian Look Lda", null, null, "PT", null, taxIdType, taxId, 30,
                Set.of("mod.export"), null, null);
    }

    @Test
    void brasileiroComCpfECnpjValidos() {
        assertThat(ConviteSignupService.validar(brasileiro("529.982.247-25", "11.222.333/0001-81"))).isEmpty();
    }

    @Test
    void empresaBrasileiraExigeCnpjValido() {
        assertThat(ConviteSignupService.validar(brasileiro("529.982.247-25", null))).containsKey("cnpj");
        assertThat(ConviteSignupService.validar(brasileiro("529.982.247-25", "11.222.333/0001-82"))).containsKey("cnpj");
    }

    @Test
    void cpfInformadoPrecisaSerValido() {
        assertThat(ConviteSignupService.validar(brasileiro("111.111.111-11", "11.222.333/0001-81"))).containsKey("cpf");
    }

    @Test
    void estrangeiroSemCpfInformaDocumentoEPais() {
        assertThat(ConviteSignupService.validar(estrangeiro("PASSAPORTE", "CB123456", "pt", null, null))).isEmpty();
        assertThat(ConviteSignupService.validar(estrangeiro(null, null, null, null, null)))
                .containsKeys("docTipo", "docNumero", "docPais");
    }

    @Test
    void empresaEstrangeiraComDocumentoFiscalPrecisaDoTipo() {
        assertThat(ConviteSignupService.validar(estrangeiro("NIF", "123456789", "PT", "NIF", "PT123456789"))).isEmpty();
        assertThat(ConviteSignupService.validar(estrangeiro("NIF", "123456789", "PT", null, "PT123456789")))
                .containsKey("taxIdType");
    }

    @Test
    void senhaCurtaEPeriodoInvalido() {
        InvitedTenant t = new InvitedTenant("Nome", "a@b.com", null, "curta", "529.982.247-25", null, null, null, "Empresa",
                null, null, "BR", "11.222.333/0001-81", null, null, 45, Set.of(), null, null);
        assertThat(ConviteSignupService.validar(t)).containsKeys("senha", "diasTeste", "modulos");
    }

    @Test
    void telefoneInternacionalECnpjFormatado() {
        assertThat(ConviteSignupService.telefone("+421 948 877 734")).isEqualTo("+421948877734");
        assertThat(ConviteSignupService.telefone("  ")).isNull();
        assertThat(ConviteSignupService.formatarCnpj("11222333000181")).isEqualTo("11.222.333/0001-81");
    }

    @Test
    void hashDoCpfIgualAoDoLogin() {
        // SHA-256 dos dígitos, o mesmo usado pelo AuthService e pelo cadastro público.
        assertThat(ConviteSignupService.cpfHash("529.982.247-25"))
                .isEqualTo(ConviteSignupService.cpfHash("52998224725")).hasSize(64);
    }
}
