package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.eip.modules.customs.application.InvViews.InvoiceCommand;
import com.eip.modules.customs.application.InvViews.InvoiceMetricsView;
import com.eip.modules.customs.application.InvViews.InvoiceOptionsView;
import com.eip.modules.customs.application.InvViews.InvoiceProductView;
import com.eip.modules.customs.application.InvViews.InvoiceRelatedDocView;
import com.eip.modules.customs.application.InvViews.InvoiceTimelineView;
import com.eip.modules.customs.application.InvViews.InvoiceValidationView;
import com.eip.modules.customs.application.InvViews.InvoiceView;
import com.eip.modules.customs.application.InvViews.ItemCommand;
import com.eip.modules.customs.application.InvViews.Option;
import com.eip.modules.customs.application.InvViews.RelatedDocCommand;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.InvCodes;
import com.eip.modules.customs.domain.model.InvModel.Evaluation;
import com.eip.modules.customs.domain.model.InvModel.Filter;
import com.eip.modules.customs.domain.model.InvModel.Header;
import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvModel.Metrics;
import com.eip.modules.customs.domain.model.InvModel.Totals;
import com.eip.modules.customs.domain.model.InvStatus;
import com.eip.modules.customs.domain.model.InvValidator;
import com.eip.modules.customs.domain.port.out.InvPdfPort;
import com.eip.modules.customs.domain.port.out.InvPort;

import lombok.RequiredArgsConstructor;

/**
 * Casos de uso da Commercial Invoice (parte 1): cadastro com resolucao pelos cadastros, itens, totais sempre
 * recalculados, validacao deterministica persistida a cada alteracao, transicoes, duplicacao e PDF/DOCX.
 */
@Service
@RequiredArgsConstructor
public class InvService {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final InvPort port;
    private final InvPdfPort pdf;

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    // ---------------------------------------------------------------- consulta

    public List<InvoiceView> list(UUID org, Filter f) {
        return port.inTenant(org, () -> port.search(org, f).stream().map(InvService::toView).toList());
    }

    public InvoiceMetricsView metrics(UUID org) {
        return port.inTenant(org, () -> {
            Metrics m = metricsOf(port.search(org, Filter.none()));
            return new InvoiceMetricsView(m.totalInvoices(), m.draftCount(), m.approvedCount(), m.sentCount(),
                    m.totalValueUsd(), m.avgDocScore());
        });
    }

    /**
     * totalValueUSD: soma das invoices em USD; invoices em BRL com taxa informada entram convertidas
     * (total / taxa). Demais moedas nao sao convertidas.
     */
    static Metrics metricsOf(List<Invoice> rows) {
        long draft = 0;
        long approved = 0;
        long sent = 0;
        long scoreSum = 0;
        long scored = 0;
        BigDecimal usd = BigDecimal.ZERO;
        for (Invoice i : rows) {
            switch (i.status()) {
                case RASCUNHO -> draft++;
                case APROVADA -> approved++;
                case ENVIADA -> sent++;
                default -> {
                }
            }
            if (i.docScore() != null) {
                scoreSum += i.docScore();
                scored++;
            }
            BigDecimal total = i.totalValue() == null ? BigDecimal.ZERO : i.totalValue();
            if ("USD".equalsIgnoreCase(i.currency())) {
                usd = usd.add(total);
            } else if ("BRL".equalsIgnoreCase(i.currency()) && i.exchangeRate() != null
                    && i.exchangeRate().signum() > 0) {
                usd = usd.add(total.divide(i.exchangeRate(), 2, RoundingMode.HALF_UP));
            }
        }
        return new Metrics(rows.size(), draft, approved, sent, usd.setScale(2, RoundingMode.HALF_UP),
                scored == 0 ? 0 : Math.round((float) scoreSum / scored));
    }

    public InvoiceOptionsView options(UUID org) {
        return port.inTenant(org, () -> {
            var o = port.options(org);
            return new InvoiceOptionsView(
                    Arrays.stream(InvStatus.values()).map(s -> new Option(s.name(), s.label())).toList(),
                    InvCodes.PAYMENT_METHODS.entrySet().stream().map(e -> new Option(e.getKey(), e.getValue()))
                            .toList(),
                    InvCodes.SALE_CONDITIONS.entrySet().stream().map(e -> new Option(e.getKey(), e.getValue()))
                            .toList(),
                    o.buyers(), o.countries(), o.currencies(), o.ports());
        });
    }

