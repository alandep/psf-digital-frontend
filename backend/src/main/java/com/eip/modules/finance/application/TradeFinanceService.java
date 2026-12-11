package com.eip.modules.finance.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Campo;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Tipo;
import com.eip.modules.finance.domain.port.out.TradeFinancePort;
import com.eip.modules.finance.domain.port.out.TradeFinancePort.Instrumento;
import com.eip.modules.finance.domain.port.out.TradeFinancePort.Ref;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.web.RespostaPreenchimentoIa;
import com.eip.platform.web.RespostaPreenchimentoIa.Sugestao;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Trade Finance: cartas de credito, cobrancas documentarias, garantias, SBLC e aval do Tenant. Beneficiario e a empresa
 * exportadora do grupo; ordenante e o importador do cadastro de clientes; contrato vinculado vem de Contratos. Status
 * EM_NEGOCIACAO -> PENDENTE/ATIVA -> UTILIZADA (CANCELADA a qualquer momento antes do fim). VENCIDA e derivada da data.
 */
@Service
public class TradeFinanceService {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ZoneId BR = ZoneId.of("America/Sao_Paulo");
    static final List<String> TIPOS = List.of("LC", "COBRANCA_DOCUMENTARIA", "GARANTIA_BANCARIA", "SBLC", "AVAL");
    static final List<String> STATUS = List.of("EM_NEGOCIACAO", "PENDENTE", "ATIVA", "UTILIZADA", "CANCELADA");
    static final List<String> MOEDAS = List.of("USD", "EUR", "BRL", "CNY", "GBP", "JPY");
    static final Set<String> INCOTERMS = Set.of("EXW", "FCA", "FAS", "FOB", "CFR", "CIF", "CPT", "CIP", "DAP", "DPU", "DDP");

    private final TradeFinancePort port;
    private final PreencherFormularioUseCase preencher;

    public TradeFinanceService(TradeFinancePort port, PreencherFormularioUseCase preencher) {
        this.port = port;
        this.preencher = preencher;
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }

    public record Entrada(String instrumentNumber, String type, String bank, String advisingBank, String confirmingBank,
            UUID legalEntityId, UUID customerId, BigDecimal value, String currency, LocalDate issueDate, LocalDate expiryDate,
            UUID contractId, String incoterm, String portOfLoading, String portOfDischarge, Boolean partialShipment,
            Boolean transhipment, List<String> documentsRequired, String description, Long version) {
    }

    public record Emenda(String descricao, BigDecimal novoValor, LocalDate novoVencimento) {
    }

    static boolean transicaoValida(String de, String para) {
        if (de.equals(para)) {
            return true;
        }
        return switch (de) {
            case "EM_NEGOCIACAO" -> Set.of("PENDENTE", "ATIVA", "CANCELADA").contains(para);
            case "PENDENTE" -> Set.of("ATIVA", "CANCELADA").contains(para);
            case "ATIVA" -> Set.of("UTILIZADA", "CANCELADA").contains(para);
            default -> false;
        };
    }

