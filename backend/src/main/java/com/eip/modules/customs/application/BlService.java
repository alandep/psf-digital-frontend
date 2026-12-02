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

import com.eip.modules.customs.application.BlViews.BillOfLadingView;
import com.eip.modules.customs.application.BlViews.BlCommand;
import com.eip.modules.customs.application.BlViews.DocumentView;
import com.eip.modules.customs.application.BlViews.MetricsView;
import com.eip.modules.customs.application.BlViews.Option;
import com.eip.modules.customs.application.BlViews.OptionsView;
import com.eip.modules.customs.application.BlViews.TimelineView;
import com.eip.modules.customs.application.BlViews.ValidationView;
import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Evaluation;
import com.eip.modules.customs.domain.model.BlModel.Filter;
import com.eip.modules.customs.domain.model.BlModel.Header;
import com.eip.modules.customs.domain.model.BlModel.InvoiceFacts;
import com.eip.modules.customs.domain.model.BlModel.Metrics;
import com.eip.modules.customs.domain.model.BlStatus;
import com.eip.modules.customs.domain.model.BlType;
import com.eip.modules.customs.domain.model.BlValidator;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.port.out.BlPdfPort;
import com.eip.modules.customs.domain.port.out.BlPort;

import lombok.RequiredArgsConstructor;

/**
 * Casos de uso do Bill of Lading (parte 1): cadastro, criacao a partir da invoice, validacoes com conferencia
 * cruzada, transicoes, PDF e relatorios. O score e persistido a cada alteracao.
 */
@Service
@RequiredArgsConstructor
public class BlService {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");

    private final BlPort port;
    private final BlPdfPort pdf;

    // ---------------------------------------------------------------- consulta

    public List<BillOfLadingView> list(UUID org, Filter f) {
        return port.inTenant(org, () -> port.search(org, f).stream().map(BlService::toView).toList());
    }

    public MetricsView metrics(UUID org) {
        return port.inTenant(org, () -> {
            Metrics m = metricsOf(port.search(org, Filter.none()));
            return new MetricsView(m.totalBLs(), m.emitidos(), m.pendentes(), m.surrendered());
        });
    }

    static Metrics metricsOf(List<BillOfLading> rows) {
        return new Metrics(rows.size(), count(rows, BlStatus.ISSUED), count(rows, BlStatus.DRAFT),
                count(rows, BlStatus.SURRENDERED));
    }

    private static long count(List<BillOfLading> rows, BlStatus s) {
        return rows.stream().filter(b -> b.status() == s).count();
    }

    public OptionsView options() {
        return new OptionsView(
                Arrays.stream(BlType.values()).map(t -> new Option(t.name(), t.label())).toList(),
                Arrays.stream(BlStatus.values()).map(s -> new Option(s.name(), s.label())).toList(),
                List.of(new Option("PREPAID", BlType.freightLabel("PREPAID")),
                        new Option("COLLECT", BlType.freightLabel("COLLECT"))));
    }

    public BillOfLadingView get(UUID org, UUID id) {
        return port.inTenant(org, () -> toView(require(org, id)));
    }

