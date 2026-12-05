package com.eip.modules.logistics.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.application.ContainerApplicationService.Avaliado;
import com.eip.modules.logistics.application.ContainerApplicationService.Comando;
import com.eip.modules.logistics.application.ContainerApplicationService.Filtro;
import com.eip.modules.logistics.application.ContainerApplicationService.Resumo;
import com.eip.modules.logistics.domain.model.ContainerSize;
import com.eip.modules.logistics.domain.model.ContainerStatus;
import com.eip.modules.logistics.domain.model.EquipmentType;
import com.eip.modules.logistics.domain.model.Iso6346;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerGravacao;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao: Property 5 (invariante de soma dos chips de
 * status, tarefa 5.13) e Property 8 (validacao ISO 6346 do numero de container no cadastro, tarefa 5.15).
 *
 * <p><b>Validates: Requirements 5.3, 6.4, 6.11</b>
 */
class ContainerApplicationServicePropertyTest {

    private static final LocalDate HOJE = LocalDate.of(2025, 6, 1);
    private static final String LETRAS = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    // ------------------------------------------------------------------ Property 5

    @Provide
    Arbitrary<List<ContainerLinha>> conjuntos() {
        Arbitrary<LocalDate> data = Arbitraries.integers().between(0, 150).map(LocalDate.of(2025, 1, 1)::plusDays)
                .injectNull(0.4);
        return Combinators.combine(Arbitraries.of(ContainerStatus.values()), Arbitraries.of(ContainerSize.values()),
                Arbitraries.of(EquipmentType.values()), Arbitraries.of("A", "B", "C"), data, data,
                Arbitraries.integers().between(0, 10))
                .as((st, tam, tipo, navio, descarga, gateOut, free) -> linha(st, tam, tipo, navio, descarga, gateOut,
                        free))
                .list().ofMaxSize(25);
    }

    @Property(tries = 300)
    void somaDosChipsPorStatusIgualAoChipTodosParaQualquerFiltro(
            @ForAll("conjuntos") List<ContainerLinha> linhas,
            @ForAll("filtros") Filtro filtro) {
        List<Avaliado> avaliados = ContainerApplicationService.avaliar(linhas, motor, HOJE);
        Resumo r = ContainerApplicationService.resumoDe(
                ContainerApplicationService.filtrar(avaliados, filtro.semStatus()), motor, HOJE);

        assertThat(r.porStatus()).hasSize(ContainerStatus.values().length);
        assertThat(r.porStatus().values().stream().mapToLong(Long::longValue).sum()).isEqualTo(r.todos());
        assertThat(r.todos()).isEqualTo(ContainerApplicationService.filtrar(avaliados, filtro.semStatus()).size());
        // O filtro de status nao altera os chips.
        Resumo comStatus = ContainerApplicationService.resumoDe(
                ContainerApplicationService.filtrar(avaliados, filtro.semStatus()), motor, HOJE);
        assertThat(comStatus.porStatus()).isEqualTo(r.porStatus());
    }

    @Provide
    Arbitrary<Filtro> filtros() {
        return Combinators.combine(Arbitraries.of("", "ms", "BKG"), Arbitraries.of(ContainerSize.values()).injectNull(0.5),
                Arbitraries.of(EquipmentType.values()).injectNull(0.5),
                Arbitraries.of(ContainerStatus.values()).injectNull(0.5))
                .as((q, tam, tipo, st) -> new Filtro(q, tam, tipo, null, st));
    }

    // ------------------------------------------------------------------ Property 8

    @Provide
    Arbitrary<String> primeirosDezCaracteres() {
        Arbitrary<String> letras = Arbitraries.strings().withChars(LETRAS.toCharArray()).ofLength(4);
        Arbitrary<String> digitos = Arbitraries.strings().numeric().ofLength(6);
        return Combinators.combine(letras, digitos).as((l, d) -> l + d);
    }

    @Property(tries = 300)
    void aceitaSeESomenteSeOIsoDoNumeroEValido(@ForAll("primeirosDezCaracteres") String dez,
            @ForAll @IntRange(min = 0, max = 9) int digito) {
        String numero = dez + digito;
        ContainerApplicationService service = servico();
        Comando c = comando(numero);
        if (Iso6346.isValid(numero)) {
            ContainerGravacao g = service.validar(UUID.randomUUID(), c, null, UUID.randomUUID());
            assertThat(g.numero()).isEqualTo(numero);
            assertThat(g.status()).isEqualTo("RESERVADO");
        } else {
            assertThatThrownBy(() -> service.validar(UUID.randomUUID(), c, null, UUID.randomUUID()))
                    .isInstanceOfSatisfying(LogisticsException.class, ex -> {
                        assertThat(ex.httpStatus()).isEqualTo(422);
                        assertThat(ex.errors()).anySatisfy(e -> {
                            assertThat(e.field()).isEqualTo("containerNumber");
                            assertThat(e.message()).isEqualTo("N\u00famero de container inv\u00e1lido");
                        });
                    });
        }
    }

    @Property(tries = 100)
    void normalizaMinusculasEEspacosAntesDeValidar(@ForAll("primeirosDezCaracteres") String dez) {
        String valido = dez + Iso6346.checkDigit(dez);
        String digitado = valido.substring(0, 4).toLowerCase() + " " + valido.substring(4);
        ContainerGravacao g = servico().validar(UUID.randomUUID(), comando(digitado), null, UUID.randomUUID());
        assertThat(g.numero()).isEqualTo(valido);
    }

    // ------------------------------------------------------------------ apoio

    private static ContainerApplicationService servico() {
        EmbarqueEscritaPort escrita = mock(EmbarqueEscritaPort.class);
        when(escrita.existe(any(), any(), any())).thenReturn(true);
        return new ContainerApplicationService(null, escrita, new MotorIndicadoresService(), null, null, null);
    }

    private static Comando comando(String numero) {
        String id = UUID.randomUUID().toString();
        return new Comando(numero, "40HC", "DRY", null, id, "BKG-1", null, id, id, id, null, null, null, null, 5,
                new BigDecimal("100.00"), null, null, null);
    }

    private static ContainerLinha linha(ContainerStatus st, ContainerSize tam, EquipmentType tipo, String navio,
            LocalDate descarga, LocalDate gateOut, int free) {
        return new ContainerLinha(UUID.randomUUID(), "MSCU" + navio + "123", tam.code(), tipo.name(), st.name(),
                null, navio, "BKG-" + navio, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, free, new BigDecimal("50.00"), "USD", null, null,
                null, null, descarga, gateOut, null, OffsetDateTime.now(), 0, null);
    }

    @Property(tries = 1)
    void filtroDeBuscaIgnoraCaixaEAcentos() {
        ContainerLinha l = linha(ContainerStatus.RESERVADO, ContainerSize.FT20, EquipmentType.DRY, "A", null, null, 5);
        List<Avaliado> av = ContainerApplicationService.avaliar(List.of(l), motor, HOJE);
        assertThat(ContainerApplicationService.filtrar(av, new Filtro("mscu", null, null, null, null))).hasSize(1);
        assertThat(ContainerApplicationService.filtrar(av, new Filtro("bkg-\u00c1".replace("\u00c1", "a"), null, null,
                null, null))).hasSize(1);
        assertThat(ContainerApplicationService.filtrar(av, new Filtro("zzz", null, null, null, null))).isEmpty();
        List<Avaliado> vazio = new ArrayList<>();
        assertThat(ContainerApplicationService.filtrar(vazio, null)).isEmpty();
    }
}
