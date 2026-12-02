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

import com.eip.modules.customs.application.PackViews.DocumentView;
import com.eip.modules.customs.application.PackViews.ItemCommand;
import com.eip.modules.customs.application.PackViews.MetricsView;
import com.eip.modules.customs.application.PackViews.Option;
import com.eip.modules.customs.application.PackViews.OptionsView;
import com.eip.modules.customs.application.PackViews.PackingListCommand;
import com.eip.modules.customs.application.PackViews.PackingListItemView;
import com.eip.modules.customs.application.PackViews.PackingListView;
import com.eip.modules.customs.application.PackViews.TimelineView;
import com.eip.modules.customs.application.PackViews.ValidationView;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.PackCodes;
import com.eip.modules.customs.domain.model.PackModel.Evaluation;
import com.eip.modules.customs.domain.model.PackModel.Filter;
import com.eip.modules.customs.domain.model.PackModel.Header;
import com.eip.modules.customs.domain.model.PackModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.Metrics;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.model.PackModel.Totals;
import com.eip.modules.customs.domain.model.PackStatus;
import com.eip.modules.customs.domain.model.PackValidator;
import com.eip.modules.customs.domain.port.out.PackPdfPort;
import com.eip.modules.customs.domain.port.out.PackPort;

import lombok.RequiredArgsConstructor;

/**
 * Casos de uso da Packing List (parte 1): cadastro, criacao a partir da invoice, itens, totais e discrepancia
 * recalculados e persistidos a cada alteracao, validacoes, transicoes, vinculo com embarque, PDF e relatorios.
 */
@Service
@RequiredArgsConstructor
public class PackService {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final PackPort port;
    private final PackPdfPort pdf;

    // ---------------------------------------------------------------- consulta

    public List<PackingListView> list(UUID org, Filter f) {
        return port.inTenant(org, () -> port.search(org, f).stream().map(PackService::toView).toList());
    }

    public MetricsView metrics(UUID org) {
        return port.inTenant(org, () -> {
            Metrics m = metricsOf(port.search(org, Filter.none()));
            return new MetricsView(m.totalPackingLists(), m.pendentesValidacao(), m.scoreCompletudeMedia(),
                    m.vinculadosEmbarques());
        });
    }

    static Metrics metricsOf(List<PackingList> rows) {
        long pending = rows.stream().filter(p -> p.status() == PackStatus.PENDENTE_VALIDACAO).count();
        long linked = rows.stream().filter(p -> p.embarqueId() != null).count();
        long sum = rows.stream().mapToLong(PackingList::completenessScore).sum();
        return new Metrics(rows.size(), pending, rows.isEmpty() ? 0 : Math.round((float) sum / rows.size()), linked);
    }

    public OptionsView options(UUID org) {
        return port.inTenant(org, () -> new OptionsView(
                Arrays.stream(PackStatus.values()).map(s -> new Option(s.name(), s.label())).toList(),
                PackCodes.PACKAGE_TYPES.entrySet().stream().map(e -> new Option(e.getKey(), e.getValue())).toList(),
                port.options(org).buyers()));
    }

    public PackingListView get(UUID org, UUID id) {
        return port.inTenant(org, () -> toView(require(org, id)));
    }

