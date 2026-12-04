package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.integration.api.PtaxLookupApi;
import com.eip.modules.integration.api.PtaxLookupApi.Cotacao;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Aba Financeiro do embarque (docs/embarques-contract.md secoes 5.3 e 8.6): custo total
 * (frete + seguro + taxas; ausente conta 0), conversao para BRL pela PTAX do modulo integration
 * (somente pela porta {@link PtaxLookupApi}) e edicao dos custos com historico.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueFinanceiroService {

    static final String MOEDA_BASE = "BRL";
    static final String MSG_PTAX = "Cota\u00e7\u00e3o PTAX indispon\u00edvel";

    private final EmbarqueEscritaPort escrita;
    private final HistoricoAlteracoesService historico;
    private final PtaxLookupApi ptax;

    /**
     * Custos e valor convertido.
     *
     * @param totalCostBrl valor em BRL; Sem_Dados sem PTAX (o valor original segue em {@code totalCost})
     * @param ptaxRate     taxa usada; nulo sem conversao
     * @param ptaxDate     dia da cotacao PTAX usada; nulo sem conversao
     */
    public record Visao(
            BigDecimal freightCost,
            BigDecimal insuranceCost,
            BigDecimal portCharges,
            BigDecimal totalCost,
            String currency,
            Indicador<BigDecimal> totalCostBrl,
            BigDecimal ptaxRate,
            LocalDate ptaxDate,
            LocalDate requestedDate,
            long version) {
    }

    /** Dados de edicao dos custos ({@code version} obrigatorio). */
    public record Edicao(BigDecimal freightCost, BigDecimal insuranceCost, BigDecimal portCharges,
            String currency, Long version) {
    }

    @Transactional(readOnly = true)
    public Visao obter(UUID id, LocalDate data) {
        LocalDate solicitada = data == null ? LocalDate.now() : data;
        if (solicitada.isAfter(LocalDate.now())) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "data",
                    "A data da cota\u00e7\u00e3o n\u00e3o pode estar no futuro");
        }
        EmbarqueDados dados = escrita.buscar(currentOrg(), id).orElseThrow(() -> naoEncontrado(id));
        return visao(dados, solicitada);
    }

    @Transactional
    public Visao atualizar(UUID id, Edicao edicao) {
        UUID org = currentOrg();
        EmbarqueDados atual = escrita.buscar(org, id).orElseThrow(() -> naoEncontrado(id));
        List<FieldIssue> erros = validar(edicao);
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        if (edicao.version() != atual.version()) {
            throw conflitoVersao();
        }
        EmbarqueDados novo = new EmbarqueDados(atual.id(), atual.shipmentNumber(), atual.contractId(),
                atual.exporterId(), atual.importerId(), atual.commodityId(), atual.quantity(), atual.unit(),
                atual.incoterm(), atual.transportMode(), atual.vesselId(), atual.shippingCompanyId(),
                atual.bookingNumber(), atual.billOfLadingId(), atual.freightType(), atual.portOriginId(),
                atual.portDestinationId(), atual.transshipmentPortId(), atual.routeDescription(), atual.etd(),
                atual.eta(), atual.ata(), atual.trackingUrl(), atual.status(), edicao.freightCost(),
                edicao.insuranceCost(), edicao.portCharges(), edicao.currency(), atual.containers(),
                edicao.version());
        EmbarqueDados salvo;
        try {
            salvo = escrita.atualizar(org, userId(), novo);
        } catch (ConcurrentModificationConflictException ex) {
            throw conflitoVersao();
        }
        Map<String, Object> alterados = EmbarqueApplicationService.diff(atual, salvo);
        if (!alterados.isEmpty()) {
            historico.registrar(Tipo.EMBARQUE, id, "FINANCEIRO", alterados);
        }
        return visao(salvo, LocalDate.now());
    }

    // ---- calculo (funcoes puras) ----

    /** frete + seguro + taxas portuarias; parcela ausente conta 0. */
    public static BigDecimal totalCost(BigDecimal frete, BigDecimal seguro, BigDecimal taxas) {
        return nz(frete).add(nz(seguro)).add(nz(taxas));
    }

    /**
     * Converte o total para BRL. Moeda BRL (ou ausente, como no restante do embarque) nao converte;
     * sem cotacao o resultado e Sem_Dados e o valor original permanece em {@code totalCost}.
     */
    static Indicador<BigDecimal> converter(BigDecimal total, String moeda, Optional<Cotacao> cotacao) {
        if (moeda == null || moeda.isBlank() || MOEDA_BASE.equalsIgnoreCase(moeda)) {
            return Indicador.de(total);
        }
        return cotacao
                .map(c -> Indicador.de(total.multiply(c.taxaVenda()).setScale(2, RoundingMode.HALF_UP)))
                .orElseGet(() -> Indicador.semDados(MSG_PTAX));
    }

    private Visao visao(EmbarqueDados d, LocalDate solicitada) {
        BigDecimal total = totalCost(d.freightCost(), d.insuranceCost(), d.portCharges());
        boolean converte = d.currency() != null && !d.currency().isBlank()
                && !MOEDA_BASE.equalsIgnoreCase(d.currency());
        Optional<Cotacao> cotacao = converte ? ptax.cotacaoVenda(d.currency().toUpperCase(), solicitada)
                : Optional.empty();
        Indicador<BigDecimal> brl = converter(total, d.currency(), cotacao);
        return new Visao(d.freightCost(), d.insuranceCost(), d.portCharges(), total, d.currency(), brl,
                cotacao.map(Cotacao::taxaVenda).orElse(null), cotacao.map(Cotacao::dataCotacao).orElse(null),
                solicitada, d.version());
    }

    private static List<FieldIssue> validar(Edicao e) {
        List<FieldIssue> erros = new ArrayList<>();
        negativo(erros, "freightCost", e.freightCost());
        negativo(erros, "insuranceCost", e.insuranceCost());
        negativo(erros, "portCharges", e.portCharges());
        if (e.currency() != null && e.currency().length() != 3) {
            erros.add(new FieldIssue("currency", "Moeda deve ter 3 letras"));
        }
        if (e.version() == null) {
            erros.add(new FieldIssue("version", EmbarqueApplicationService.MSG_OBRIGATORIO));
        }
        return erros;
    }

    private static void negativo(List<FieldIssue> erros, String campo, BigDecimal valor) {
        if (valor != null && valor.signum() < 0) {
            erros.add(new FieldIssue(campo, "N\u00e3o pode ser negativo"));
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static LogisticsException conflitoVersao() {
        return new LogisticsException("CONCURRENT_MODIFICATION", EmbarqueApplicationService.MSG_VERSAO, 409,
                List.of(new FieldIssue("version", EmbarqueApplicationService.MSG_VERSAO)));
    }

    private static LogisticsException naoEncontrado(UUID id) {
        return LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + id);
    }

    private static UUID currentOrg() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID userId() {
        OrganizationContext ctx = OrganizationContextHolder.current();
        return ctx.userId();
    }
}
