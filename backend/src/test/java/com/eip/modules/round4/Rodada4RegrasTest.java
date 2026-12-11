package com.eip.modules.round4;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.ai.application.PreenchimentoFormularioTestAccess;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Campo;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Tipo;
import com.eip.modules.commandcenter.application.CommandCenterTestAccess;
import com.eip.modules.commandcenter.domain.CommandCenterPort.Operacao;
import com.eip.modules.supplychain.application.FornecedorTestAccess;
import com.eip.modules.supplychain.domain.FornecedorPort.Indicadores;

/** Regras puras da rodada 4: score de fornecedor, situacao do Command Center e extracao local do console de IA. */
class Rodada4RegrasTest {

    private static final LocalDate HOJE = LocalDate.of(2026, 3, 10);

    @Test
    void scoreFornecedorCombinaAuditoriaEntregasEScreening() {
        UUID id = UUID.randomUUID();
        assertThat(FornecedorTestAccess.score("QUALIFICADO", null, HOJE)).isEqualTo(35);
        Indicadores bom = new Indicadores(id, HOJE.minusMonths(2), 90, 100, 98, null);
        assertThat(FornecedorTestAccess.score("QUALIFICADO", bom, HOJE)).isEqualTo(5);
        Indicadores ruim = new Indicadores(id, HOJE.minusMonths(14), 50, 10, 5, "ALTO");
        assertThat(FornecedorTestAccess.score("CONDICIONAL", ruim, HOJE)).isEqualTo(70);
        assertThat(FornecedorTestAccess.score("BLOQUEADO", bom, HOJE)).isEqualTo(80);
    }

    private static Operacao op(String status, LocalDate etd, LocalDate eta, LocalDate etaOriginal, boolean docs) {
        return new Operacao(UUID.randomUUID(), "EXP-1", "Cliente", "Soja", "Santos", "BR", "Xangai", "CN", status, etd, eta,
                etaOriginal, null, null, new BigDecimal("1000"), "USD", docs, docs, docs, docs, null, null,
                Instant.parse("2026-01-01T12:00:00Z"), null, 0, 0, null);
    }

    @Test
    void situacaoDoCommandCenter() {
        assertThat(CommandCenterTestAccess.situacao(op("EM_TRANSITO", HOJE.minusDays(10), HOJE.plusDays(5), null, true), HOJE, Set.of()))
                .isEqualTo("NO_PRAZO");
        assertThat(CommandCenterTestAccess.situacao(op("EM_TRANSITO", HOJE.minusDays(30), HOJE.minusDays(1), null, true), HOJE, Set.of()))
                .isEqualTo("ATRASADO");
        assertThat(CommandCenterTestAccess.situacao(op("EM_TRANSITO", HOJE.minusDays(10), HOJE.plusDays(9), HOJE.plusDays(5), true),
                HOJE, Set.of())).isEqualTo("EM_RISCO");
        assertThat(CommandCenterTestAccess.situacao(op("PLANEJADO", HOJE.plusDays(3), HOJE.plusDays(30), null, false), HOJE, Set.of()))
                .isEqualTo("EM_RISCO");
        Operacao o = op("EM_TRANSITO", HOJE.minusDays(10), HOJE.plusDays(5), null, true);
        assertThat(CommandCenterTestAccess.situacao(o, HOJE, Set.of(o.exportId()))).isEqualTo("EM_RISCO");
    }

    @Test
    void timelineMarcaPrimeiroPendenteComoAtual() {
        var marcos = CommandCenterTestAccess.marcos(op("EM_TRANSITO", HOJE.minusDays(10), HOJE.plusDays(5), null, true), HOJE);
        assertThat(marcos).extracting("status").containsExactly("CONCLUIDO", "CONCLUIDO", "CONCLUIDO", "ATUAL", "PENDENTE",
                "PENDENTE");
    }

    @Test
    void extracaoLocalSemIa() {
        List<Campo> campos = List.of(Campo.de("email", "E-mail", Tipo.EMAIL), Campo.de("telefone", "Telefone", Tipo.TELEFONE),
                Campo.de("valor", "Valor", Tipo.NUMERO), Campo.de("probabilidade", "Prob", Tipo.PERCENTUAL),
                Campo.de("data", "Data", Tipo.DATA), new Campo("cliente", "Cliente", Tipo.OPCAO, List.of("Cargill", "Bunge")));
        var v = PreenchimentoFormularioTestAccess.local("Ana da Bunge, ana@bunge.com, +55 11 98543-2109, US$ 21 mi, 70%, fechar em 15/03/2026",
                campos);
        assertThat(v).containsEntry("email", "ana@bunge.com").containsEntry("valor", "21000000")
                .containsEntry("probabilidade", "70").containsEntry("data", "2026-03-15").containsEntry("cliente", "Bunge");
        assertThat(v.get("telefone")).contains("98543-2109");
        assertThat(PreenchimentoFormularioTestAccess.dinheiro("USD 1.250.000,50")).isEqualTo("1250000.5");
        assertThat(PreenchimentoFormularioTestAccess.dinheiro("US$ 3,800,000.00")).isEqualTo("3800000");
        assertThat(PreenchimentoFormularioTestAccess.validar(new Campo("e", "E", Tipo.OPCAO, List.of("PROPOSTA")), "proposta"))
                .isEqualTo("PROPOSTA");
        assertThat(PreenchimentoFormularioTestAccess.validar(Campo.de("d", "D", Tipo.DATA), "31/02/2026")).isNull();
    }
}