    public List<PackingListItemView> items(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.items(org, id).stream().map(i -> itemView(id, i)).toList();
        });
    }

    public List<ValidationView> validations(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            PackingList pl = require(org, id);
            return validationViews(pl, evaluation(org, pl));
        });
    }

    public List<TimelineView> timeline(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.events(org, id).stream().map(e -> new TimelineView(e.id().toString(), id.toString(),
                    e.event(), e.createdAt(), e.userName() == null ? "Sistema" : e.userName(),
                    e.details() == null ? "" : e.details())).toList();
        });
    }

    public List<DocumentView> documents(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.documents(org, id).stream().map(d -> new DocumentView(d.id().toString(), id.toString(),
                    nvl(d.documentType()).isEmpty() && "ARQUIVO".equals(d.kind()) ? "PACKING_LIST"
                            : nvl(d.documentType()),
                    nvl(d.documentNumber()), d.status() == null ? "pending" : d.status(), d.kind(),
                    nvl(d.fileName()))).toList();
        });
    }

    // ---------------------------------------------------------------- escrita

    public PackingListView create(UUID org, UUID userId, PackingListCommand cmd) {
        PackingListCommand c = cmd == null ? emptyCommand() : cmd;
        return port.inTenant(org, () -> {
            Header h = resolve(org, c, null);
            PackingList pl = insert(org, userId, h, PackStatus.RASCUNHO);
            port.addEvent(org, pl.id(), userId, "Packing list criada", "Packing list " + pl.number());
            recompute(org, pl.id());
            return toView(require(org, pl.id()));
        });
    }

    public PackingListView createFromInvoice(UUID org, UUID userId, UUID invoiceId) {
        return port.inTenant(org, () -> {
            var seed = port.invoiceSeed(org, invoiceId)
                    .orElseThrow(() -> new DueException("INVOICE_NOT_FOUND", "Invoice não encontrada.", 404));
            if (port.invoiceHasPackingList(org, invoiceId, null)) {
                throw duplicateInvoice();
            }
            Header s = seed.header();
            var defaults = port.defaultExporter(org);
            String exporter = has(s.exporterName()) ? s.exporterName() : defaults.map(d -> d.name()).orElse(null);
            String cnpj = has(s.exporterCnpj()) ? s.exporterCnpj() : defaults.map(d -> d.cnpj()).orElse(null);
            String country = s.buyerCountry() == null ? null : s.buyerCountry().trim().toUpperCase();
            if (country == null || !country.matches("[A-Z]{2}") || !port.countryExists(country)) {
                country = null;
            }
            Header h = new Header(null, invoiceId, exporter, cnpj, s.buyerId(), s.buyerName(), country,
                    s.portOrigin(), s.portDestination(), LocalDate.now(ZONE), null);
            PackingList pl = insert(org, userId, h, PackStatus.RASCUNHO);
            port.replaceItems(org, pl.id(), seed.items());
            port.addEvent(org, pl.id(), userId, "Packing list gerada da invoice",
                    "Pré-preenchida a partir da invoice " + seed.facts().number() + ".");
            recompute(org, pl.id());
            return toView(require(org, pl.id()));
        });
    }

    public PackingListView update(UUID org, UUID userId, UUID id, PackingListCommand cmd) {
        if (cmd == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        if (cmd.version() == null) {
            throw DueException.invalid("Informe a versão da packing list.");
        }
        return port.inTenant(org, () -> {
            PackingList current = requireEditable(org, id);
            Header h = resolve(org, cmd, id);
            boolean ok;
            try {
                ok = port.update(org, id, h, current.status().afterEdit(), cmd.version());
            } catch (DuplicateKeyException e) {
                throw duplicateNumber();
            }
            if (!ok) {
                throw DueException.conflict(
                        "A packing list foi alterada por outro usuário. Recarregue e tente novamente.");
            }
            port.addEvent(org, id, userId, "Packing list atualizada", "Dados da packing list editados.");
            recompute(org, id);
            return toView(require(org, id));
        });
    }

    public List<PackingListItemView> replaceItems(UUID org, UUID userId, UUID id, List<ItemCommand> cmds) {
        if (cmds == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        return port.inTenant(org, () -> {
            PackingList current = requireEditable(org, id);
            List<Item> items = new ArrayList<>();
            for (ItemCommand c : cmds) {
                items.add(resolveItem(org, c));
            }
            port.replaceItems(org, id, items);
            PackStatus next = current.status().afterEdit();
            if (next != current.status()) {
                port.setStatus(org, id, next);
            }
            port.addEvent(org, id, userId, "Itens atualizados", items.size() + " item(ns) na packing list.");
            recompute(org, id);
            return port.items(org, id).stream().map(i -> itemView(id, i)).toList();
        });
    }

    public PackingListView validate(UUID org, UUID userId, UUID id) {
        return port.inTenant(org, () -> {
            PackingList pl = require(org, id);
            Evaluation ev = evaluation(org, pl);
            String detail = "Score " + ev.score() + "%.";
            if (pl.status() == PackStatus.PENDENTE_VALIDACAO && !ev.criticalFail()) {
                port.setStatus(org, id, PackStatus.VALIDADO);
                detail += " Status alterado para Validado.";
            } else if (ev.criticalFail()) {
                detail += " Há falhas críticas.";
            }
            port.addEvent(org, id, userId, "Validação executada", detail);
            return toView(require(org, id));
        });
    }

    public PackingListView changeStatus(UUID org, UUID userId, UUID id, String status, String embarqueId,
            String observacao) {
        PackStatus to = PackStatus.parse(status);
        return port.inTenant(org, () -> {
            PackingList pl = require(org, id);
            if (!PackStatus.canTransition(pl.status(), to)) {
                throw DueException.unprocessable("PACK_INVALID_TRANSITION",
                        "Transição de " + pl.status().label() + " para " + to.label() + " não permitida.");
            }
            String extra = "";
            if (to == PackStatus.VALIDADO && evaluation(org, pl).criticalFail()) {
                throw DueException.unprocessable("PACK_VALIDATION_FAILED",
                        "A packing list possui falhas críticas e não pode ser validada.");
            }
            if (to == PackStatus.VINCULADO_EMBARQUE) {
                UUID emb = uuid(embarqueId, "embarque");
                if (emb == null) {
                    throw DueException.invalid("Informe o embarque para vincular a packing list.");
                }
                String ref = port.embarque(org, emb)
                        .orElseThrow(() -> DueException.invalid("Embarque não encontrado."));
                port.setEmbarque(org, id, emb);
                extra = " Embarque " + ref + ".";
                port.addEvent(org, id, userId, "Vinculada ao embarque", "Embarque " + ref + ".");
            }
            port.setStatus(org, id, to);
            port.addEvent(org, id, userId, "Status alterado para " + to.label(), "De " + pl.status().label()
                    + " para " + to.label() + "." + extra + (has(observacao) ? " " + observacao.trim() : ""));
            recompute(org, id);
            return toView(require(org, id));
        });
    }

    // ---------------------------------------------------------------- PDF / relatorios

    public byte[] pdf(UUID org, UUID id) {
        return port.inTenant(org, () -> pdf.packingListPdf(require(org, id), port.items(org, id)));
    }

    public byte[] reportPdf(UUID org, Filter f) {
        return port.inTenant(org, () -> {
            List<PackingList> rows = port.search(org, f);
            return pdf.reportPdf(rows, metricsOf(rows), describe(f));
        });
    }

    public byte[] reportCsv(UUID org, Filter f) {
        return port.inTenant(org, () -> PackCsv.render(port.search(org, f)));
    }

    static String describe(Filter f) {
        List<String> parts = new ArrayList<>();
        add(parts, "Status", f.status());
        add(parts, "Comprador", f.buyer());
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

    private PackingList insert(UUID org, UUID userId, Header h, PackStatus status) {
        try {
            return port.insert(org, userId, h, status);
        } catch (DuplicateKeyException e) {
            throw has(h.number()) ? duplicateNumber() : duplicateInvoice();
        }
    }

    PackingList require(UUID org, UUID id) {
        return port.find(org, id).orElseThrow(() -> notFound("Packing list não encontrada."));
    }

    PackingList requireEditable(UUID org, UUID id) {
        PackingList pl = require(org, id);
        if (!pl.status().editable()) {
            throw DueException.unprocessable("PACK_NOT_EDITABLE",
                    "Packing list " + pl.status().label().toLowerCase() + " não pode ser editada.");
        }
        return pl;
    }

    Evaluation evaluation(UUID org, PackingList pl) {
        InvoiceFacts facts = pl.invoiceId() == null ? null : port.invoiceFacts(org, pl.invoiceId()).orElse(null);
        return PackValidator.evaluate(pl, port.items(org, pl.id()), facts);
    }

    /** Recalcula totais, pesos da invoice, discrepancia e completude e persiste. */
    void recompute(UUID org, UUID id) {
        PackingList pl = require(org, id);
        List<Item> items = port.items(org, id);
        Totals t = PackValidator.totals(items);
        InvoiceFacts facts = pl.invoiceId() == null ? null : port.invoiceFacts(org, pl.invoiceId()).orElse(null);
        BigDecimal disc = facts == null ? BigDecimal.ZERO.setScale(2)
                : PackValidator.discrepancy(t.grossWeight(), facts.grossWeight());
        port.saveTotals(org, id, t, facts, disc, PackValidator.completeness(pl, items));
    }

    private Header resolve(UUID org, PackingListCommand cmd, UUID selfId) {
        UUID invoiceId = uuid(cmd.linkedInvoiceId(), "invoice");
        if (invoiceId != null) {
            port.invoiceFacts(org, invoiceId).orElseThrow(() -> DueException.invalid("Invoice não encontrada."));
            if (port.invoiceHasPackingList(org, invoiceId, selfId)) {
                throw duplicateInvoice();
            }
        }
        UUID buyerId = uuid(cmd.buyerId(), "comprador");
        String buyerName = trim(cmd.buyer());
        String country = has(cmd.buyerCountry()) ? cmd.buyerCountry().trim().toUpperCase() : null;
        if (buyerId != null) {
            var b = port.buyer(org, buyerId).orElseThrow(() -> DueException.invalid("Comprador não encontrado."));
            buyerName = b.name();
            if (country == null && has(b.country()) && b.country().trim().matches("(?i)[A-Z]{2}")) {
                country = b.country().trim().toUpperCase();
            }
        }
        if (country != null && (!country.matches("[A-Z]{2}") || !port.countryExists(country))) {
            throw DueException.invalid("País inválido. Use o código ISO2 de um país cadastrado.");
        }
        String exporter = trim(cmd.exporter());
        String cnpj = trim(cmd.exporterCnpj());
        if (exporter == null || cnpj == null) {
            var d = port.defaultExporter(org);
            if (exporter == null) {
                exporter = d.map(x -> x.name()).orElse(null);
            }
            if (cnpj == null) {
                cnpj = d.map(x -> x.cnpj()).orElse(null);
            }
        }
        return new Header(trim(cmd.packingListNumber()), invoiceId, exporter, cnpj, buyerId, buyerName, country,
                trim(cmd.portOrigin()), trim(cmd.portDestination()), cmd.issueDate(), trim(cmd.observations()));
    }

    private Item resolveItem(UUID org, ItemCommand c) {
        if (c == null) {
            throw DueException.invalid("Item inválido.");
        }
        UUID productId = uuid(c.productId(), "produto");
        String name = trim(c.productName());
        String description = trim(c.description());
        String ncm = trim(c.ncm());
        if (productId != null) {
            var p = port.product(org, productId).orElseThrow(() -> DueException.invalid("Produto não encontrado."));
            name = p.name();
            if (description == null) {
                description = trim(p.description());
            }
            if (ncm == null) {
                ncm = p.ncm();
            }
        }
        if (ncm != null) {
            ncm = ncm.replaceAll("\\D", "");
        }
        String type = has(c.packageType()) ? c.packageType().trim().toUpperCase() : null;
        if (type != null && !PackCodes.PACKAGE_TYPES.containsKey(type)) {
            throw DueException.invalid("Tipo de embalagem inválido: " + c.packageType());
        }
        int count = c.packageCount() == null ? 0 : c.packageCount();
        if (count < 0) {
            throw DueException.invalid("O número de volumes não pode ser negativo.");
        }
        String dimensions = trim(c.dimensions());
        return new Item(null, productId, name, description, ncm, nonNegative(c.quantity(), "quantidade"),
                trim(c.unit()), nonNegative(c.netWeight(), "peso líquido"), nonNegative(c.grossWeight(), "peso bruto"),
                type, count, dimensions, trim(c.marks()), PackValidator.volume(dimensions, count));
    }

    private static BigDecimal nonNegative(BigDecimal v, String what) {
        if (v == null) {
            return BigDecimal.ZERO;
        }
        if (v.signum() < 0) {
            throw DueException.invalid("O valor de " + what + " não pode ser negativo.");
        }
        return v.setScale(3, RoundingMode.HALF_UP);
    }

    private static PackingListCommand emptyCommand() {
        return new PackingListCommand(null, null, null, null, null, null, null, null, null, null, null, null);
    }

    static PackingListView toView(PackingList p) {
        return new PackingListView(p.id().toString(), p.number(), nvl(p.invoiceNumber()), str(p.invoiceId()),
                nvl(p.exporterName()), nvl(p.exporterCnpj()), str(p.buyerId()), nvl(p.buyerName()),
                nvl(p.buyerCountry()), nvl(p.portOrigin()), nvl(p.portDestination()), p.totalPackages(),
                p.totalGrossWeight(), p.totalNetWeight(), p.totalVolume(), p.status().name(), p.status().label(),
                p.completenessScore(), str(p.embarqueId()), nvl(p.embarqueNumber()), p.invoiceGrossWeight(),
                p.invoiceNetWeight(), p.weightDiscrepancyPercent(), p.issueDate(), p.createdAt(), p.updatedAt(),
                nvl(p.createdByName()), nvl(p.observations()), p.version());
    }

    private static PackingListItemView itemView(UUID plId, Item i) {
        return new PackingListItemView(str(i.id()), plId.toString(), str(i.productId()), nvl(i.productName()),
                nvl(i.description()), nvl(i.ncm()), i.quantity(), nvl(i.unit()), i.netWeightKg(), i.grossWeightKg(),
                nvl(i.packageType()), PackCodes.packageLabel(i.packageType()), i.packageCount(),
                nvl(i.dimensions()), nvl(i.marks()));
    }

    private static List<ValidationView> validationViews(PackingList pl, Evaluation ev) {
        List<ValidationView> out = new ArrayList<>();
        for (int i = 0; i < ev.checks().size(); i++) {
            var k = ev.checks().get(i);
            out.add(new ValidationView(pl.id() + "-" + i, pl.id().toString(), k.name(), k.status(), k.severity(),
                    k.message(), nvl(k.suggestion())));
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
        return new DueException("PACK_NOT_FOUND", msg, 404);
    }

    private static DueException duplicateNumber() {
        return new DueException("PACK_DUPLICATE", "Já existe uma packing list com este número.", 409);
    }

    private static DueException duplicateInvoice() {
        return new DueException("PACK_INVOICE_DUPLICATE", "Esta invoice já possui uma packing list ativa.", 409);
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
