package com.eip.modules.customs.application;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.eip.modules.customs.application.CertViews.CertCommand;
import com.eip.modules.customs.application.CertViews.CertMetricsView;
import com.eip.modules.customs.application.CertViews.CertOptionsView;
import com.eip.modules.customs.application.CertViews.CertRelatedDocView;
import com.eip.modules.customs.application.CertViews.CertTimelineView;
import com.eip.modules.customs.application.CertViews.CertValidationView;
import com.eip.modules.customs.application.CertViews.CertView;
import com.eip.modules.customs.application.CertViews.CountryRequirementView;
import com.eip.modules.customs.application.CertViews.Option;
import com.eip.modules.customs.application.CertViews.RelatedDocCommand;
import com.eip.modules.customs.application.CertViews.RequirementCommand;
import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Evaluation;
import com.eip.modules.customs.domain.model.CertModel.Filter;
import com.eip.modules.customs.domain.model.CertModel.Header;
import com.eip.modules.customs.domain.model.CertModel.Metrics;
import com.eip.modules.customs.domain.model.CertModel.Requirement;
import com.eip.modules.customs.domain.model.CertStatus;
import com.eip.modules.customs.domain.model.CertTipo;
import com.eip.modules.customs.domain.model.CertValidator;
import com.eip.modules.customs.domain.model.DueException;
import com.eip.modules.customs.domain.port.out.CertPdfPort;
import com.eip.modules.customs.domain.port.out.CertPort;

import lombok.RequiredArgsConstructor;

/**
 * Casos de uso dos certificados de exportacao (parte 1): cadastro com resolucao pelos cadastros, validacao
 * deterministica, transicoes de status, renovacao, exigencias, documentos relacionados e PDFs.
 */
@Service
@RequiredArgsConstructor
public class CertService {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final Set<String> LEVELS = Set.of("OBRIGATORIO", "RECOMENDADO", "OPCIONAL");

    private final CertPort port;
    private final CertPdfPort pdf;

    static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    // ---------------------------------------------------------------- consulta

    public List<CertView> list(UUID org, Filter f) {
        return port.inTenant(org, () -> filtered(org, f).stream().map(c -> toView(c, today())).toList());
    }

    private List<Cert> filtered(UUID org, Filter f) {
        LocalDate today = today();
        List<Cert> all = port.search(org, f);
        if (f.status() == null || f.status().isBlank()) {
            return all;
        }
        CertStatus wanted = CertStatus.parse(f.status());
        return all.stream().filter(c -> c.effectiveStatus(today) == wanted).toList();
    }

    public CertMetricsView metrics(UUID org) {
        return port.inTenant(org, () -> {
            var m = metricsOf(port.search(org, Filter.none()), today());
            return new CertMetricsView(m.total(), m.valid(), m.expired(), m.pending(), m.expiringSoon(),
                    m.avgComplianceScore());
        });
    }

    static Metrics metricsOf(List<Cert> rows, LocalDate today) {
        long valid = 0;
        long expired = 0;
        long pending = 0;
        long soon = 0;
        long scoreSum = 0;
        long scored = 0;
        for (Cert c : rows) {
            CertStatus s = c.effectiveStatus(today);
            switch (s) {
                case VALIDO, VINCULADO -> valid++;
                case VENCIDO -> expired++;
                case SOLICITADO, PENDENTE -> pending++;
                default -> {
                }
            }
            if (c.status().expirable() && s != CertStatus.VENCIDO && c.expiryDate() != null
                    && java.time.temporal.ChronoUnit.DAYS.between(today, c.expiryDate()) <= CertValidator.EXPIRING_DAYS) {
                soon++;
            }
            if (c.complianceScore() != null) {
                scoreSum += c.complianceScore();
                scored++;
            }
        }
        return new Metrics(rows.size(), valid, expired, pending, soon, scored == 0 ? 0 : Math.round((float) scoreSum / scored));
    }

