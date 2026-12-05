package com.eip.modules.compliance.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import com.eip.modules.compliance.domain.port.out.SequenciaLicencaPort;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

/**
 * Feature: logistica-compliance-navios-containers-licencas-producao, Property 19: geracao e unicidade do
 * numero da licenca.
 *
 * <p>**Validates: Requirements 11.7, 11.8**
 */
class NumeroLicencaGeneratorPropertyTest {

    /** Sequencia atomica em memoria com a mesma semantica do ON CONFLICT DO UPDATE ... RETURNING. */
    private static final class SequenciaEmMemoria implements SequenciaLicencaPort {
        private final Map<String, AtomicLong> valores = new ConcurrentHashMap<>();
        private final long inicio;

        SequenciaEmMemoria(long inicio) {
            this.inicio = inicio;
        }

        @Override
        public long proximo(UUID organizationId, int ano) {
            return valores.computeIfAbsent(organizationId + "|" + ano, k -> new AtomicLong(inicio)).incrementAndGet();
        }
    }

    private static Clock relogio(int ano) {
        return Clock.fixed(Instant.parse(String.format("%04d-06-15T12:00:00Z", ano)), ZoneOffset.UTC);
    }

    @Provide
    Arbitrary<Integer> anos() {
        return Arbitraries.integers().between(2000, 2099);
    }

    @Property(tries = 100)
    void numerosTemFormatoEhSaoDistintosPorTenantEAno(@ForAll("anos") int ano,
            @ForAll("quantidade") int n, @ForAll("quantidade") int m) {
        SequenciaEmMemoria seq = new SequenciaEmMemoria(0);
        NumeroLicencaGenerator gerador = new NumeroLicencaGenerator(seq, relogio(ano));
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        Set<String> numerosA = new HashSet<>();
        Set<String> numerosB = new HashSet<>();
        for (int i = 1; i <= n; i++) {
            String numero = gerador.gerar(a);
            assertThat(numero).matches("LIC-" + ano + "-\\d{5,}");
            assertThat(numero).isEqualTo(String.format("LIC-%d-%05d", ano, i));
            assertThat(numerosA.add(numero)).as("duplicado %s", numero).isTrue();
        }
        for (int i = 1; i <= m; i++) {
            assertThat(numerosB.add(gerador.gerar(b))).isTrue();
        }
        // O contador de um Tenant nao interfere no do outro.
        assertThat(numerosB).hasSize(m);
        assertThat(numerosA).hasSize(n);
    }

    @Provide
    Arbitrary<Integer> quantidade() {
        return Arbitraries.integers().between(1, 60);
    }

    @Property(tries = 20)
    void novoAnoReiniciaASequencia(@ForAll("anos") int ano) {
        SequenciaEmMemoria seq = new SequenciaEmMemoria(0);
        UUID org = UUID.randomUUID();
        String primeiro = new NumeroLicencaGenerator(seq, relogio(ano)).gerar(org);
        String proximoAno = new NumeroLicencaGenerator(seq, relogio(ano + 1)).gerar(org);
        assertThat(primeiro).isEqualTo("LIC-" + ano + "-00001");
        assertThat(proximoAno).isEqualTo("LIC-" + (ano + 1) + "-00001");
    }

    @Property(tries = 20)
    void sequenciaAlemDe99999CresceSemErroENaoRepete(@ForAll("anos") int ano) {
        SequenciaEmMemoria seq = new SequenciaEmMemoria(99_998);
        NumeroLicencaGenerator gerador = new NumeroLicencaGenerator(seq, relogio(ano));
        UUID org = UUID.randomUUID();
        List<String> numeros = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            numeros.add(gerador.gerar(org));
        }
        assertThat(numeros).containsExactly("LIC-" + ano + "-99999", "LIC-" + ano + "-100000",
                "LIC-" + ano + "-100001", "LIC-" + ano + "-100002");
    }

    @Property(tries = 5)
    void geracaoConcorrenteNuncaRepeteNumero(@ForAll("anos") int ano) throws Exception {
        SequenciaEmMemoria seq = new SequenciaEmMemoria(0);
        NumeroLicencaGenerator gerador = new NumeroLicencaGenerator(seq, relogio(ano));
        UUID org = UUID.randomUUID();
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<String>> futuros = new ArrayList<>();
            for (int i = 0; i < 400; i++) {
                futuros.add(pool.submit(() -> gerador.gerar(org)));
            }
            Set<String> numeros = new HashSet<>();
            for (Future<String> f : futuros) {
                numeros.add(f.get());
            }
            assertThat(numeros).hasSize(400);
        } finally {
            pool.shutdownNow();
        }
    }
}