    /** Status exibido: VENCIDA quando passou do vencimento sem ser utilizada ou cancelada. */
    static String statusExibido(String status, LocalDate vencimento, LocalDate hoje) {
        return !Set.of("UTILIZADA", "CANCELADA").contains(status) && vencimento.isBefore(hoje) ? "VENCIDA" : status;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar() {
        LocalDate hoje = LocalDate.now(BR);
        return port.listar(org()).stream().map(i -> view(i, hoje, null)).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> detalhe(UUID id) {
        UUID org = org();
        return view(exigir(org, id), LocalDate.now(BR), port.eventos(org, id));
    }

    private Instrumento exigir(UUID org, UUID id) {
        return port.porId(org, id).orElseThrow(() -> new ResourceNotFoundException("Instrumento n\u00e3o encontrado."));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> opcoes() {
        UUID org = org();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("tipos", TIPOS);
        r.put("status", STATUS);
        r.put("moedas", MOEDAS);
        r.put("empresas", port.empresas(org).stream().map(x -> ref(x)).toList());
        r.put("clientes", port.clientes(org).stream().map(x -> ref(x)).toList());
        r.put("contratos", port.contratos(org).stream().map(x -> ref(x)).toList());
        r.put("bancos", port.bancosUsados(org));
        return r;
    }

    private static Map<String, Object> ref(Ref x) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", x.id());
        m.put("nome", x.nome());
        m.put("extra", x.extra());
        return m;
    }

    @Transactional
    public Map<String, Object> salvar(UUID id, Entrada e) {
        UUID org = org();
        Instrumento atual = id == null ? null : exigir(org, id);
        if (atual != null && Set.of("UTILIZADA", "CANCELADA").contains(atual.status())) {
            throw new BusinessRuleException("Instrumento utilizado ou cancelado n\u00e3o pode ser alterado.");
        }
        Map<String, String> err = new LinkedHashMap<>();
        String numero = e.instrumentNumber() == null ? "" : e.instrumentNumber().trim();
        if (numero.length() < 3 || numero.length() > 60) {
            err.put("instrumentNumber", "N\u00famero entre 3 e 60 caracteres");
        } else if (port.numeroEmUso(org, numero, id)) {
            err.put("instrumentNumber", "J\u00e1 existe instrumento com este n\u00famero");
        }
        String tipo = e.type() == null ? "" : e.type().trim().toUpperCase(Locale.ROOT);
        if (!TIPOS.contains(tipo)) {
            err.put("type", "Tipo inv\u00e1lido");
        }
        if (e.bank() == null || e.bank().isBlank()) {
            err.put("bank", "Informe o banco emissor");
        }
        Ref empresa = port.empresas(org).stream().filter(x -> x.id().equals(e.legalEntityId())).findFirst().orElse(null);
        if (empresa == null) {
            err.put("legalEntityId", "Selecione a empresa benefici\u00e1ria");
        }
        Ref cliente = port.clientes(org).stream().filter(x -> x.id().equals(e.customerId())).findFirst().orElse(null);
        if (cliente == null) {
            err.put("customerId", "Selecione o importador (ordenante)");
        }
        if (e.value() == null || e.value().signum() <= 0) {
            err.put("value", "Informe um valor maior que zero");
        }
        String moeda = e.currency() == null ? "" : e.currency().trim().toUpperCase(Locale.ROOT);
        if (!MOEDAS.contains(moeda)) {
            err.put("currency", "Moeda inv\u00e1lida");
        }
        if (e.issueDate() == null) {
            err.put("issueDate", "Informe a data de emiss\u00e3o");
        }
        if (e.expiryDate() == null) {
            err.put("expiryDate", "Informe o vencimento");
        } else if (e.issueDate() != null && e.expiryDate().isBefore(e.issueDate())) {
            err.put("expiryDate", "Vencimento anterior \u00e0 emiss\u00e3o");
        }
        String inc = e.incoterm() == null || e.incoterm().isBlank() ? null : e.incoterm().trim().toUpperCase(Locale.ROOT);
        if (inc != null && !INCOTERMS.contains(inc)) {
            err.put("incoterm", "Incoterm inv\u00e1lido");
        }
        Ref contrato = e.contractId() == null ? null
                : port.contratos(org).stream().filter(x -> x.id().equals(e.contractId())).findFirst().orElse(null);
        if (e.contractId() != null && contrato == null) {
            err.put("contractId", "Contrato n\u00e3o encontrado ou encerrado");
        }
        if (!err.isEmpty()) {
            throw new CamposInvalidosException(err);
        }
        List<String> docs = e.documentsRequired() == null ? List.of() : e.documentsRequired().stream()
                .filter(d -> d != null && !d.isBlank()).map(d -> d.trim().length() > 120 ? d.trim().substring(0, 120) : d.trim())
                .distinct().limit(30).toList();
        String docsJson;
        try {
            docsJson = JSON.writeValueAsString(docs);
        } catch (Exception ex) {
            docsJson = "[]";
        }
        Instrumento i = new Instrumento(id == null ? UUID.randomUUID() : id, numero, tipo,
                atual == null ? "EM_NEGOCIACAO" : atual.status(), e.bank().trim(), txt(e.advisingBank()), txt(e.confirmingBank()),
                empresa.id(), empresa.nome(), cliente.id(), cliente.nome(), e.value(), moeda, e.issueDate(), e.expiryDate(),
                contrato == null ? null : contrato.id(), contrato == null ? null : contrato.nome(), null, inc,
                txt(e.portOfLoading()), txt(e.portOfDischarge()), Boolean.TRUE.equals(e.partialShipment()),
                Boolean.TRUE.equals(e.transhipment()), docsJson, txt(e.description()),
                atual == null ? 0 : atual.emendas(), atual == null ? null : atual.ultimaEmenda(),
                e.version() != null ? e.version() : atual == null ? 0 : atual.versao(), null);
        if (atual == null) {
            port.inserir(org, i, usuario());
            port.registrarEvento(org, i.id(), "Registrado", tipo + " " + numero + " - " + moeda + " " + e.value().toPlainString(), usuario());
        } else {
            if (port.atualizar(org, i) == 0) {
                throw new ConcurrentModificationConflictException("O instrumento foi alterado por outro usu\u00e1rio. Recarregue.");
            }
            port.registrarEvento(org, i.id(), "Dados atualizados", null, usuario());
        }
        return detalhe(i.id());
    }

    @Transactional
    public Map<String, Object> mudarStatus(UUID id, String status, String detalhes) {
        UUID org = org();
        Instrumento i = exigir(org, id);
        String novo = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        if (!STATUS.contains(novo) || !transicaoValida(i.status(), novo)) {
            throw new CamposInvalidosException(Map.of("status", "Mudan\u00e7a de status n\u00e3o permitida"));
        }
        if (port.atualizar(org, comStatus(i, novo)) == 0) {
            throw new ConcurrentModificationConflictException("O instrumento foi alterado por outro usu\u00e1rio. Recarregue.");
        }
        port.registrarEvento(org, id, "Status: " + i.status() + " \u2192 " + novo, txt(detalhes), usuario());
        return detalhe(id);
    }

    @Transactional
    public Map<String, Object> emendar(UUID id, Emenda m) {
        UUID org = org();
        Instrumento i = exigir(org, id);
        if (!Set.of("EM_NEGOCIACAO", "PENDENTE", "ATIVA").contains(i.status())) {
            throw new BusinessRuleException("S\u00f3 instrumentos em vigor recebem emendas.");
        }
        if (m.descricao() == null || m.descricao().isBlank()) {
            throw new CamposInvalidosException(Map.of("descricao", "Descreva a emenda"));
        }
        if (m.novoValor() != null && m.novoValor().signum() <= 0) {
            throw new CamposInvalidosException(Map.of("novoValor", "Valor deve ser maior que zero"));
        }
        if (m.novoVencimento() != null && m.novoVencimento().isBefore(i.emissao())) {
            throw new CamposInvalidosException(Map.of("novoVencimento", "Vencimento anterior \u00e0 emiss\u00e3o"));
        }
        Instrumento n = new Instrumento(i.id(), i.numero(), i.tipo(), i.status(), i.banco(), i.bancoAvisador(), i.bancoConfirmador(),
                i.legalEntityId(), i.beneficiario(), i.customerId(), i.ordenante(), m.novoValor() != null ? m.novoValor() : i.valor(),
                i.moeda(), i.emissao(), m.novoVencimento() != null ? m.novoVencimento() : i.vencimento(), i.contratoId(),
                i.contratoNumero(), i.exportId(), i.incoterm(), i.portoEmbarque(), i.portoDescarga(), i.embarqueParcial(),
                i.transbordo(), i.documentosJson(), i.descricao(), i.emendas() + 1, LocalDate.now(BR), i.versao(), null);
        if (port.atualizar(org, n) == 0) {
            throw new ConcurrentModificationConflictException("O instrumento foi alterado por outro usu\u00e1rio. Recarregue.");
        }
        StringBuilder d = new StringBuilder(m.descricao().trim());
        if (m.novoValor() != null) {
            d.append(" | valor ").append(i.valor().toPlainString()).append(" \u2192 ").append(m.novoValor().toPlainString());
        }
        if (m.novoVencimento() != null) {
            d.append(" | vencimento ").append(i.vencimento()).append(" \u2192 ").append(m.novoVencimento());
        }
        port.registrarEvento(org, id, "Emenda n\u00ba " + n.emendas(), d.length() > 1000 ? d.substring(0, 1000) : d.toString(), usuario());
        return detalhe(id);
    }

    @Transactional
    public void excluir(UUID id) {
        UUID org = org();
        Instrumento i = exigir(org, id);
        if (!Set.of("EM_NEGOCIACAO", "CANCELADA").contains(i.status())) {
            throw new BusinessRuleException("Cancele o instrumento antes de excluir; instrumentos ativos ficam no hist\u00f3rico.");
        }
        port.excluir(org, id);
    }

    private static Instrumento comStatus(Instrumento i, String s) {
        return new Instrumento(i.id(), i.numero(), i.tipo(), s, i.banco(), i.bancoAvisador(), i.bancoConfirmador(), i.legalEntityId(),
                i.beneficiario(), i.customerId(), i.ordenante(), i.valor(), i.moeda(), i.emissao(), i.vencimento(), i.contratoId(),
                i.contratoNumero(), i.exportId(), i.incoterm(), i.portoEmbarque(), i.portoDescarga(), i.embarqueParcial(),
                i.transbordo(), i.documentosJson(), i.descricao(), i.emendas(), i.ultimaEmenda(), i.versao(), null);
    }

    private static String txt(String s) {
        return s == null || s.isBlank() ? null : s.trim().length() > 2000 ? s.trim().substring(0, 2000) : s.trim();
    }

    private static Map<String, Object> view(Instrumento i, LocalDate hoje, List<TradeFinancePort.Evento> eventos) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", i.id());
        m.put("instrumentNumber", i.numero());
        m.put("type", i.tipo());
        m.put("status", statusExibido(i.status(), i.vencimento(), hoje));
        m.put("statusRegistrado", i.status());
        m.put("bank", i.banco());
        m.put("advisingBank", i.bancoAvisador());
        m.put("confirmingBank", i.bancoConfirmador());
        m.put("legalEntityId", i.legalEntityId());
        m.put("beneficiary", i.beneficiario());
        m.put("customerId", i.customerId());
        m.put("applicant", i.ordenante());
        m.put("value", i.valor());
        m.put("currency", i.moeda());
        m.put("issueDate", i.emissao());
        m.put("expiryDate", i.vencimento());
        m.put("contractId", i.contratoId());
        m.put("linkedContract", i.contratoNumero());
        m.put("incoterm", i.incoterm());
        m.put("portOfLoading", i.portoEmbarque());
        m.put("portOfDischarge", i.portoDescarga());
        m.put("partialShipment", i.embarqueParcial());
        m.put("transhipment", i.transbordo());
        List<String> docs;
        try {
            docs = i.documentosJson() == null ? List.of() : JSON.readValue(i.documentosJson(), new TypeReference<List<String>>() {
            });
        } catch (Exception ex) {
            docs = List.of();
        }
        m.put("documentsRequired", docs);
        m.put("description", i.descricao());
        m.put("amendments", i.emendas());
        m.put("lastAmendmentDate", i.ultimaEmenda());
        m.put("version", i.versao());
        List<Map<String, Object>> ev = new ArrayList<>();
        if (eventos != null) {
            for (var x : eventos) {
                Map<String, Object> e = new LinkedHashMap<>();
                e.put("id", x.id());
                e.put("date", x.em());
                e.put("event", x.evento());
                e.put("user", x.usuario());
                e.put("details", x.detalhes());
                ev.add(e);
            }
        }
        m.put("timelineEvents", ev);
        return m;
    }

    // ------------------------------------------------------------------ Preencher com IA

    private PreencherFormularioUseCase.Pedido pedido(String texto) {
        UUID org = org();
        List<String> clientes = port.clientes(org).stream().map(Ref::nome).distinct().limit(300).toList();
        List<String> empresas = port.empresas(org).stream().map(Ref::nome).distinct().toList();
        return new PreencherFormularioUseCase.Pedido("Instrumento de Trade Finance (carta de cr\u00e9dito, cobran\u00e7a, garantia)", List.of(
                Campo.de("instrumentNumber", "N\u00famero do instrumento/cr\u00e9dito document\u00e1rio", Tipo.TEXTO),
                new Campo("type", "Tipo: LC, COBRANCA_DOCUMENTARIA, GARANTIA_BANCARIA, SBLC ou AVAL", Tipo.OPCAO, TIPOS),
                Campo.de("bank", "Banco emissor", Tipo.TEXTO),
                Campo.de("advisingBank", "Banco avisador", Tipo.TEXTO),
                Campo.de("confirmingBank", "Banco confirmador", Tipo.TEXTO),
                new Campo("beneficiario", "Benefici\u00e1rio (exportador)", Tipo.OPCAO, empresas),
                new Campo("ordenante", "Ordenante/applicant (importador)", Tipo.OPCAO, clientes),
                Campo.de("value", "Valor do cr\u00e9dito", Tipo.NUMERO),
                new Campo("currency", "Moeda", Tipo.OPCAO, MOEDAS),
                Campo.de("issueDate", "Data de emiss\u00e3o", Tipo.DATA),
                Campo.de("expiryDate", "Data de vencimento/validade", Tipo.DATA),
                new Campo("incoterm", "Incoterm", Tipo.OPCAO, List.copyOf(INCOTERMS)),
                Campo.de("portOfLoading", "Porto de embarque", Tipo.TEXTO),
                Campo.de("portOfDischarge", "Porto de descarga", Tipo.TEXTO),
                new Campo("partialShipment", "Embarque parcial permitido", Tipo.OPCAO, List.of("SIM", "NAO")),
                new Campo("transhipment", "Transbordo permitido", Tipo.OPCAO, List.of("SIM", "NAO")),
                Campo.de("documentsRequired", "Documentos exigidos separados por ponto e v\u00edrgula", Tipo.TEXTO),
                Campo.de("description", "Descri\u00e7\u00e3o das mercadorias", Tipo.TEXTO)), texto);
    }

    private RespostaPreenchimentoIa resposta(PreencherFormularioUseCase.Resultado r) {
        if ("SEM_FRANQUIA".equals(r.origem()) || "FALHA".equals(r.origem())) {
            return RespostaPreenchimentoIa.falha(r.origem(), r.avisos().isEmpty() ? "Preencha manualmente." : r.avisos().get(0));
        }
        UUID org = org();
        List<Sugestao> s = new ArrayList<>();
        r.valores().forEach((k, v) -> {
            switch (k) {
                case "beneficiario" -> {
                    UUID id = port.empresas(org).stream().filter(x -> v.equals(x.nome())).map(Ref::id).findFirst().orElse(null);
                    s.add(new Sugestao("legalEntityId", v, id == null ? null : id.toString(), id == null ? "Empresa n\u00e3o cadastrada." : null));
                }
                case "ordenante" -> {
                    UUID id = port.clientes(org).stream().filter(x -> v.equals(x.nome())).map(Ref::id).findFirst().orElse(null);
                    s.add(new Sugestao("customerId", v, id == null ? null : id.toString(), id == null ? "Importador n\u00e3o cadastrado." : null));
                }
                case "partialShipment", "transhipment" -> s.add(new Sugestao(k, v, "SIM".equals(v) ? "true" : "false", null));
                default -> s.add(new Sugestao(k, v, v, null));
            }
        });
        return new RespostaPreenchimentoIa("CONCLUIDO", Math.min(100, s.size() * 100 / 12), true, r.avisos(), s);
    }

    @Transactional(readOnly = true)
    public RespostaPreenchimentoIa preencherPorTexto(String texto) {
        return resposta(preencher.preencher(pedido(texto)));
    }

    @Transactional(readOnly = true)
    public RespostaPreenchimentoIa preencherPorDocumento(String nome, byte[] bytes) {
        return resposta(preencher.preencherPorArquivo(pedido(null), nome, bytes));
    }
}