    public List<ValidationView> validations(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            BillOfLading b = require(org, id);
            Evaluation ev = evaluation(org, b);
            List<ValidationView> out = new ArrayList<>();
            for (int i = 0; i < ev.checks().size(); i++) {
                var k = ev.checks().get(i);
                out.add(new ValidationView(b.id() + "-" + i, b.id().toString(), k.name(), k.status(), k.severity(),
                        k.message(), nvl(k.suggestion())));
            }
            return out;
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
                    nvl(d.documentType()).isEmpty() && "ARQUIVO".equals(d.kind()) ? "BILL_OF_LADING"
                            : nvl(d.documentType()),
                    nvl(d.documentNumber()), d.status() == null ? "pending" : d.status(), d.kind(),
                    nvl(d.fileName()), d.mimeType(), d.sizeBytes())).toList();
        });
    }

    // ---------------------------------------------------------------- escrita

    public BillOfLadingView create(UUID org, UUID userId, BlCommand cmd) {
        BlCommand c = cmd == null ? emptyCommand() : cmd;
        return port.inTenant(org, () -> {
            BillOfLading bl = insert(org, userId, resolve(org, c), BlStatus.DRAFT);
            port.addEvent(org, bl.id(), userId, "BL criado", "Bill of Lading " + bl.number());
            recompute(org, bl.id());
            return toView(require(org, bl.id()));
        });
    }

    public BillOfLadingView createFromInvoice(UUID org, UUID userId, UUID invoiceId) {
        return port.inTenant(org, () -> {
            InvoiceFacts f = port.invoiceFacts(org, invoiceId)
                    .orElseThrow(() -> new DueException("INVOICE_NOT_FOUND", "Invoice não encontrada.", 404));
            String consignee = f.buyerId() == null ? trim(f.buyerName())
                    : port.customer(org, f.buyerId()).orElse(trim(f.buyerName()));
            UUID consigneeId = f.buyerId() != null && port.customer(org, f.buyerId()).isPresent() ? f.buyerId()
                    : null;
            BigDecimal gross = f.packingGrossWeight() == null ? BigDecimal.ZERO : f.packingGrossWeight();
            UUID exportId = f.exportId() != null && port.exportRef(org, f.exportId()).isPresent() ? f.exportId()
                    : null;
            UUID dueId = f.dueId() != null && port.dueRef(org, f.dueId()).isPresent() ? f.dueId() : null;
            Header h = new Header(null, BlType.OBL, port.defaultShipper(org).orElse(null), consigneeId, consignee,
                    null, null, null, null, null, null, trim(f.portOrigin()), trim(f.portDestination()), null,
                    List.of(), null, gross.setScale(3, RoundingMode.HALF_UP), BigDecimal.ZERO.setScale(3), null,
                    null, null, exportId, invoiceId, dueId, null, null);
            BillOfLading bl = insert(org, userId, h, BlStatus.DRAFT);
            port.addEvent(org, bl.id(), userId, "BL gerado da invoice",
                    "Pré-preenchido a partir da invoice " + f.number() + ".");
            recompute(org, bl.id());
            return toView(require(org, bl.id()));
        });
    }

    public BillOfLadingView update(UUID org, UUID userId, UUID id, BlCommand cmd) {
        if (cmd == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        if (cmd.version() == null) {
            throw DueException.invalid("Informe a versão do BL.");
        }
        return port.inTenant(org, () -> {
            BillOfLading current = require(org, id);
            if (!current.status().editable()) {
                throw DueException.unprocessable("BL_NOT_EDITABLE",
                        "BL " + current.status().label().toLowerCase() + " não pode ser editado.");
            }
            Header h = resolve(org, cmd);
            boolean ok;
            try {
                ok = port.update(org, id, h, cmd.version());
            } catch (DuplicateKeyException e) {
                throw duplicateNumber();
            }
            if (!ok) {
                throw DueException.conflict("O BL foi alterado por outro usuário. Recarregue e tente novamente.");
            }
            port.addEvent(org, id, userId, "BL atualizado", "Dados do BL editados.");
            recompute(org, id);
            return toView(require(org, id));
        });
    }

    public BillOfLadingView validate(UUID org, UUID userId, UUID id) {
        return port.inTenant(org, () -> {
            BillOfLading b = require(org, id);
            Evaluation ev = evaluation(org, b);
            port.saveScore(org, id, ev.score());
            port.addEvent(org, id, userId, "Validação executada", "Score " + ev.score() + "%."
                    + (ev.criticalFail() ? " Há falhas críticas." : ""));
            return toView(require(org, id));
        });
    }

    public BillOfLadingView changeStatus(UUID org, UUID userId, UUID id, String status, String observacao) {
        BlStatus to = BlStatus.parse(status);
        return port.inTenant(org, () -> {
            BillOfLading b = require(org, id);
            if (b.type() == BlType.SWB && to == BlStatus.SURRENDERED) {
                throw DueException.unprocessable("BL_INVALID_TRANSITION",
                        "Sea Waybill não pode ser surrendered.");
            }
            if (!BlStatus.canTransition(b.status(), to, b.type())) {
                throw DueException.unprocessable("BL_INVALID_TRANSITION",
                        "Transição de " + b.status().label() + " para " + to.label() + " não permitida.");
            }
            if (to == BlStatus.ISSUED) {
                List<String> missing = BlValidator.missingForIssue(b);
                if (!missing.isEmpty()) {
                    throw DueException.unprocessable("BL_INCOMPLETE",
                            "Para emitir, informe: " + String.join(", ", missing) + ".");
                }
            }
            port.setStatus(org, id, to);
            port.addEvent(org, id, userId, "Status alterado para " + to.label(), "De " + b.status().label()
                    + " para " + to.label() + "." + (has(observacao) ? " " + observacao.trim() : ""));
            recompute(org, id);
            return toView(require(org, id));
        });
    }

    // ---------------------------------------------------------------- PDF / relatorios

    public byte[] pdf(UUID org, UUID id) {
        return port.inTenant(org, () -> pdf.billOfLadingPdf(require(org, id)));
    }

    public byte[] reportPdf(UUID org, Filter f) {
        return port.inTenant(org, () -> {
            List<BillOfLading> rows = port.search(org, f);
            return pdf.reportPdf(rows, metricsOf(rows), describe(f));
        });
    }

    public byte[] reportCsv(UUID org, Filter f) {
        return port.inTenant(org, () -> BlCsv.render(port.search(org, f)));
    }

    static String describe(Filter f) {
        List<String> parts = new ArrayList<>();
        add(parts, "Tipo", f.type());
        add(parts, "Status", f.status());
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

    private BillOfLading insert(UUID org, UUID userId, Header h, BlStatus status) {
        try {
            return port.insert(org, userId, h, status);
        } catch (DuplicateKeyException e) {
            throw duplicateNumber();
        }
    }

    BillOfLading require(UUID org, UUID id) {
        return port.find(org, id).orElseThrow(() -> new DueException("BL_NOT_FOUND", "BL não encontrado.", 404));
    }

    Evaluation evaluation(UUID org, BillOfLading b) {
        InvoiceFacts facts = b.invoiceId() == null ? null : port.invoiceFacts(org, b.invoiceId()).orElse(null);
        return BlValidator.evaluate(b, facts, name -> port.portExists(org, name));
    }

    /** Recalcula e persiste o compliance_score. */
    void recompute(UUID org, UUID id) {
        BillOfLading b = require(org, id);
        port.saveScore(org, id, evaluation(org, b).score());
    }

    private Header resolve(UUID org, BlCommand cmd) {
        BlType type = BlType.parse(cmd.type());
        UUID consigneeId = uuid(cmd.consigneeId(), "consignee");
        String consignee = trim(cmd.consignee());
        if (consigneeId != null) {
            consignee = port.customer(org, consigneeId)
                    .orElseThrow(() -> DueException.invalid("Consignee não encontrado."));
        }
        UUID notifyId = uuid(cmd.notifyPartyId(), "notify party");
        String notify = trim(cmd.notifyParty());
        if (notifyId != null) {
            notify = port.customer(org, notifyId)
                    .orElseThrow(() -> DueException.invalid("Notify party não encontrado."));
        }
        UUID vesselId = uuid(cmd.vesselId(), "navio");
        String vessel = trim(cmd.vessel());
        if (vesselId != null) {
            vessel = port.vessel(org, vesselId).orElseThrow(() -> DueException.invalid("Navio não encontrado."));
        }
        UUID carrierId = uuid(cmd.carrierId(), "transportadora");
        if (carrierId != null) {
            port.carrier(org, carrierId).orElseThrow(() -> DueException.invalid("Transportadora não encontrada."));
        }
        UUID exportId = uuid(cmd.linkedExportId(), "exportação");
        if (exportId != null) {
            port.exportRef(org, exportId).orElseThrow(() -> DueException.invalid("Exportação não encontrada."));
        }
        UUID invoiceId = uuid(cmd.linkedInvoiceId(), "invoice");
        if (invoiceId != null) {
            port.invoiceFacts(org, invoiceId).orElseThrow(() -> DueException.invalid("Invoice não encontrada."));
        }
        UUID dueId = uuid(cmd.linkedDueId(), "DU-E");
        if (dueId != null) {
            port.dueRef(org, dueId).orElseThrow(() -> DueException.invalid("DU-E não encontrada."));
        }
        UUID embarqueId = uuid(cmd.linkedEmbarqueId(), "embarque");
        if (embarqueId != null) {
            port.embarqueRef(org, embarqueId).orElseThrow(() -> DueException.invalid("Embarque não encontrado."));
        }
        String terms = has(cmd.freightTerms()) ? cmd.freightTerms().trim().toUpperCase() : null;
        if (terms != null && !terms.equals("PREPAID") && !terms.equals("COLLECT")) {
            throw DueException.invalid("Termos de frete inválidos. Use PREPAID ou COLLECT.");
        }
        String shipper = trim(cmd.shipper());
        if (shipper == null) {
            shipper = port.defaultShipper(org).orElse(null);
        }
        List<String> containers = new ArrayList<>();
        if (cmd.containers() != null) {
            for (String s : cmd.containers()) {
                String n = BlValidator.normalizeContainer(s);
                if (!n.isEmpty()) {
                    containers.add(n);
                }
            }
        }
        return new Header(trim(cmd.blNumber()), type, shipper, consigneeId, consignee, notifyId, notify, vesselId,
                vessel, trim(cmd.voyage()), carrierId, trim(cmd.portLoading()), trim(cmd.portDischarge()),
                trim(cmd.placeDelivery()), containers, trim(cmd.description()),
                nonNegative(cmd.grossWeight(), "peso bruto"), nonNegative(cmd.measurement(), "medição"), terms,
                cmd.issueDate(), cmd.shippedOnBoard(), exportId, invoiceId, dueId, embarqueId,
                trim(cmd.observations()));
    }

    private static BigDecimal nonNegative(BigDecimal v, String what) {
        if (v == null) {
            return BigDecimal.ZERO.setScale(3);
        }
        if (v.signum() < 0) {
            throw DueException.invalid("O valor de " + what + " não pode ser negativo.");
        }
        return v.setScale(3, RoundingMode.HALF_UP);
    }

    private static BlCommand emptyCommand() {
        return new BlCommand(null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    static BillOfLadingView toView(BillOfLading b) {
        return new BillOfLadingView(b.id().toString(), b.number(), b.type().name(), b.type().label(),
                nvl(b.shipper()), str(b.consigneeId()), nvl(b.consignee()), str(b.notifyPartyId()),
                nvl(b.notifyParty()), str(b.vesselId()), nvl(b.vessel()), nvl(b.voyage()), str(b.carrierId()),
                nvl(b.portLoading()), nvl(b.portDischarge()), nvl(b.placeDelivery()), b.containers(),
                nvl(b.description()), b.grossWeight(), b.measurement(), nvl(b.freightTerms()), b.status().name(),
                b.status().label(), b.issueDate(), b.shippedOnBoard(), nvlId(b.exportId()), nvl(b.exportNumber()),
                nvlId(b.invoiceId()), nvl(b.invoiceNumber()), nvlId(b.dueId()), nvl(b.dueNumber()),
                nvlId(b.embarqueId()),
                b.complianceScore(), b.createdAt(), b.updatedAt(), nvl(b.createdByName()), nvl(b.observations()),
                b.version());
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

    private static DueException duplicateNumber() {
        return new DueException("BL_DUPLICATE", "Já existe um BL com este número.", 409);
    }

    private static String str(UUID id) {
        return id == null ? null : id.toString();
    }

    private static String nvlId(UUID id) {
        return id == null ? "" : id.toString();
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

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }
}
