package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.eip.modules.logistics.domain.model.LogisticsException;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 18: Aceitacao de upload por tipo e
 * tamanho (anexos do container, tarefa 5.17).
 *
 * <p><b>Validates: Requirements 22.2, 22.3</b>
 */
class ContainerArquivoUploadPropertyTest {

    private static final long LIMITE = 15L * 1024 * 1024;

    private enum Formato {
        PDF("application/pdf", new byte[] {'%', 'P', 'D', 'F', '-', '1'}),
        PNG("image/png", new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A}),
        JPEG("image/jpeg", new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}),
        TEXTO(null, "texto qualquer".getBytes(java.nio.charset.StandardCharsets.US_ASCII)),
        EXE(null, new byte[] {'M', 'Z', 0, 0, 0, 0, 0, 0});

        final String mime;
        final byte[] cabecalho;

        Formato(String mime, byte[] cabecalho) {
            this.mime = mime;
            this.cabecalho = cabecalho;
        }
    }

    @Provide
    Arbitrary<Integer> tamanhos() {
        // Concentra os valores em torno do limite de 15 MB e inclui tamanhos pequenos.
        return Arbitraries.frequencyOf(
                net.jqwik.api.Tuple.of(3, Arbitraries.integers().between(16, 4096)),
                net.jqwik.api.Tuple.of(1, Arbitraries.of((int) LIMITE - 1, (int) LIMITE, (int) LIMITE + 1,
                        (int) LIMITE + 4096)));
    }

    @Provide
    Arbitrary<Formato> formatos() {
        return Arbitraries.of(Formato.class);
    }

    @Property(tries = 40)
    void aceitaSomentePdfPngOuJpegDeAte15MbEExplicaACausaNoCampoFile(@ForAll("formatos") Formato formato,
            @ForAll("tamanhos") int tamanho) {
        byte[] bytes = new byte[Math.max(tamanho, formato.cabecalho.length)];
        System.arraycopy(formato.cabecalho, 0, bytes, 0, formato.cabecalho.length);
        boolean tipoOk = formato.mime != null;
        boolean tamanhoOk = bytes.length <= LIMITE;

        if (tipoOk && tamanhoOk) {
            assertThat(ContainerArquivoService.validarArquivo(bytes)).isEqualTo(formato.mime);
        } else {
            assertThatThrownBy(() -> ContainerArquivoService.validarArquivo(bytes))
                    .isInstanceOfSatisfying(LogisticsException.class, ex -> {
                        assertThat(ex.httpStatus()).isEqualTo(422);
                        assertThat(ex.errors()).hasSize(1);
                        assertThat(ex.errors().get(0).field()).isEqualTo("file");
                        // Tamanho excedido tem precedencia sobre o formato.
                        assertThat(ex.errors().get(0).message()).isEqualTo(tamanhoOk
                                ? "Formato n\u00e3o suportado. Envie PDF, PNG ou JPEG."
                                : "O arquivo excede o limite de 15 MB.");
                    });
        }
    }

    @Property(tries = 1)
    void arquivoVazioOuAusenteEhRejeitado() {
        assertThatThrownBy(() -> ContainerArquivoService.validarArquivo(new byte[0]))
                .isInstanceOf(LogisticsException.class);
        assertThatThrownBy(() -> ContainerArquivoService.validarArquivo(null))
                .isInstanceOf(LogisticsException.class);
    }
}
