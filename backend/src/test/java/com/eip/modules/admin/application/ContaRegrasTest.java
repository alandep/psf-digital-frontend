package com.eip.modules.admin.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ContaRegrasTest {

    @Test
    void senhaSegueAMesmaRegraDoLogin() {
        assertThat(ContaService.senhaForte("abc12345")).isTrue();
        assertThat(ContaService.senhaForte("abcdefgh")).isFalse();
        assertThat(ContaService.senhaForte("12345678")).isFalse();
        assertThat(ContaService.senhaForte("a1")).isFalse();
        assertThat(ContaService.senhaForte(null)).isFalse();
    }

    @Test
    void fotoValidadaPelosBytesIniciais() {
        assertThat(ContaService.mimeImagem(new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10})).isEqualTo("image/png");
        assertThat(ContaService.mimeImagem(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0})).isEqualTo("image/jpeg");
        assertThat(ContaService.mimeImagem("RIFF0000WEBPVP8 ".getBytes())).isEqualTo("image/webp");
        assertThat(ContaService.mimeImagem("<svg onload=x>".getBytes())).isNull();
        assertThat(ContaService.nomePapel("ANALISTA")).isEqualTo("Operacional");
        assertThat(ContaService.nomePapel("GERENTE")).isEqualTo("Gerente");
    }
}
