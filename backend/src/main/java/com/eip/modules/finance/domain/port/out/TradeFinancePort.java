package com.eip.modules.finance.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Persistencia dos instrumentos de Trade Finance e da trilha de eventos; referencias do Tenant para os combos. */
public interface TradeFinancePort {

    record Instrumento(UUID id, String numero, String tipo, String status, String banco, String bancoAvisador,
            String bancoConfirmador, UUID legalEntityId, String beneficiario, UUID customerId, String ordenante, BigDecimal valor,
            String moeda, LocalDate emissao, LocalDate vencimento, UUID contratoId, String contratoNumero, UUID exportId,
            String incoterm, String portoEmbarque, String portoDescarga, boolean embarqueParcial, boolean transbordo,
            String documentosJson, String descricao, int emendas, LocalDate ultimaEmenda, long versao, OffsetDateTime criadoEm) {
    }

    record Evento(UUID id, UUID instrumentoId, String evento, String detalhes, String usuario, OffsetDateTime em) {
    }

    record Ref(UUID id, String nome, String extra) {
    }

    List<Instrumento> listar(UUID org);

    Optional<Instrumento> porId(UUID org, UUID id);

    boolean numeroEmUso(UUID org, String numero, UUID ignorar);

    void inserir(UUID org, Instrumento i, UUID usuario);

    int atualizar(UUID org, Instrumento i);

    void excluir(UUID org, UUID id);

    void registrarEvento(UUID org, UUID instrumentoId, String evento, String detalhes, UUID usuario);

    List<Evento> eventos(UUID org, UUID instrumentoId);

    List<Ref> empresas(UUID org);

    List<Ref> clientes(UUID org);

    List<Ref> contratos(UUID org);

    List<String> bancosUsados(UUID org);
}