    public InvoiceView get(UUID org, UUID id) {
        return port.inTenant(org, () -> toView(require(org, id)));
    }

    public List<InvoiceProductView> items(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.items(org, id).stream().map(i -> itemView(id, i)).toList();
        });
    }

    public List<InvoiceValidationView> validations(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Invoice inv = require(org, id);
            return validationViews(inv, evaluation(org, inv));
        });
    }

    public List<InvoiceTimelineView> timeline(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.events(org, id).stream().map(e -> new InvoiceTimelineView(e.id().toString(), id.toString(),
                    e.event(), e.createdAt(), e.userName() == null ? "Sistema" : e.userName(),
                    e.details() == null ? "" : e.details())).toList();
        });
    }

    public List<InvoiceRelatedDocView> documents(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.documents(org, id).stream().map(d -> relatedView(id, d)).toList();
        });
    }

    // ---------------------------------------------------------------- escrita

    public InvoiceView create(UUID org, UUID userId, InvoiceCommand cmd) {
        InvoiceCommand c = cmd == null ? emptyCommand() : cmd;
        return port.inTenant(org, () -> {
            Header h = resolve(org, c);
            Invoice inv = insert(org, userId, h, InvStatus.RASCUNHO);
            port.addEvent(org, inv.id(), userId, "Invoice criada", "Invoice " + inv.invoiceNumber());
            recompute(org, inv.id());
            return toView(require(org, inv.id()));
        });
    }

    public InvoiceView createFromExport(UUID org, UUID userId, UUID exportId) {
        return port.inTenant(org, () -> {
            var seed = port.exportSeed(org, exportId)
                    .orElseThrow(() -> new DueException("EXPORT_NOT_FOUND", "Exportação não encontrada.", 404));
            Header s = seed.header();
            var defaults = port.defaultExporter(org);
            String exporter = has(s.exporterName()) ? s.exporterName() : defaults.map(d -> d.name()).orElse(null);
            String cnpj = has(s.exporterCnpj()) ? s.exporterCnpj() : defaults.map(d -> d.cnpj()).orElse(null);
            String country = s.buyerCountry() == null ? null : s.buyerCountry().trim().toUpperCase();
            if (country == null || !country.matches("[A-Z]{2}") || !port.countryExists(country)) {
                country = null;
            }
            String inco = trim(s.incoterm()) == null ? null : s.incoterm().trim().toUpperCase();
            Header h = new Header(null, exporter, cnpj, s.buyerId(), s.buyerName(), s.buyerAddress(), country, null,
                    null, inco, null, null, has(s.currency()) ? s.currency().trim().toUpperCase() : "USD", null,
                    null, null, today(), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null,
                    exportId, seed.dueId(), null);
            Invoice inv = insert(org, userId, h, InvStatus.GERADA);
            port.replaceItems(org, inv.id(), seed.items().stream().map(InvService::withTotal).toList());
            port.addEvent(org, inv.id(), userId, "Invoice gerada da exportação",
                    "Pré-preenchida a partir da exportação " + exportId + ".");
            recompute(org, inv.id());
            return toView(require(org, inv.id()));
        });
    }

    public InvoiceView update(UUID org, UUID userId, UUID id, InvoiceCommand cmd) {
        if (cmd == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        if (cmd.version() == null) {
            throw DueException.invalid("Informe a versão da invoice.");
        }
        return port.inTenant(org, () -> {
            Invoice current = requireEditable(org, id);
            Header h = resolve(org, cmd);
            boolean ok;
            try {
                ok = port.update(org, id, h, current.status().afterEdit(), cmd.version());
            } catch (DuplicateKeyException e) {
                throw duplicate();
            }
            if (!ok) {
                throw DueException.conflict("A invoice foi alterada por outro usuário. Recarregue e tente novamente.");
            }
            port.addEvent(org, id, userId, "Invoice atualizada", "Dados da invoice editados.");
            recompute(org, id);
            return toView(require(org, id));
        });
    }

    public List<InvoiceProductView> replaceItems(UUID org, UUID userId, UUID id, List<ItemCommand> cmds) {
        if (cmds == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        return port.inTenant(org, () -> {
            Invoice current = requireEditable(org, id);
            List<Item> items = new ArrayList<>();
            for (ItemCommand c : cmds) {
                items.add(resolveItem(org, c));
            }
            port.replaceItems(org, id, items);
            InvStatus next = current.status().afterEdit();
            if (next != current.status()) {
                port.setStatus(org, id, next);
            }
            port.addEvent(org, id, userId, "Itens atualizados", items.size() + " item(ns) na invoice.");
            recompute(org, id);
            return port.items(org, id).stream().map(i -> itemView(id, i)).toList();
        });
    }

    public InvoiceView duplicate(UUID org, UUID userId, UUID id) {
        return port.inTenant(org, () -> {
            Invoice o = require(org, id);
            Header h = new Header(null, o.exporterName(), o.exporterCnpj(), o.buyerId(), o.buyerName(),
                    o.buyerAddress(), o.buyerCountry(), o.portOrigin(), o.portDestination(), o.incoterm(),
                    o.paymentMethod(), o.saleCondition(), o.currency(), o.exchangeRate(), o.exchangeRateDate(),
                    o.exchangeRateSource(), today(), o.freight(), o.insurance(), o.discount(), o.otherExpenses(),
                    o.contractNumber(), o.exportId(), null, o.packingListNumber());
            Invoice n = insert(org, userId, h, InvStatus.RASCUNHO);
            port.replaceItems(org, n.id(), port.items(org, id));
            port.addEvent(org, n.id(), userId, "Invoice duplicada", "Copiada da invoice " + o.invoiceNumber() + ".");
            port.addEvent(org, id, userId, "Invoice duplicada", "Nova invoice " + n.invoiceNumber() + " criada.");
            recompute(org, n.id());
            return toView(require(org, n.id()));
        });
    }

    public InvoiceView validate(UUID org, UUID userId, UUID id) {
        return port.inTenant(org, () -> {
            Invoice inv = require(org, id);
            Evaluation ev = refreshEvaluation(org, inv);
            String detail = "Score " + ev.score() + "%, probabilidade de rejeição " + ev.rejectionProbability() + "%.";
            boolean promotable = inv.status() == InvStatus.RASCUNHO || inv.status() == InvStatus.GERADA
                    || inv.status() == InvStatus.EDITADA;
            if (promotable && !ev.criticalFail()) {
                port.setStatus(org, id, InvStatus.VALIDADA);
                detail += " Status alterado para Validada.";
            } else if (ev.criticalFail()) {
                detail += " Há falhas críticas.";
            }
            port.addEvent(org, id, userId, "Validação executada", detail);
            return toView(require(org, id));
        });
    }

    public InvoiceView changeStatus(UUID org, UUID userId, UUID id, String status, String observacao) {
        InvStatus to = InvStatus.parse(status);
        return port.inTenant(org, () -> {
            Invoice inv = require(org, id);
            if (!InvStatus.canTransition(inv.status(), to)) {
                throw DueException.unprocessable("INV_INVALID_TRANSITION",
                        "Transição de " + inv.status().label() + " para " + to.label() + " não permitida.");
            }
            if (to == InvStatus.VALIDADA) {
                Evaluation ev = refreshEvaluation(org, inv);
                if (ev.criticalFail()) {
                    throw DueException.unprocessable("INV_VALIDATION_FAILED",
                            "A invoice possui falhas críticas e não pode ser validada.");
                }
            }
            port.setStatus(org, id, to);
            port.addEvent(org, id, userId, "Status alterado para " + to.label(), "De " + inv.status().label()
                    + " para " + to.label() + (has(observacao) ? ". " + observacao.trim() : ""));
            return toView(require(org, id));
        });
    }

    public InvoiceRelatedDocView addDocument(UUID org, UUID userId, UUID id, RelatedDocCommand cmd) {
        if (cmd == null || !has(cmd.documentType())) {
            throw DueException.invalid("Informe o tipo do documento.");
        }
        String st = has(cmd.status()) ? cmd.status().trim().toLowerCase() : "pending";
        if (!List.of("valid", "pending", "missing").contains(st)) {
            throw DueException.invalid("Status do documento deve ser valid, pending ou missing.");
        }
        return port.inTenant(org, () -> {
            require(org, id);
            var d = port.addRelatedDocument(org, id, cmd.documentType().trim(), trim(cmd.documentNumber()), st);
            port.addEvent(org, id, userId, "Documento vinculado", cmd.documentType().trim()
                    + (has(cmd.documentNumber()) ? " " + cmd.documentNumber().trim() : ""));
            return relatedView(id, d);
        });
    }

    public void removeDocument(UUID org, UUID userId, UUID id, UUID docId) {
        port.inTenant(org, () -> {
            require(org, id);
            if (!port.deleteRelatedDocument(org, id, docId)) {
                throw notFound("Documento não encontrado.");
            }
            port.addEvent(org, id, userId, "Documento desvinculado", "Documento relacionado removido.");
            return null;
        });
    }

    // ---------------------------------------------------------------- PDF / DOCX

    public byte[] pdf(UUID org, UUID id) {
        return port.inTenant(org, () -> pdf.invoicePdf(require(org, id), port.items(org, id)));
    }

    public byte[] docx(UUID org, UUID id) {
        return port.inTenant(org, () -> pdf.invoiceDocx(require(org, id), port.items(org, id)));
    }

    public byte[] reportPdf(UUID org, Filter f) {
        return port.inTenant(org, () -> {
            List<Invoice> rows = port.search(org, f);
            return pdf.reportPdf(rows, metricsOf(rows), describe(f));
        });
    }

    public byte[] reportDocx(UUID org, Filter f) {
        return port.inTenant(org, () -> {
            List<Invoice> rows = port.search(org, f);
            return pdf.reportDocx(rows, metricsOf(rows), describe(f));
        });
    }

    static String describe(Filter f) {
        List<String> parts = new ArrayList<>();
        add(parts, "Status", f.status());
        add(parts, "Comprador", f.buyer());
        add(parts, "País", f.country());
        add(parts, "Moeda", f.currency());
        add(parts, "Porto", f.port());
        if (f.from() != null) {
            parts.add("Emissão a partir de " + f.from());
        }
        if (f.to() != null) {
            parts.add("Emissão até " + f.to());
        }
        add(parts, "Busca", f.q());
        return parts.isEmpty() ? "Sem filtros" : String.join(" | ", parts);
    }

    private static void add(List<String> parts, String label, String value) {
        if (has(value)) {
            parts.add(label + ": " + value.trim());
        }
    }

    // ---------------------------------------------------------------- internos

    private Invoice insert(UUID org, UUID userId, Header h, InvStatus status) {
        try {
            return port.insert(org, userId, h, status);
        } catch (DuplicateKeyException e) {
            throw duplicate();
        }
    }

    Invoice require(UUID org, UUID id) {
        return port.find(org, id).orElseThrow(() -> notFound("Invoice não encontrada."));
    }

    Invoice requireEditable(UUID org, UUID id) {
        Invoice inv = require(org, id);
        if (!inv.status().editable()) {
            throw DueException.unprocessable("INV_NOT_EDITABLE",
                    "Invoice " + inv.status().label().toLowerCase() + " não pode ser editada.");
        }
        return inv;
    }

    Evaluation evaluation(UUID org, Invoice inv) {
        return InvValidator.evaluate(inv, port.items(org, inv.id()), port.reference(org, inv));
    }

    private Evaluation refreshEvaluation(UUID org, Invoice inv) {
        Evaluation ev = evaluation(org, inv);
        port.saveEvaluation(org, inv.id(), ev.score(), ev.rejectionProbability(), ev.completion());
        return ev;
    }

    /** Recalcula totais a partir dos itens e persiste totais + score/completude. */
    void recompute(UUID org, UUID id) {
        Invoice inv = require(org, id);
        Totals t = InvValidator.totals(port.items(org, id), inv.freight(), inv.insurance(), inv.otherExpenses(),
                inv.discount());
        port.saveTotals(org, id, t);
        refreshEvaluation(org, require(org, id));
    }

    private Header resolve(UUID org, InvoiceCommand cmd) {
        UUID buyerId = uuid(cmd.buyerId(), "comprador");
        String buyerName = trim(cmd.buyerName());
        String address = trim(cmd.buyerAddress());
        String country = has(cmd.buyerCountry()) ? cmd.buyerCountry().trim().toUpperCase() : null;
        if (buyerId != null) {
            var b = port.buyer(org, buyerId).orElseThrow(() -> DueException.invalid("Comprador não encontrado."));
            buyerName = b.name();
            if (address == null) {
                address = trim(b.address());
            }
            if (country == null && has(b.country()) && b.country().trim().matches("(?i)[A-Z]{2}")) {
                country = b.country().trim().toUpperCase();
            }
        }
        if (country != null && (!country.matches("[A-Z]{2}") || !port.countryExists(country))) {
            throw DueException.invalid("País inválido. Use o código ISO2 de um país cadastrado.");
        }
        UUID exportId = uuid(cmd.exportId(), "exportação");
        String exporter = trim(cmd.exporterName());
        String cnpj = trim(cmd.exporterCnpj());
        if (exportId != null) {
            var e = port.export(org, exportId).orElseThrow(() -> DueException.invalid("Exportação não encontrada."));
            if (exporter == null) {
                exporter = trim(e.exporterName());
            }
            if (cnpj == null) {
                cnpj = trim(e.exporterCnpj());
            }
        }
        UUID dueId = uuid(cmd.dueId(), "DU-E");
        if (dueId != null) {
            port.dueNumber(org, dueId).orElseThrow(() -> DueException.invalid("DU-E não encontrada."));
        }
        if (exporter == null || cnpj == null) {
            var d = port.defaultExporter(org);
            if (exporter == null) {
                exporter = d.map(x -> x.name()).orElse(null);
            }
            if (cnpj == null) {
                cnpj = d.map(x -> x.cnpj()).orElse(null);
            }
        }
        String payment = has(cmd.paymentMethod()) ? cmd.paymentMethod().trim().toUpperCase() : null;
        if (payment != null && !InvCodes.PAYMENT_METHODS.containsKey(payment)) {
            throw DueException.invalid("Forma de pagamento inválida: " + cmd.paymentMethod());
        }
        String sale = has(cmd.saleCondition()) ? cmd.saleCondition().trim().toUpperCase() : null;
        if (sale != null && !InvCodes.SALE_CONDITIONS.containsKey(sale)) {
            throw DueException.invalid("Condição de venda inválida: " + cmd.saleCondition());
        }
        String source = has(cmd.exchangeRateSource()) ? cmd.exchangeRateSource().trim().toUpperCase() : null;
        if (source != null && !source.equals("BCB_PTAX") && !source.equals("MANUAL")) {
            throw DueException.invalid("Fonte da taxa deve ser BCB_PTAX ou MANUAL.");
        }
        BigDecimal rate = cmd.exchangeRate();
        if (rate != null && rate.signum() <= 0) {
            rate = null;
        }
        if (rate == null) {
            source = null;
        } else if (source == null) {
            source = "MANUAL";
        }
        String currency = has(cmd.currency()) ? cmd.currency().trim().toUpperCase() : "USD";
        return new Header(trim(cmd.invoiceNumber()), exporter, cnpj, buyerId, buyerName, address, country,
                trim(cmd.portOrigin()), trim(cmd.portDestination()),
                has(cmd.incoterm()) ? cmd.incoterm().trim().toUpperCase() : null, payment, sale, currency, rate,
                rate == null ? null : cmd.exchangeRateDate(), source, cmd.issueDate(),
                money(cmd.freight(), "frete"), money(cmd.insurance(), "seguro"), money(cmd.discount(), "desconto"),
                money(cmd.otherExpenses(), "outras despesas"), trim(cmd.contractNumber()), exportId, dueId,
                trim(cmd.packingListNumber()));
    }

    private Item resolveItem(UUID org, ItemCommand c) {
        if (c == null) {
            throw DueException.invalid("Item inválido.");
        }
        UUID productId = uuid(c.productId(), "produto");
        String name = trim(c.productName());
        String commercial = trim(c.commercialDescription());
        String ncm = trim(c.ncm());
        if (productId != null) {
            var p = port.product(org, productId).orElseThrow(() -> DueException.invalid("Produto não encontrado."));
            name = p.name();
            if (commercial == null) {
                commercial = trim(p.description());
            }
            if (ncm == null) {
                ncm = p.ncm();
            }
        }
        if (ncm != null) {
            ncm = ncm.replaceAll("\\D", "");
        }
        BigDecimal qty = money(c.quantity(), "quantidade");
        BigDecimal price = money(c.unitPrice(), "preço unitário");
        String origin = has(c.countryOrigin()) ? c.countryOrigin().trim().toUpperCase() : "BR";
        if (!origin.matches("[A-Z]{2}")) {
            throw DueException.invalid("País de origem do item deve ser ISO2.");
        }
        return new Item(null, productId, name, commercial, trim(c.technicalDescription()), ncm, qty, trim(c.unit()),
                money(c.netWeightKg(), "peso líquido"), money(c.grossWeightKg(), "peso bruto"), price,
                InvValidator.lineTotal(qty, price), origin, trim(c.lot()));
    }

    private static Item withTotal(Item i) {
        return new Item(i.id(), i.productId(), i.productName(), i.commercialDescription(), i.technicalDescription(),
                i.ncm(), i.quantity(), i.unit(), i.netWeightKg(), i.grossWeightKg(), i.unitPrice(),
                InvValidator.lineTotal(i.quantity(), i.unitPrice()), i.countryOrigin(), i.lot());
    }

    private static BigDecimal money(BigDecimal v, String what) {
        if (v == null) {
            return BigDecimal.ZERO;
        }
        if (v.signum() < 0) {
            throw DueException.invalid("O valor de " + what + " não pode ser negativo.");
        }
        return v;
    }

    private static InvoiceCommand emptyCommand() {
        return new InvoiceCommand(null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    static InvoiceView toView(Invoice i) {
        return new InvoiceView(i.id().toString(), i.invoiceNumber(), i.status().name(), i.status().label(),
                nvl(i.exporterName()), nvl(i.exporterCnpj()), str(i.buyerId()), nvl(i.buyerName()),
                nvl(i.buyerAddress()), nvl(i.buyerCountry()), nvl(i.portOrigin()), nvl(i.portDestination()),
                nvl(i.incoterm()), nvl(i.paymentMethod()), InvCodes.paymentLabel(i.paymentMethod()),
                nvl(i.saleCondition()), InvCodes.saleLabel(i.saleCondition()), nvl(i.currency()), i.exchangeRate(),
                i.exchangeRateDate(), i.exchangeRateSource(), i.issueDate(), i.subtotal(), i.freight(),
                i.insurance(), i.discount(), i.otherExpenses(), i.totalValue(), i.totalNetWeight(),
                i.totalGrossWeight(), i.totalQuantity(), nvl(i.contractNumber()), str(i.exportId()),
                nvl(i.exportReference()), str(i.dueId()), nvl(i.dueNumber()), nvl(i.packingListNumber()),
                i.completionPercentage(), i.docScore() == null ? 0 : i.docScore(),
                i.rejectionProbability() == null ? 0 : i.rejectionProbability(), i.createdAt(), i.updatedAt(),
                nvl(i.createdByName()), i.version());
    }

    private static InvoiceProductView itemView(UUID invoiceId, Item i) {
        return new InvoiceProductView(str(i.id()), invoiceId.toString(), str(i.productId()), nvl(i.productName()),
                nvl(i.commercialDescription()), nvl(i.technicalDescription()), nvl(i.ncm()), i.quantity(),
                nvl(i.unit()), i.netWeightKg(), i.grossWeightKg(), i.unitPrice(), i.totalValue(),
                nvl(i.countryOrigin()), nvl(i.lot()));
    }

    private static InvoiceRelatedDocView relatedView(UUID invoiceId, com.eip.modules.customs.domain.model.InvModel.Document d) {
        return new InvoiceRelatedDocView(d.id().toString(), invoiceId.toString(),
                nvl(d.documentType()).isEmpty() && "ARQUIVO".equals(d.kind()) ? "COMMERCIAL_INVOICE"
                        : nvl(d.documentType()),
                nvl(d.documentNumber()), d.status() == null ? ("ARQUIVO".equals(d.kind()) ? "valid" : "pending")
                        : d.status(), d.kind(), nvl(d.fileName()));
    }

    private static List<InvoiceValidationView> validationViews(Invoice inv, Evaluation ev) {
        List<InvoiceValidationView> out = new ArrayList<>();
        for (int i = 0; i < ev.checks().size(); i++) {
            var k = ev.checks().get(i);
            out.add(new InvoiceValidationView(inv.id() + "-" + i, inv.id().toString(), k.name(), k.status(),
                    k.severity(), k.message(), nvl(k.suggestion())));
        }
        return out;
    }

    private static UUID uuid(String s, String what) {
        if (!has(s)) {
            return null;
        }
        try {
            return UUID.fromString(s.trim());
        } catch (IllegalArgumentException e) {
            throw DueException.invalid("Identificador de " + what + " inválido.");
        }
    }

    private static DueException notFound(String msg) {
        return new DueException("INV_NOT_FOUND", msg, 404);
    }

    private static DueException duplicate() {
        return new DueException("INV_DUPLICATE", "Já existe uma invoice com este número.", 409);
    }

    private static String str(UUID id) {
        return id == null ? null : id.toString();
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }
}
