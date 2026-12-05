package com.eip.modules.logistics.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.eip.modules.logistics.api.MotorIndicadoresService.EscalaNavio;
import com.eip.modules.logistics.api.MotorIndicadoresService.StatusNavio;
import com.eip.modules.logistics.api.MotorIndicadoresService.TipoEscala;
import com.eip.modules.logistics.api.MotorIndicadoresService.ViagemNavio;
import com.eip.modules.logistics.domain.model.ShipmentStatus;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Properties 1 e 3 (Formulas F1 e F2).
 */
class NavioStatusEscalasPropertyTest {

    private static final LocalDate BASE = LocalDate.of(2025, 3, 1);
    private final MotorIndicadoresService motor = new MotorIndicadoresService();

    @Provide
    Arbitrary<LocalDate> datas() {
        return Arbitraries.integers().between(0, 120).map(BASE::plusDays).injectNull(0.25);
    }

    @Provide
    Arbitrary<ViagemNavio> viagem() {
        String[] portos = {"Santos", "Roterdã", "Xangai", "Paranaguá", "Singapura"};
        return Arbitraries.randomValue(r -> new ViagemNavio(
                new UUID(r.nextLong(), r.nextLong()).toString(), "EMB-" + (1 + r.nextInt(5)),
                ShipmentStatus.values()[r.nextInt(ShipmentStatus.values().length)],
                data(r), data(r), data(r), porto(r, portos), porto(r, portos), porto(r, portos)));
    }

    private static LocalDate data(java.util.Random r) {
        return r.nextInt(4) == 0 ? null : BASE.plusDays(r.nextInt(120));
    }

    private static String porto(java.util.Random r, String[] portos) {
        return r.nextInt(5) == 0 ? null : portos[r.nextInt(portos.length)];
    }

    @Provide
    Arbitrary<List<ViagemNavio>> viagens() {
        return viagem().list().ofMaxSize(8);
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 1: Status do navio deriva
    // exaustivamente da Viagem_Atual
    // **Validates: Requirements 1.2, 1.3, 1.5**
    @Property(tries = 400)
    void statusDerivaDaViagemAtual(@ForAll("viagens") List<ViagemNavio> lista) {
        var atual = motor.selecionarViagemAtual(lista).orElse(null);
        StatusNavio status = motor.derivarStatusNavio(atual);
        List<ViagemNavio> ativas = lista.stream().filter(v -> v.status() != ShipmentStatus.ENTREGUE
                && v.status() != ShipmentStatus.CANCELADO).toList();
        if (ativas.isEmpty()) {
            assertThat(atual).isNull();
            assertThat(status).isEqualTo(StatusNavio.SEM_VIAGEM);
            return;
        }
        // Viagem_Atual = Embarque_Ativo de menor ETA (sem ETA por ultimo).
        LocalDate menor = ativas.stream().map(ViagemNavio::eta).filter(java.util.Objects::nonNull)
                .min(Comparator.naturalOrder()).orElse(null);
        assertThat(atual.eta()).isEqualTo(menor);
        if (atual.ata() != null) {
            assertThat(status).isEqualTo(StatusNavio.NO_PORTO);
        } else if (atual.status() == ShipmentStatus.EM_TRANSITO) {
            assertThat(status).isEqualTo(StatusNavio.EM_TRANSITO);
        } else {
            assertThat(status).isEqualTo(StatusNavio.SEM_VIAGEM);
        }
    }

    // Feature: logistica-compliance-navios-containers-licencas-producao, Property 3: Montagem e ordenacao do
    // Historico de Escalas
    // **Validates: Requirements 3.7, 3.8, 4.4**
    @Property(tries = 400)
    void escalasTemUmaLinhaPorPortoOrdenadasPorDataDecrescente(@ForAll("viagens") List<ViagemNavio> lista) {
        List<EscalaNavio> escalas = motor.montarEscalas(lista);
        long transbordos = lista.stream().filter(v -> v.portoTransbordo() != null).count();
        assertThat(escalas).hasSize(lista.size() * 2 + (int) transbordos);
        assertThat(escalas.stream().filter(e -> e.tipo() == TipoEscala.ORIGEM)).hasSize(lista.size());
        assertThat(escalas.stream().filter(e -> e.tipo() == TipoEscala.DESTINO)).hasSize(lista.size());
        assertThat(escalas.stream().filter(e -> e.tipo() == TipoEscala.TRANSBORDO)).hasSize((int) transbordos);

        // Ordenacao: data decrescente (arrival ?? departure), linhas sem data por ultimo.
        List<LocalDate> chaves = new ArrayList<>();
        for (EscalaNavio e : escalas) {
            chaves.add(e.arrivalDate() != null ? e.arrivalDate() : e.departureDate());
        }
        boolean viuNulo = false;
        LocalDate anterior = null;
        for (LocalDate c : chaves) {
            if (c == null) {
                viuNulo = true;
                continue;
            }
            assertThat(viuNulo).as("linha datada depois de linha sem data").isFalse();
            if (anterior != null) {
                assertThat(c).isBeforeOrEqualTo(anterior);
            }
            anterior = c;
        }

        // Escala registrada = linha de destino com ATA; localizacao = porto da registrada de maior ATA.
        for (EscalaNavio e : escalas) {
            boolean esperado = e.tipo() == TipoEscala.DESTINO && "ATA".equals(e.arrivalKind());
            assertThat(e.registrada()).isEqualTo(esperado);
        }
        var local = motor.localizarNavio(escalas);
        var registradas = escalas.stream().filter(e -> e.registrada() && e.porto() != null).toList();
        if (registradas.isEmpty()) {
            assertThat(local.semDados()).isTrue();
        } else {
            LocalDate maior = registradas.stream().map(EscalaNavio::arrivalDate).max(Comparator.naturalOrder())
                    .orElseThrow();
            assertThat(registradas.stream().filter(e -> e.arrivalDate().equals(maior)).map(EscalaNavio::porto))
                    .contains(local.valor());
        }
    }
}
