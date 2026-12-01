package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.customs.application.DueViews.AttributeCommand;
import com.eip.modules.customs.application.DueViews.DueAttributeView;
import com.eip.modules.customs.application.DueViews.DueAuditView;
import com.eip.modules.customs.application.DueViews.DueCommand;
import com.eip.modules.customs.application.DueViews.DueDocumentView;
import com.eip.modules.customs.application.DueViews.DueMetricsView;
import com.eip.modules.customs.application.DueViews.DueOptionsView;
import com.eip.modules.customs.application.DueViews.DueProductView;
import com.eip.modules.customs.application.DueViews.DueTimelineView;
import com.eip.modules.customs.application.DueViews.DueValidationView;
import com.eip.modules.customs.application.DueViews.DueView;
import com.eip.modules.customs.application.DueViews.ItemCommand;
import com.eip.modules.customs.application.DueViews.StatusCommand;
import com.eip.modules.customs.application.DueViews.StatusOption;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Evaluation;
import com.eip.modules.customs.domain.model.DueModel.Event;
import com.eip.modules.customs.domain.model.DueModel.Filter;
import com.eip.modules.customs.domain.model.DueModel.Header;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueModel.Summary;
import com.eip.modules.customs.domain.model.DueStatus;
import com.eip.modules.customs.domain.model.DueValidator;
import com.eip.modules.customs.domain.port.out.DuePdfPort;
import com.eip.modules.customs.domain.port.out.DuePort;

import lombok.RequiredArgsConstructor;

/**
 * Casos de uso da DU-E (etapa A): CRUD, itens, atributos, listagem, metricas, timeline/auditoria,
 * transicoes de status, validacoes deterministicas e exportacoes (PDF/XML). Cada operacao roda numa
 * unica transacao com o tenant fixado (RLS).
 */
@Service
@RequiredArgsConstructor
public class DueService {

    private static final Set<String> SOURCES = Set.of("USUARIO", "IA", "OCR", "SISCOMEX");

    private final DuePort port;
    private final DuePdfPort pdf;

    // ---------------------------------------------------------------- consulta

    public List<DueView> list(UUID org, Filter filter) {
        return port.inTenant(org, () -> port.search(org, filter).stream().map(DueService::toView).toList());
    }

    public DueMetricsView metrics(UUID org) {
        return port.inTenant(org, () -> {
            var m = port.metrics(org);
            return new DueMetricsView(m.total(), m.drafts(), m.sent(), m.approved(), m.rejected(), m.avgScore());
        });
    }

    public DueOptionsView options(UUID org) {
        return port.inTenant(org, () -> {
            var o = port.options(org);
            List<StatusOption> st = Arrays.stream(DueStatus.values())
                    .map(s -> new StatusOption(s.name(), s.label())).toList();
            return new DueOptionsView(o.exporters(), o.countries(), o.products(), o.ports(), st);
        });
    }

    public DueView get(UUID org, UUID id) {
        return port.inTenant(org, () -> view(org, require(org, id)));
    }

