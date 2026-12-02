package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.customs.application.ReViews.ItemCommand;
import com.eip.modules.customs.application.ReViews.ReCommand;
import com.eip.modules.customs.application.ReViews.ReDivergenceView;
import com.eip.modules.customs.application.ReViews.ReDocumentView;
import com.eip.modules.customs.application.ReViews.ReMetricsView;
import com.eip.modules.customs.application.ReViews.ReOptionsView;
import com.eip.modules.customs.application.ReViews.ReProductView;
import com.eip.modules.customs.application.ReViews.ReTimelineView;
import com.eip.modules.customs.application.ReViews.ReView;
import com.eip.modules.customs.application.ReViews.StatusOption;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.model.ReModel.Evaluation;
import com.eip.modules.customs.domain.model.ReModel.Filter;
import com.eip.modules.customs.domain.model.ReModel.Header;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.eip.modules.customs.domain.model.ReModel.Re;
import com.eip.modules.customs.domain.model.ReStatus;
import com.eip.modules.customs.domain.model.ReValidator;
import com.eip.modules.customs.domain.port.out.RePdfPort;
import com.eip.modules.customs.domain.port.out.RePort;

import lombok.RequiredArgsConstructor;

/**
 * Casos de uso do RE legado (parte 1): consulta, cadastro manual, edicao com controle de versao,
 * conferencia deterministica com os cadastros, arquivamento e PDFs. Cada operacao roda numa transacao
 * com o tenant fixado (RLS).
 */
@Service
@RequiredArgsConstructor
public class ReService {

    private final RePort port;
    private final RePdfPort pdf;

    // ---------------------------------------------------------------- consulta

    public List<ReView> list(UUID org, Filter filter) {
        return port.inTenant(org, () -> port.search(org, filter).stream().map(ReService::toView).toList());
    }

    public ReMetricsView metrics(UUID org) {
        return port.inTenant(org, () -> {
            var m = port.metrics(org);
            return new ReMetricsView(m.total(), m.imported(), m.converted(), m.pending(), m.divergent(),
                    m.avgMigrationScore());
        });
    }

    public ReOptionsView options(UUID org) {
        return port.inTenant(org, () -> {
            var o = port.options(org);
            List<StatusOption> st = Arrays.stream(ReStatus.values())
                    .map(s -> new StatusOption(s.name(), s.label())).toList();
            return new ReOptionsView(o.exporters(), o.countries(), o.products(), st);
        });
    }

    public ReView get(UUID org, UUID id) {
        return port.inTenant(org, () -> toView(require(org, id)));
    }

