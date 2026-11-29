package com.eip.modules.integration.application;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * Cifra credenciais de integracao em repouso com AES-256-GCM (IV aleatorio de 12
 * bytes, tag de 128 bits). Formato: {@code "v1:" + base64(iv || ciphertext+tag)}.
 *
 * <p>Chave: {@code eip.integration.encryption-key} (env
 * {@code EIP_INTEGRATION_ENCRYPTION_KEY}, base64 de 32 bytes). Se ausente e
 * {@code eip.integration.key-required=true} (cloud), a aplicacao nao sobe; fora
 * disso usa uma chave FIXA de desenvolvimento e registra WARN.
 */
@Slf4j
@Component
public class IntegrationSecretCipher {

    private static final String PREFIX = "v1:";
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int KEY_VERSION = 1;
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";

    private final SecureRandom random = new SecureRandom();
    private final SecretKeySpec key;

    public IntegrationSecretCipher(
            @Value("${eip.integration.encryption-key:}") String base64Key,
            @Value("${eip.integration.key-required:false}") boolean required) {
        byte[] raw;
        if (base64Key == null || base64Key.isBlank()) {
            if (required) {
                throw new IllegalStateException(
                        "EIP_INTEGRATION_ENCRYPTION_KEY (base64 de 32 bytes) e obrigatoria neste ambiente");
            }
            log.warn("EIP_INTEGRATION_ENCRYPTION_KEY ausente: usando chave de DESENVOLVIMENTO para credenciais "
                    + "de integracao. Nunca use esta configuracao em producao.");
            raw = sha256("eip-dev-only-integration-key".getBytes(StandardCharsets.UTF_8));
        } else {
            try {
                raw = Base64.getDecoder().decode(base64Key.trim());
            } catch (IllegalArgumentException ex) {
                throw new IllegalStateException("EIP_INTEGRATION_ENCRYPTION_KEY nao e um base64 valido");
            }
            if (raw.length != 32) {
                throw new IllegalStateException(
                        "EIP_INTEGRATION_ENCRYPTION_KEY deve decodificar para 32 bytes (AES-256)");
            }
        }
        this.key = new SecretKeySpec(raw, "AES");
    }

    public int keyVersion() {
        return KEY_VERSION;
    }

    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_BYTES];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] payload = ByteBuffer.allocate(iv.length + ciphertext.length).put(iv).put(ciphertext).array();
            return PREFIX + Base64.getEncoder().encodeToString(payload);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("Falha ao cifrar credencial de integracao");
        }
    }

    public String decrypt(String stored) {
        if (stored == null || !stored.startsWith(PREFIX)) {
            throw new IllegalStateException("Formato de credencial cifrada desconhecido");
        }
        try {
            byte[] payload = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (payload.length <= IV_BYTES) {
                throw new IllegalStateException("Credencial cifrada truncada");
            }
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, payload, 0, IV_BYTES));
            return new String(cipher.doFinal(payload, IV_BYTES, payload.length - IV_BYTES), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException ex) {
            throw new IllegalStateException("Falha ao decifrar credencial de integracao");
        }
    }

    private static byte[] sha256(byte[] in) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(in);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}