    public CertOptionsView options(UUID org) {
        return port.inTenant(org, () -> {
            var o = port.options(org);
            return new CertOptionsView(
                    Arrays.stream(CertTipo.values()).map(t -> new Option(t.name(), t.label())).toList(),
                    Arrays.stream(CertStatus.values()).map(s -> new Option(s.name(), s.label())).toList(),
                    CertTipo.Authorities.ALL.stream().map(a -> new Option(a, a)).toList(), o.countries(),
                    o.products());
        });
    }

    public CertView get(UUID org, UUID id) {
        return port.inTenant(org, () -> toView(require(org, id), today()));
    }

    public List<CertValidationView> validations(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Cert c = require(org, id);
            return validationViews(c, evaluation(org, c));
        });
    }

    public List<CertTimelineView> timeline(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.events(org, id).stream().map(e -> new CertTimelineView(e.id().toString(), id.toString(),
                    e.event(), e.createdAt(), e.userName() == null ? "Sistema" : e.userName(), e.origin(),
                    e.details() == null ? "" : e.details())).toList();
        });
    }

    public List<CertRelatedDocView> documents(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            require(org, id);
            return port.documents(org, id).stream().map(d -> new CertRelatedDocView(d.id().toString(),
                    id.toString(), nvl(d.documentType(), "ARQUIVO".equals(d.kind()) ? "CERTIFICADO" : ""),
                    nvl(d.documentNumber(), ""), nvl(d.entity(), ""), d.kind(), nvl(d.fileName(), ""))).toList();
        });
    }

    public List<CountryRequirementView> applicableRequirements(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Cert c = require(org, id);
            Set<CertTipo> covered = port.coveredTipos(org, c.exportId(), c.dueId(), today());
            return port.applicableRequirements(org, c.destinationCountry(), c.ncm()).stream()
                    .map(r -> requirementView(r, c.productName(), covered.contains(r.tipo()))).toList();
        });
    }

    // ---------------------------------------------------------------- escrita

    public CertView create(UUID org, UUID userId, CertCommand cmd) {
        if (cmd == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        return port.inTenant(org, () -> {
            Header h = resolve(org, cmd);
            Cert c;
            try {
                c = port.insert(org, userId, h, CertStatus.SOLICITADO, null);
            } catch (DuplicateKeyException e) {
                throw duplicate();
            }
            port.addEvent(org, c.id(), userId, "Certificado cadastrado", "Certificado " + c.certificateNumber());
            refreshEvaluation(org, c);
            return toView(require(org, c.id()), today());
        });
    }

    public CertView update(UUID org, UUID userId, UUID id, CertCommand cmd) {
        if (cmd == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        if (cmd.version() == null) {
            throw DueException.invalid("Informe a versão do certificado.");
        }
        return port.inTenant(org, () -> {
            Cert current = require(org, id);
            if (current.status() == CertStatus.ARQUIVADO) {
                throw DueException.conflict("Certificado arquivado não pode ser editado.");
            }
            Header h = resolve(org, cmd);
            boolean ok;
            try {
                ok = port.update(org, id, h, cmd.version());
            } catch (DuplicateKeyException e) {
                throw duplicate();
            }
            if (!ok) {
                throw DueException.conflict("O certificado foi alterado por outro usuário. Recarregue e tente novamente.");
            }
            port.addEvent(org, id, userId, "Certificado atualizado", "Dados do certificado editados.");
            refreshEvaluation(org, require(org, id));
            return toView(require(org, id), today());
        });
    }

    public CertView validate(UUID org, UUID userId, UUID id) {
        return port.inTenant(org, () -> {
            Cert c = require(org, id);
            Evaluation ev = refreshEvaluation(org, c);
            port.addEvent(org, id, userId, "Validação executada",
                    "Score " + ev.score() + "%, risco de rejeição " + ev.risk() + ".");
            return toView(require(org, id), today());
        });
    }

    public CertView changeStatus(UUID org, UUID userId, UUID id, String status, String observacao) {
        CertStatus to = CertStatus.parse(status);
        return port.inTenant(org, () -> {
            Cert c = require(org, id);
            if (!CertStatus.canTransition(c.status(), to)) {
                throw DueException.unprocessable("CERT_INVALID_TRANSITION",
                        "Transição de " + c.status().label() + " para " + to.label() + " não permitida.");
            }
            if (to == CertStatus.EMITIDO && (isBlank(c.certificateNumber()) || c.issueDate() == null
                    || c.expiryDate() == null)) {
                throw DueException.unprocessable("CERT_MISSING_DATA",
                        "Para emitir, informe número, data de emissão e validade.");
            }
            port.setStatus(org, id, to);
            port.addEvent(org, id, userId, "Status alterado para " + to.label(),
                    "De " + c.status().label() + " para " + to.label()
                            + (isBlank(observacao) ? "" : ". " + observacao.trim()));
            refreshEvaluation(org, require(org, id));
            return toView(require(org, id), today());
        });
    }

    public CertView renew(UUID org, UUID userId, UUID id) {
        return port.inTenant(org, () -> {
            Cert c = require(org, id);
            if (c.status() == CertStatus.ARQUIVADO || !CertValidator.renewable(c, today())) {
                throw DueException.unprocessable("CERT_NOT_RENEWABLE",
                        "Somente certificados vencidos ou que vencem em até 30 dias podem ser renovados.");
            }
            Header h = new Header(c.tipo(), null, c.productId(), c.productName(), c.ncm(), c.destinationCountry(),
                    c.exporterName(), c.importerId(), c.importerName(), c.issuingAuthority(), null, null,
                    c.exportId(), c.dueId(), c.lotNumber(), c.notes());
            Cert n = port.insert(org, userId, h, CertStatus.SOLICITADO, c.id());
            port.addEvent(org, n.id(), userId, "Renovação solicitada",
                    "Renovação do certificado " + c.certificateNumber() + ". Defina a nova validade.");
            port.addEvent(org, c.id(), userId, "Renovação solicitada",
                    "Novo certificado " + n.certificateNumber() + " criado.");
            refreshEvaluation(org, n);
            return toView(require(org, n.id()), today());
        });
    }

    public CertRelatedDocView addDocument(UUID org, UUID userId, UUID id, RelatedDocCommand cmd) {
        if (cmd == null || isBlank(cmd.documentType())) {
            throw DueException.invalid("Informe o tipo do documento.");
        }
        return port.inTenant(org, () -> {
            require(org, id);
            var d = port.addRelatedDocument(org, id, cmd.documentType().trim(), trim(cmd.documentNumber()),
                    trim(cmd.entity()));
            port.addEvent(org, id, userId, "Documento vinculado", cmd.documentType().trim()
                    + (isBlank(cmd.documentNumber()) ? "" : " " + cmd.documentNumber().trim()));
            return new CertRelatedDocView(d.id().toString(), id.toString(), nvl(d.documentType(), ""),
                    nvl(d.documentNumber(), ""), nvl(d.entity(), ""), d.kind(), "");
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

    // ---------------------------------------------------------------- exigencias

    public List<CountryRequirementView> requirements(UUID org) {
        return port.inTenant(org, () -> port.requirements(org).stream()
                .map(r -> requirementView(r, "", false)).toList());
    }

    public CountryRequirementView createRequirement(UUID org, RequirementCommand cmd) {
        Requirement r = requirementOf(cmd);
        return port.inTenant(org, () -> requirementView(port.insertRequirement(org, r), "", false));
    }

    public CountryRequirementView updateRequirement(UUID org, UUID id, RequirementCommand cmd) {
        Requirement r = requirementOf(cmd);
        return port.inTenant(org, () -> {
            ownRequirement(org, id);
            port.updateRequirement(org, id, r);
            return requirementView(port.findRequirement(org, id).orElseThrow(), "", false);
        });
    }

    public void deleteRequirement(UUID org, UUID id) {
        port.inTenant(org, () -> {
            ownRequirement(org, id);
            port.deleteRequirement(org, id);
            return null;
        });
    }

    private void ownRequirement(UUID org, UUID id) {
        Requirement existing = port.findRequirement(org, id).orElseThrow(() -> notFound("Exigência não encontrada."));
        if (existing.global()) {
            throw new DueException("CERT_REQUIREMENT_READONLY", "Exigências globais são somente leitura.", 403);
        }
    }

    static Requirement requirementOf(RequirementCommand cmd) {
        if (cmd == null) {
            throw DueException.invalid("Corpo da requisição ausente.");
        }
        String country = isBlank(cmd.country()) ? "" : cmd.country().trim().toUpperCase();
        if (!country.equals("*") && !country.matches("[A-Z]{2}")) {
            throw DueException.invalid("País deve ser ISO2 (ex.: US) ou *.");
        }
        String ncm = isBlank(cmd.ncmPrefix()) ? "" : cmd.ncmPrefix().trim();
        if (!ncm.equals("*") && !ncm.matches("\\d{2,8}")) {
            throw DueException.invalid("Prefixo de NCM deve ter de 2 a 8 dígitos ou *.");
        }
        String level = isBlank(cmd.level()) ? "" : cmd.level().trim().toUpperCase();
        if (!LEVELS.contains(level)) {
            throw DueException.invalid("Nível deve ser OBRIGATORIO, RECOMENDADO ou OPCIONAL.");
        }
        return new Requirement(null, null, country, ncm, CertTipo.parse(cmd.tipo()), level,
                trim(cmd.issuingAuthority()), cmd.estimatedProcessingDays(), cmd.validityMonths(),
                trim(cmd.notes()), trim(cmd.source()));
    }

    // ---------------------------------------------------------------- PDFs

    public byte[] pdf(UUID org, UUID id) {
        return port.inTenant(org, () -> {
            Cert c = require(org, id);
            return pdf.detail(c, c.effectiveStatus(today()).label(), evaluation(org, c).checks(),
                    port.documents(org, id));
        });
    }

    public byte[] reportPdf(UUID org, Filter f) {
        return port.inTenant(org, () -> {
            List<Cert> rows = filtered(org, f);
            return pdf.report(rows, metricsOf(rows, today()), describe(f));
        });
    }

    private static String describe(Filter f) {
        List<String> parts = new ArrayList<>();
        add(parts, "Tipo", f.tipo());
        add(parts, "Status", f.status());
        add(parts, "País", f.country());
        add(parts, "Produto", f.product());
        add(parts, "Órgão", f.authority());
        if (f.expiryFrom() != null) {
            parts.add("Validade a partir de " + f.expiryFrom());
        }
        if (f.expiryTo() != null) {
            parts.add("Validade até " + f.expiryTo());
        }
        add(parts, "Busca", f.q());
        return parts.isEmpty() ? "Sem filtros" : String.join(" | ", parts);
    }

    private static void add(List<String> parts, String label, String value) {
        if (!isBlank(value)) {
            parts.add(label + ": " + value.trim());
        }
    }

    // ---------------------------------------------------------------- internos

    private Cert require(UUID org, UUID id) {
        return port.find(org, id).orElseThrow(() -> notFound("Certificado não encontrado."));
    }

    private Evaluation evaluation(UUID org, Cert c) {
        LocalDate today = today();
        return CertValidator.evaluate(c, port.reference(org, c, today), today);
    }

    private Evaluation refreshEvaluation(UUID org, Cert c) {
        Evaluation ev = evaluation(org, c);
        port.saveEvaluation(org, c.id(), ev.score(), ev.risk());
        return ev;
    }

    /** Resolve nomes, NCM, importador, exportador, exportacao e DU-E pelos cadastros (ids tem precedencia). */
    private Header resolve(UUID org, CertCommand cmd) {
        CertTipo tipo = CertTipo.parse(cmd.tipo());
        UUID productId = uuid(cmd.productId(), "produto");
        String productName = trim(cmd.productName());
        String ncm = trim(cmd.ncm());
        if (productId != null) {
            var p = port.product(org, productId).orElseThrow(() -> DueException.invalid("Produto não encontrado."));
            productName = p.name();
            ncm = p.ncm();
        }
        UUID importerId = uuid(cmd.importerId(), "importador");
        String importerName = trim(cmd.importerName());
        if (importerId != null) {
            importerName = port.customerName(org, importerId)
                    .orElseThrow(() -> DueException.invalid("Importador não encontrado."));
        }
        String country = null;
        if (!isBlank(cmd.destinationCountry())) {
            country = cmd.destinationCountry().trim().toUpperCase();
            if (!country.matches("[A-Z]{2}") || !port.countryExists(country)) {
                throw DueException.invalid("País de destino inválido. Use o código ISO2 de um país cadastrado.");
            }
        }
        UUID exportId = uuid(cmd.exportId(), "exportação");
        String exporter = null;
        if (exportId != null) {
            exporter = port.export(org, exportId).orElseThrow(() -> DueException.invalid("Exportação não encontrada."))
                    .legalEntityName();
        }
        UUID dueId = uuid(cmd.dueId(), "DU-E");
        if (dueId != null) {
            port.dueNumber(org, dueId).orElseThrow(() -> DueException.invalid("DU-E não encontrada."));
        }
        if (isBlank(exporter)) {
            exporter = port.defaultExporterName(org).orElse(trim(cmd.exporterName()));
        }
        return new Header(tipo, trim(cmd.certificateNumber()), productId, productName, ncm, country, exporter,
                importerId, importerName, trim(cmd.issuingAuthority()), cmd.issueDate(), cmd.expiryDate(), exportId,
                dueId, trim(cmd.lotNumber()), trim(cmd.notes()));
    }

    static CertView toView(Cert c, LocalDate today) {
        CertStatus eff = c.effectiveStatus(today);
        return new CertView(c.id().toString(), c.certificateNumber(), c.tipo().name(), c.tipo().label(), eff.name(),
                eff.label(), str(c.productId()), nvl(c.productName(), ""), nvl(c.ncm(), ""),
                nvl(c.destinationCountry(), ""), nvl(c.exporterName(), ""), str(c.importerId()),
                nvl(c.importerName(), ""), nvl(c.issuingAuthority(), ""), c.issueDate(), c.expiryDate(),
                str(c.exportId()), str(c.dueId()), nvl(c.exportReference(), ""), nvl(c.lotNumber(), ""),
                nvl(c.dueNumber(), ""), c.complianceScore() == null ? 0 : c.complianceScore(),
                c.rejectionRisk() == null ? "LOW" : c.rejectionRisk(), nvl(c.notes(), ""), str(c.renewedFrom()),
                c.createdAt(), c.updatedAt(), c.version());
    }

    private static List<CertValidationView> validationViews(Cert c, Evaluation ev) {
        List<CertValidationView> out = new ArrayList<>();
        for (int i = 0; i < ev.checks().size(); i++) {
            var k = ev.checks().get(i);
            out.add(new CertValidationView(c.id() + "-" + i, c.id().toString(), k.name(), k.status(), k.message(),
                    k.severity()));
        }
        return out;
    }

    private static CountryRequirementView requirementView(Requirement r, String productName, boolean atendida) {
        return new CountryRequirementView(r.id().toString(), r.country(), nvl(productName, ""), r.ncmPrefix(),
                r.tipo().name(), r.level(), nvl(r.issuingAuthority(), ""),
                r.estimatedProcessingDays() == null ? 0 : r.estimatedProcessingDays(),
                r.validityMonths() == null ? 0 : r.validityMonths(), nvl(r.notes(), ""), nvl(r.source(), ""),
                r.global(), atendida);
    }

    private static UUID uuid(String s, String what) {
        if (isBlank(s)) {
            return null;
        }
        try {
            return UUID.fromString(s.trim());
        } catch (IllegalArgumentException e) {
            throw DueException.invalid("Identificador de " + what + " inválido.");
        }
    }

    private static DueException notFound(String msg) {
        return new DueException("CERT_NOT_FOUND", msg, 404);
    }

    private static DueException duplicate() {
        return new DueException("CERT_DUPLICATE", "Já existe um certificado com este número.", 409);
    }

    private static String str(UUID id) {
        return id == null ? null : id.toString();
    }

    private static String nvl(String s, String d) {
        return s == null ? d : s;
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