    public List<ReProductView> items(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.items(org, id).stream().map(i -> productView(id, i)).toList();
        });
    }

    public List<ReDocumentView> documents(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.documents(org, id).stream().map(d -> new ReDocumentView(d.id(), id, d.docType(),
                    d.docNumber(), d.status(), d.issueDate())).toList();
        });
    }

    public List<ReDivergenceView> divergences(UUID org, UUID id) {
        return port.inTenant(org, () -> divergenceViews(id, evaluate(org, require(org, id))));
    }

    public List<ReTimelineView> timeline(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.events(org, id).stream().map(e -> new ReTimelineView(e.id().toString(), e.event(),
                    e.createdAt(), e.userName() == null ? "Sistema" : e.userName(),
                    e.details() == null ? "" : e.details())).toList();
        });
    }

    // ---------------------------------------------------------------- escrita

    public ReView create(UUID org, UUID userId, ReCommand cmd) {
        if (cmd == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        Header h = header(cmd);
        List<Item> items = toItems(cmd.itens());
        return port.inTenant(org, () -> {
            Re re;
            try {
                re = port.insertManual(org, userId, h);
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw new DueException("RE_DUPLICATE", "Já existe um RE com este número.", 409);
            }
            if (!items.isEmpty()) {
                port.replaceItems(org, re.id(), items);
            }
            port.addEvent(org, re.id(), userId, "RE cadastrado", "Cadastro manual do RE " + re.reNumber());
            return toView(require(org, re.id()));
        });
    }

    public ReView update(UUID org, UUID userId, UUID id, ReCommand cmd) {
        if (cmd == null || cmd.version() == null) {
            throw DueException.invalid("Informe a versão (version) do registro.");
        }
        Header h = header(cmd);
        List<Item> items = cmd.itens() == null ? null : toItems(cmd.itens());
        return port.inTenant(org, () -> {
            Re cur = require(org, id);
            if (cur.status().locked()) {
                throw DueException.unprocessable("RE_LOCKED", "RE " + cur.status().label().toLowerCase()
                        + " não pode ser editado.");
            }
            ReStatus next = cur.status() == ReStatus.VALIDADO || cur.status() == ReStatus.DIVERGENTE
                    ? ReStatus.PENDENTE : cur.status();
            boolean ok;
            try {
                ok = port.update(org, id, h, next, cmd.version());
            } catch (org.springframework.dao.DuplicateKeyException e) {
                throw new DueException("RE_DUPLICATE", "Já existe um RE com este número.", 409);
            }
            if (!ok) {
                throw DueException.conflict("O RE foi alterado por outro usuário. Recarregue e tente novamente.");
            }
            if (items != null) {
                port.replaceItems(org, id, items);
            }
            port.addEvent(org, id, userId, "RE editado", next != cur.status()
                    ? "Dados alterados; nova validação necessária." : "Dados alterados.");
            return toView(require(org, id));
        });
    }

    public ReView validate(UUID org, UUID userId, UUID id) {
        return port.inTenant(org, () -> {
            Re re = require(org, id);
            if (re.status().locked()) {
                throw DueException.unprocessable("RE_LOCKED", "RE " + re.status().label().toLowerCase()
                        + " não pode ser validado.");
            }
            Evaluation ev = evaluate(org, re);
            port.saveEvaluation(org, id, ev.status(), ev.migrationScore(), ev.consistencyScore());
            port.addEvent(org, id, userId, "RE validado", ev.status().label() + ": " + ev.divergences().size()
                    + " divergência(s). Migração " + ev.migrationScore() + "%, consistência "
                    + ev.consistencyScore() + "%.");
            return toView(require(org, id));
        });
    }

    public ReView archive(UUID org, UUID userId, UUID id) {
        return port.inTenant(org, () -> {
            Re re = require(org, id);
            if (re.status().locked()) {
                throw DueException.unprocessable("RE_LOCKED", "RE " + re.status().label().toLowerCase()
                        + " não pode ser arquivado.");
            }
            port.setStatus(org, id, ReStatus.ARQUIVADO);
            port.addEvent(org, id, userId, "RE arquivado", "Arquivado pelo usuário.");
            return toView(require(org, id));
        });
    }

    // ---------------------------------------------------------------- PDFs

    public byte[] pdf(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Re re = require(org, id);
            return pdf.mirror(re, port.items(org, id), port.documents(org, id), evaluate(org, re).divergences());
        });
    }

    public byte[] reportPdf(UUID org, Filter filter) {
        return port.inTenant(org, () -> pdf.report(port.search(org, filter), port.metrics(org), describe(filter),
                port.organizationName(org)));
    }

    // ---------------------------------------------------------------- internos

    Re require(UUID org, UUID id) {
        return port.find(org, id).orElseThrow(() -> new DueException("RE_NOT_FOUND", "RE não encontrado.", 404));
    }

    Evaluation evaluate(UUID org, Re re) {
        List<Item> items = port.items(org, re.id());
        return ReValidator.evaluate(re, items, port.documents(org, re.id()), port.referenceData(org, re, items));
    }

    private static Header header(ReCommand c) {
        if (blank(c.exporterName()) || blank(c.exporterCnpj()) || blank(c.clientName())) {
            throw DueException.invalid("Informe exportador, CNPJ do exportador e cliente.");
        }
        if (c.totalValue() != null && c.totalValue().signum() < 0) {
            throw DueException.invalid("O valor total não pode ser negativo.");
        }
        return new Header(trim(c.reNumber()), c.exporterName().trim(), c.exporterCnpj().trim(),
                c.clientName().trim(), trim(c.destinationCountry()), trim(c.incoterm()), trim(c.portOrigin()),
                trim(c.transportMode()), trim(c.operationNature()), blank(c.currency()) ? "USD" : c.currency().trim(),
                c.totalValue() == null ? BigDecimal.ZERO : c.totalValue(), c.originalDate());
    }

    private static List<Item> toItems(List<ItemCommand> cmds) {
        if (cmds == null) {
            return List.of();
        }
        return cmds.stream().map(i -> {
            if (i.quantity() != null && i.quantity().signum() < 0 || i.value() != null && i.value().signum() < 0
                    || i.netWeightKg() != null && i.netWeightKg().signum() < 0
                    || i.grossWeightKg() != null && i.grossWeightKg().signum() < 0) {
                throw DueException.invalid("Quantidade, valor e pesos dos itens não podem ser negativos.");
            }
            return new Item(null, trim(i.productName()), trim(i.ncm()), i.quantity(), trim(i.unit()), i.value(),
                    i.netWeightKg(), i.grossWeightKg(), trim(i.lot()));
        }).toList();
    }

    private static List<ReDivergenceView> divergenceViews(UUID id, Evaluation ev) {
        return ev.divergences().stream().map(d -> new ReDivergenceView(
                UUID.nameUUIDFromBytes((id + "|" + d.field() + "|" + d.suggestion()).getBytes(
                        java.nio.charset.StandardCharsets.UTF_8)).toString(), id, d.field(), d.reValue(),
                d.currentValue(), d.severity(), d.suggestion(), d.aiConfidence())).toList();
    }

    private static ReProductView productView(UUID reId, Item i) {
        return new ReProductView(i.id(), reId, i.productName(), i.ncm(), i.quantity(), i.unit(), i.value(),
                i.netWeightKg(), i.grossWeightKg(), i.lot());
    }

    static ReView toView(Re r) {
        return new ReView(r.id(), r.reNumber(), r.status().name(), r.status().label(), r.exporterName(),
                r.exporterCnpj(), r.clientName(), r.destinationCountry(), r.productName(), r.incoterm(),
                r.portOrigin(), r.transportMode(), r.operationNature(), r.currency(), r.totalValue(),
                r.originalSource(), r.originalDate(), r.migrationScore(), r.consistencyScore(), r.linkedDueId(),
                r.linkedDueNumber(), r.linkedExportId(), r.createdBy(), r.createdAt(), r.importedAt(), r.updatedAt(),
                r.version());
    }

    private static String describe(Filter f) {
        List<String> parts = new java.util.ArrayList<>();
        add(parts, "Status", f.status());
        add(parts, "Exportador", f.exporter());
        add(parts, "País", f.country());
        add(parts, "Produto", f.product());
        add(parts, "Vínculo DU-E", f.linkDue());
        add(parts, "Busca", f.q());
        if (f.from() != null) {
            parts.add("De " + f.from());
        }
        if (f.to() != null) {
            parts.add("Até " + f.to());
        }
        return parts.isEmpty() ? "Sem filtros" : String.join(", ", parts);
    }

    private static void add(List<String> parts, String label, String v) {
        if (!blank(v)) {
            parts.add(label + ": " + v);
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