    public List<DueProductView> items(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.items(org, id).stream().map(i -> productView(id, i)).toList();
        });
    }

    public List<DueAttributeView> attributes(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.attributes(org, id).stream().map(a -> attributeView(id, a)).toList();
        });
    }

    public List<DueDocumentView> documents(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.documents(org, id).stream().map(d -> documentView(id, d)).toList();
        });
    }

    public List<DueValidationView> validations(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Due due = require(org, id);
            return evaluate(org, due).validations().stream().map(v -> new DueValidationView(v.id(), id.toString(),
                    v.checkName(), v.status(), v.severity(), v.message(), v.suggestion())).toList();
        });
    }

    public List<DueTimelineView> timeline(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.events(org, id, true).stream().map(e -> {
                DueStatus s = DueStatus.parse(e.status()).orElse(null);
                return new DueTimelineView(e.id().toString(), id.toString(), s == null ? null : s.name(),
                        s == null ? null : s.label(), e.createdAt(), nvl(e.userName(), "Sistema"),
                        e.integration(), nvl(e.details(), e.action()));
            }).toList();
        });
    }

    public List<DueAuditView> audit(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.events(org, id, false).stream().map(e -> new DueAuditView(e.id().toString(),
                    id.toString(), e.action(), nvl(e.userName(), "Sistema"), e.createdAt(),
                    nvl(e.details(), ""), nvl(e.ip(), ""))).toList();
        });
    }

    // ---------------------------------------------------------------- escrita

    public DueView create(UUID org, UUID userId, String ip, DueCommand cmd) {
        return port.inTenant(org, () -> {
            Header defaults = port.exporterDefaults(org).orElse(null);
            Header h = header(cmd, defaults);
            return createDue(org, userId, ip, null, h, List.of(), "DU-E criada como rascunho");
        });
    }

    public DueView createFromExport(UUID org, UUID userId, String ip, UUID exportId) {
        return port.inTenant(org, () -> {
            var seed = port.exportSeed(org, exportId).orElseThrow(() -> new DueException("EXPORT_NOT_FOUND",
                    "Exportação não encontrada.", 404));
            Header defaults = port.exporterDefaults(org).orElse(null);
            Header s = seed.header();
            Header h = new Header(first(s.exporterName(), defaults == null ? null : defaults.exporterName()),
                    first(s.exporterCnpj(), defaults == null ? null : defaults.exporterCnpj()), s.importerName(),
                    s.destinationCountry(), null, null, s.incoterm(), null, null, null,
                    first(s.currency(), "USD"), s.totalValue() == null ? BigDecimal.ZERO : s.totalValue());
            return createDue(org, userId, ip, exportId, h, seed.items(),
                    "DU-E criada como rascunho a partir da exportação");
        });
    }

    public DueView update(UUID org, UUID userId, String ip, UUID id, DueCommand cmd) {
        return port.inTenant(org, () -> {
            Due due = requireEditable(org, id);
            if (cmd.version() == null) {
                throw DueException.invalid("Informe a versão (version) da DU-E para atualizar.");
            }
            if (cmd.version() != due.version()) {
                throw DueException.conflict("A DU-E foi alterada por outro usuário. Recarregue e tente novamente.");
            }
            Header h = header(cmd, headerOf(due));
            if (!port.update(due, h, cmd.version())) {
                throw DueException.conflict("A DU-E foi alterada por outro usuário. Recarregue e tente novamente.");
            }
            audit(org, id, userId, ip, "Dados da DU-E atualizados", changes(headerOf(due), h));
            return refresh(org, id);
        });
    }

    public List<DueProductView> replaceItems(UUID org, UUID userId, String ip, UUID id, List<ItemCommand> cmds) {
        return port.inTenant(org, () -> {
            Due due = requireEditable(org, id);
            List<Item> items = new ArrayList<>();
            for (ItemCommand c : cmds == null ? List.<ItemCommand>of() : cmds) {
                items.add(item(c));
            }
            port.replaceItems(org, id, items);
            port.touch(org, id);
            if (due.totalValue() == null || due.totalValue().signum() == 0) {
                BigDecimal sum = items.stream().map(Item::totalValue).reduce(BigDecimal.ZERO, BigDecimal::add);
                if (sum.signum() > 0) {
                    port.update(due, new Header(due.exporterName(), due.exporterCnpj(), due.importerName(),
                            due.destinationCountry(), due.portOrigin(), due.portDestination(), due.incoterm(),
                            due.transportMode(), due.contractNumber(), due.invoiceNumber(), due.currency(), sum),
                            due.version());
                }
            }
            audit(org, id, userId, ip, "Itens da DU-E substituídos", items.size() + " item(ns) salvo(s).");
            refresh(org, id);
            return port.items(org, id).stream().map(i -> productView(id, i)).toList();
        });
    }

    public List<DueAttributeView> saveAttributes(UUID org, UUID userId, String ip, UUID id,
            List<AttributeCommand> cmds) {
        return port.inTenant(org, () -> {
            requireEditable(org, id);
            List<Attribute> list = new ArrayList<>();
            for (AttributeCommand c : cmds == null ? List.<AttributeCommand>of() : cmds) {
                if (c.attributeName() == null || c.attributeName().isBlank()) {
                    throw DueException.invalid("Todo atributo precisa de nome (attributeName).");
                }
                int conf = c.aiConfidence() == null ? 0 : c.aiConfidence();
                if (conf < 0 || conf > 100) {
                    throw DueException.invalid("aiConfidence deve estar entre 0 e 100.");
                }
                String src = c.source() == null ? "USUARIO" : c.source().trim().toUpperCase(java.util.Locale.ROOT);
                if (!SOURCES.contains(src)) {
                    throw DueException.invalid("Origem do atributo inválida: " + c.source() + ".");
                }
                list.add(new Attribute(null, digits(c.ncm()), c.attributeName().trim(),
                        c.attributeValue() == null ? null : c.attributeValue().trim(),
                        Boolean.TRUE.equals(c.required()), Boolean.TRUE.equals(c.aiSuggested()), conf, src));
            }
            port.replaceAttributes(org, id, list);
            port.touch(org, id);
            audit(org, id, userId, ip, "Atributos da DU-E salvos", list.size() + " atributo(s) salvo(s).");
            refresh(org, id);
            return port.attributes(org, id).stream().map(a -> attributeView(id, a)).toList();
        });
    }

    public DueView changeStatus(UUID org, UUID userId, String ip, UUID id, StatusCommand cmd) {
        return port.inTenant(org, () -> {
            Due due = require(org, id);
            DueStatus target = DueStatus.parse(cmd == null ? null : cmd.status())
                    .orElseThrow(() -> DueException.invalid("Status inválido."));
            if (!due.status().canMoveTo(target)) {
                throw DueException.unprocessable("DUE_TRANSITION_INVALID", "Transição não permitida: "
                        + due.status().label() + " → " + target.label() + ".");
            }
            String oficial = due.numeroOficial();
            if (target == DueStatus.PRONTO_ENVIO) {
                boolean critical = evaluate(org, due).validations().stream()
                        .anyMatch(v -> "CRITICAL".equals(v.severity()) && "fail".equals(v.status()));
                if (critical) {
                    throw DueException.unprocessable("DUE_CRITICAL_PENDING",
                            "Há pendências críticas. Corrija as validações antes de marcar como pronta para envio.");
                }
            }
            if (target == DueStatus.ENVIADO) {
                String n = cmd.numeroOficial() == null ? "" : cmd.numeroOficial().trim();
                if (!n.matches("[0-9A-Za-z]{8,20}")) {
                    throw DueException.unprocessable("DUE_NUMERO_OFICIAL_REQUIRED",
                            "Informe o número oficial da DU-E registrada no Portal Único (8 a 20 caracteres alfanuméricos).");
                }
                oficial = n;
            }
            Due moved = due.withStatus(target, oficial);
            if (!port.update(moved, headerOf(due), due.version())) {
                throw DueException.conflict("A DU-E foi alterada por outro usuário. Recarregue e tente novamente.");
            }
            String obs = cmd.observacao() == null || cmd.observacao().isBlank()
                    ? "Status alterado de " + due.status().label() + " para " + target.label()
                    : cmd.observacao().trim();
            addEvent(org, id, userId, ip, "STATUS", target.name(), "Status alterado para " + target.label(), obs);
            return refresh(org, id);
        });
    }

    // ---------------------------------------------------------------- exportacoes

    public byte[] pdf(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Due due = require(org, id);
            List<Item> items = port.items(org, id);
            List<Attribute> attrs = port.attributes(org, id);
            List<Document> docs = port.documents(org, id);
            return pdf.mirror(due, items, attrs, docs, DueValidator.evaluate(due, items, attrs, docs));
        });
    }

    public byte[] xml(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Due due = require(org, id);
            return DueXmlBuilder.build(due, port.items(org, id), port.attributes(org, id),
                    port.documents(org, id));
        });
    }

    public byte[] reportPdf(UUID org, Filter filter) {
        return port.inTenant(org, () -> {
            List<Summary> rows = port.search(org, filter);
            String org1 = port.exporterDefaults(org).map(Header::exporterName).orElse("");
            return pdf.report(rows, port.metrics(org), describe(filter), org1);
        });
    }

    // ---------------------------------------------------------------- internos

    private DueView createDue(UUID org, UUID userId, String ip, UUID exportId, Header h, List<Item> items,
            String action) {
        Due due = port.insert(org, userId, exportId, port.nextReference(org), h);
        if (!items.isEmpty()) {
            port.replaceItems(org, due.id(), items);
        }
        addEvent(org, due.id(), userId, ip, "STATUS", DueStatus.RASCUNHO.name(), action, due.reference());
        return refresh(org, due.id());
    }

    /** Recalcula e persiste score/completude; devolve a DU-E atualizada. */
    DueView refresh(UUID org, UUID id) {
        Due due = require(org, id);
        evaluate(org, due);
        return view(org, require(org, id));
    }

    /** Estado lido da DU-E + avaliacao deterministica pura (sem ajuste da IA). */
    record Snapshot(Due due, List<Item> items, List<Attribute> attrs, List<Document> docs, Evaluation base) {
        String inputJson() {
            return DueAiSupport.inputJson(due, items, attrs, docs, base);
        }
    }

    Snapshot snapshot(UUID org, UUID id) {
        Due due = require(org, id);
        List<Item> items = port.items(org, id);
        List<Attribute> attrs = port.attributes(org, id);
        List<Document> docs = port.documents(org, id);
        return new Snapshot(due, items, attrs, docs, DueValidator.evaluate(due, items, attrs, docs));
    }

    Evaluation evaluate(UUID org, Due due) {
        List<Item> items = port.items(org, due.id());
        List<Attribute> attrs = port.attributes(org, due.id());
        List<Document> docs = port.documents(org, due.id());
        Evaluation base = DueValidator.evaluate(due, items, attrs, docs);
        Evaluation ev = base;
        var insight = port.insight(org, due.id());
        if (insight.isPresent()) {
            String hash = DueAiSupport.sha256(DueAiSupport.inputJson(due, items, attrs, docs, base));
            if (hash.equals(insight.get().inputHash())) {
                int adj = DueAiSupport.adjustmentOf(insight.get().payloadJson());
                ev = new Evaluation(base.validations(), base.score(), DueAiSupport.rejection(base.score(), adj),
                        base.completionPercentage());
            }
        }
        if (ev.score() != due.complianceScore() || ev.rejectionProbability() != due.rejectionProbability()
                || ev.completionPercentage() != due.completionPercentage()) {
            port.saveEvaluation(org, due.id(), ev.score(), ev.rejectionProbability(), ev.completionPercentage());
        }
        return ev;
    }

    Due require(UUID org, UUID id) {
        return port.find(org, id).orElseThrow(DueException::notFound);
    }

    Due requireEditable(UUID org, UUID id) {
        Due due = require(org, id);
        if (!due.status().editable()) {
            throw DueException.unprocessable("DUE_NOT_EDITABLE",
                    "A DU-E no status " + due.status().label() + " não pode ser editada.");
        }
        return due;
    }

    void audit(UUID org, UUID id, UUID userId, String ip, String action, String details) {
        addEvent(org, id, userId, ip, "AUDIT", null, action, details);
    }

    void addEvent(UUID org, UUID id, UUID userId, String ip, String kind, String status, String action,
            String details) {
        port.addEvent(new Event(UUID.randomUUID(), id, org, kind, status, action, details, "EIP", userId,
                port.userName(userId), ip, null));
    }

    private DueView view(UUID org, Due due) {
        List<Item> items = port.items(org, due.id());
        Item first = items.isEmpty() ? null : items.get(0);
        BigDecimal qty = items.stream().map(i -> nz(i.quantity())).reduce(BigDecimal.ZERO, BigDecimal::add);
        return toView(due, first == null ? null : first.productName(), first == null ? null : first.ncm(), qty,
                first == null ? null : first.unit(), items.size());
    }

    private static DueView toView(Summary s) {
        return toView(s.due(), s.productName(), s.ncm(), s.quantity(), s.unit(), -1);
    }

    private static DueView toView(Due d, String product, String ncm, BigDecimal qty, String unit, int count) {
        return new DueView(d.id().toString(), d.numeroOficial() != null ? d.numeroOficial() : d.reference(),
                d.reference(), d.numeroOficial(), d.exportId() == null ? null : d.exportId().toString(),
                d.status().name(), d.status().label(), nvl(d.exporterName(), ""), nvl(d.exporterCnpj(), ""),
                nvl(d.importerName(), ""), nvl(d.destinationCountry(), ""), nvl(product, ""), nvl(ncm, ""),
                qty == null ? BigDecimal.ZERO : qty, nvl(unit, ""), nz(d.totalValue()), d.currency(),
                nvl(d.incoterm(), ""), nvl(d.portOrigin(), ""), nvl(d.portDestination(), ""),
                nvl(d.transportMode(), ""), nvl(d.contractNumber(), ""), nvl(d.invoiceNumber(), ""),
                d.completionPercentage(), d.complianceScore(), d.rejectionProbability(), d.createdAt(),
                d.updatedAt(), d.lastSiscomexSync(), nvl(d.createdByName(), ""), count, d.version());
    }

    private static DueProductView productView(UUID dueId, Item i) {
        return new DueProductView(i.id().toString(), dueId.toString(), nvl(i.productName(), ""),
                nvl(i.ncm(), ""), i.quantity(), nvl(i.unit(), ""), i.unitPrice(), i.totalValue(),
                i.lots() == null ? List.of() : i.lots(), i.netWeightKg(), i.grossWeightKg());
    }

    static DueAttributeView attributeView(UUID dueId, Attribute a) {
        return new DueAttributeView(a.id().toString(), dueId.toString(), nvl(a.ncm(), ""), a.name(),
                nvl(a.value(), ""), a.required(), a.aiSuggested(), a.aiConfidence(), a.source());
    }

    static DueDocumentView documentView(UUID dueId, Document d) {
        return new DueDocumentView(d.id().toString(), dueId.toString(),
                d.documentId() == null ? null : d.documentId().toString(), d.docType(), nvl(d.docNumber(), ""),
                d.status().toLowerCase(java.util.Locale.ROOT), d.issueDate(), d.linkedAt(), d.ocrScore());
    }

    static Header headerOf(Due d) {
        return new Header(d.exporterName(), d.exporterCnpj(), d.importerName(), d.destinationCountry(),
                d.portOrigin(), d.portDestination(), d.incoterm(), d.transportMode(), d.contractNumber(),
                d.invoiceNumber(), d.currency(), d.totalValue());
    }

    /** Mescla o comando com o fallback (exportador padrao no create; valores atuais no update). */
    private static Header header(DueCommand c, Header fallback) {
        boolean update = fallback != null && c.version() != null;
        String exporter = update ? c.exporterName() : first(c.exporterName(), fallback == null ? null : fallback.exporterName());
        String cnpj = update ? c.exporterCnpj() : first(c.exporterCnpj(), fallback == null ? null : fallback.exporterCnpj());
        BigDecimal total = c.totalValue();
        if (total != null && total.signum() < 0) {
            throw DueException.invalid("O valor total não pode ser negativo.");
        }
        String currency = c.currency() == null || c.currency().isBlank() ? "USD"
                : c.currency().trim().toUpperCase(java.util.Locale.ROOT);
        if (!currency.matches("[A-Z]{3}")) {
            throw DueException.invalid("Moeda inválida; use o código ISO de 3 letras (ex.: USD).");
        }
        String incoterm = trim(c.incoterm());
        return new Header(trim(exporter), trim(cnpj), trim(c.importerName()), trim(c.destinationCountry()),
                trim(c.portOrigin()), trim(c.portDestination()), incoterm == null ? null
                        : incoterm.toUpperCase(java.util.Locale.ROOT), trim(c.transportMode()),
                trim(c.contractNumber()), trim(c.invoiceNumber()), currency, total == null ? BigDecimal.ZERO : total);
    }

    private static Item item(ItemCommand c) {
        BigDecimal qty = nz(c.quantity());
        BigDecimal price = nz(c.unitPrice());
        if (qty.signum() < 0 || price.signum() < 0 || nz(c.netWeight()).signum() < 0
                || nz(c.grossWeight()).signum() < 0) {
            throw DueException.invalid("Quantidade, preço e pesos não podem ser negativos.");
        }
        BigDecimal total = c.totalValue() != null ? c.totalValue()
                : qty.multiply(price).setScale(2, RoundingMode.HALF_UP);
        return new Item(null, trim(c.productName()), digits(c.ncm()), qty, trim(c.unit()), price, total,
                nz(c.netWeight()), nz(c.grossWeight()), c.linkedLots() == null ? List.of() : c.linkedLots());
    }

    private static String changes(Header a, Header b) {
        List<String> ch = new ArrayList<>();
        diff(ch, "exportador", a.exporterName(), b.exporterName());
        diff(ch, "CNPJ", a.exporterCnpj(), b.exporterCnpj());
        diff(ch, "importador", a.importerName(), b.importerName());
        diff(ch, "país de destino", a.destinationCountry(), b.destinationCountry());
        diff(ch, "porto de origem", a.portOrigin(), b.portOrigin());
        diff(ch, "porto de destino", a.portDestination(), b.portDestination());
        diff(ch, "incoterm", a.incoterm(), b.incoterm());
        diff(ch, "modal", a.transportMode(), b.transportMode());
        diff(ch, "contrato", a.contractNumber(), b.contractNumber());
        diff(ch, "invoice", a.invoiceNumber(), b.invoiceNumber());
        diff(ch, "moeda", a.currency(), b.currency());
        if (a.totalValue() == null || b.totalValue() == null ? a.totalValue() != b.totalValue()
                : a.totalValue().compareTo(b.totalValue()) != 0) {
            ch.add("valor total: " + a.totalValue() + " → " + b.totalValue());
        }
        return ch.isEmpty() ? "Nenhum campo alterado." : "Campos alterados: " + String.join("; ", ch) + ".";
    }

    private static void diff(List<String> out, String name, String a, String b) {
        if (!Objects.equals(nvl(a, ""), nvl(b, ""))) {
            out.add(name + ": \"" + nvl(a, "") + "\" → \"" + nvl(b, "") + "\"");
        }
    }

    private static String describe(Filter f) {
        List<String> p = new ArrayList<>();
        add(p, "status", f.status());
        add(p, "exportador", f.exporter());
        add(p, "país", f.country());
        add(p, "produto", f.product());
        add(p, "porto", f.port());
        add(p, "busca", f.q());
        LocalDate from = f.from();
        LocalDate to = f.to();
        if (from != null) {
            p.add("de " + from);
        }
        if (to != null) {
            p.add("até " + to);
        }
        return p.isEmpty() ? "Sem filtros" : String.join(" | ", p);
    }

    private static void add(List<String> p, String k, String v) {
        if (v != null && !v.isBlank()) {
            p.add(k + ": " + v.trim());
        }
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    static String digits(String s) {
        return s == null ? null : s.replaceAll("\\D", "");
    }

    private static String first(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }

    private static String nvl(String s, String d) {
        return s == null ? d : s;
    }

    private static BigDecimal nz(BigDecimal n) {
        return n == null ? BigDecimal.ZERO : n;
    }
}

