package com.eip.modules.integration.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class IntegrationSecretCipherTest {

    private static String key(int fill) {
        byte[] k = new byte[32];
        java.util.Arrays.fill(k, (byte) fill);
        return Base64.getEncoder().encodeToString(k);
    }

    @Test
    void roundTripsAndUsesRandomIv() {
        IntegrationSecretCipher c = new IntegrationSecretCipher(key(7), true);
        String a = c.encrypt("meu-client-secret");
        String b = c.encrypt("meu-client-secret");
        assertThat(a).startsWith("v1:").isNotEqualTo(b).doesNotContain("meu-client-secret");
        assertThat(c.decrypt(a)).isEqualTo("meu-client-secret");
        assertThat(c.decrypt(b)).isEqualTo("meu-client-secret");
    }

    @Test
    void anotherKeyCannotDecryptAndTamperingIsDetected() {
        String stored = new IntegrationSecretCipher(key(1), true).encrypt("segredo");
        IntegrationSecretCipher other = new IntegrationSecretCipher(key(2), true);
        assertThatThrownBy(() -> other.decrypt(stored)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> other.decrypt("v2:abc")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingKeyFailsWhenRequiredAndFallsBackToDevKeyOtherwise() {
        assertThatThrownBy(() -> new IntegrationSecretCipher("", true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("EIP_INTEGRATION_ENCRYPTION_KEY");
        IntegrationSecretCipher dev = new IntegrationSecretCipher("", false);
        assertThat(dev.decrypt(dev.encrypt("x"))).isEqualTo("x");
    }

    @Test
    void rejectsMalformedKeys() {
        assertThatThrownBy(() -> new IntegrationSecretCipher("%%%", true)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new IntegrationSecretCipher(Base64.getEncoder().encodeToString(new byte[16]), true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("32 bytes");
    }
}