package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.ContainerApplicationService.Avaliado;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerLinha;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao: Property do escape de CSV (mesma forma da 3.16),
 * parametrizada para a Tela_Containers (tarefa 5.20).
 *
 * <p><b>Validates: Requirements 8.2</b>
 */
class ContainerCsvPropertyTest {

    private static final String SAFE = "abcXYZ019 .,_/()#";
    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    @Provide
    Arbitrary<String> safeCells() {
        return Combinators.combine(Arbitraries.strings().withChars(SAFE.toCharArray()).ofMinLength(1).ofMaxLength(1),
                Arbitraries.strings().withChars(SAFE.toCharArray()).ofMaxLength(30)).as((a, b) -> a + b);
    }

    @Provide
    Arbitrary<String> dangerousCells() {
        Arbitrary<String> prefix = Arbitraries.of("=", "+", "-", "@");
        Arbitrary<String> rest = Arbitraries.strings().withChars((SAFE + ";\"").toCharArray()).ofMaxLength(30);
        return Combinators.combine(prefix, rest).as((p, r) -> p + r);
    }

    @Property(tries = 200)
    void celulasSemPrefixoPerigosoFicamIdenticas(@ForAll("safeCells") String cell) {
        assertThat(ContainerCsv.text(cell)).isEqualTo(cell);
    }

    @Property(tries = 200)
    void celulasComPrefixoPerigosoGanhamApostrofo(@ForAll("dangerousCells") String cell) {
        String esperado = "'" + cell;
        if (esperado.indexOf(';') >= 0 || esperado.indexOf('"') >= 0) {
            esperado = "\"" + esperado.replace("\"", "\"\"") + "\"";
        }
        assertThat(ContainerCsv.text(cell)).isEqualTo(esperado);
    }

    /** No arquivo gerado, nenhuma celula de texto comeca com um prefixo de formula e o BOM esta presente. */
    @Property(tries = 100)
    void arquivoTemBomECelulasDeTextoNeutralizadas(@ForAll("dangerousCells") String perigosa) {
        ContainerLinha l = new ContainerLinha(UUID.randomUUID(), perigosa, "40HC", "DRY", "RESERVADO", null,
                perigosa, perigosa, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, 5, new BigDecimal("10.00"), "USD", null, null, null, null,
                null, null, null, OffsetDateTime.now(), 0, null);
        LocalDate hoje = LocalDate.of(2025, 6, 1);
        List<Avaliado> itens = List.of(ContainerApplicationService.avaliar(l, motor, hoje));

        String csv = new String(ContainerCsv.render(itens, motor, hoje), StandardCharsets.UTF_8);

        assertThat(csv).startsWith("\uFEFF");
        String[] linhas = csv.split("\r\n");
        assertThat(linhas).hasSize(2);
        assertThat(linhas[1]).startsWith(ContainerCsv.text(perigosa));
        assertThat(linhas[1].charAt(0)).isIn('\'', '"');
    }
}
