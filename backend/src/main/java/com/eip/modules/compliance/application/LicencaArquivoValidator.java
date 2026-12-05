package com.eip.modules.compliance.application;

import com.eip.modules.compliance.domain.model.ComplianceException;

/** Validacao dos arquivos enviados (PDF, PNG ou JPEG de ate 15 MB), pelos primeiros bytes (magic bytes). */
public final class LicencaArquivoValidator {

    public static final long MAX_BYTES = 15L * 1024 * 1024;

    private LicencaArquivoValidator() {
    }

    /** @return o MIME detectado; 422 no campo {@code file} com a causa. */
    public static String validar(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw invalido("Arquivo ausente ou vazio.");
        }
        if (bytes.length > MAX_BYTES) {
            throw invalido("O arquivo excede o limite de 15 MB.");
        }
        String mime = detectarMime(bytes);
        if (mime == null) {
            throw invalido("Formato n\u00e3o suportado. Envie PDF, PNG ou JPEG.");
        }
        return mime;
    }

    /** PDF, PNG ou JPEG; nulo para qualquer outro conteudo. */
    public static String detectarMime(byte[] b) {
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return "application/pdf";
        }
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        return null;
    }

    /** Nome sem caminho e sem caracteres de controle. */
    public static String nomeSeguro(String nome) {
        String n = nome == null ? "" : nome.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        return n.isEmpty() ? "arquivo" : n.length() > 150 ? n.substring(n.length() - 150) : n;
    }

    private static ComplianceException invalido(String causa) {
        return ComplianceException.unprocessable("VALIDATION_ERROR", "file", causa);
    }
}
