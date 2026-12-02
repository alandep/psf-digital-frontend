package com.eip.modules.customs.domain.model;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Check;
import com.eip.modules.customs.domain.model.CertModel.Evaluation;
import com.eip.modules.customs.domain.model.CertModel.ReferenceData;

/**
 * Validacao deterministica do certificado (contrato secao 3). Score = 100 x pesos aprovados / total
 * (CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1); somente "pass" conta como aprovado.
 */
public final class CertValidator {

    public static final int EXPIRING_DAYS = 30;

    private CertValidator() {
    }

    public static Evaluation evaluate(Cert c, ReferenceData ref, LocalDate today) {
        List<Check> checks = new ArrayList<>();
        CertStatus stored = c.status();

        boolean ncmOk = c.ncm() != null && c.ncm().replaceAll("\\D", "").length() == 8;
        if (c.productId() != null && ref.productKnown() && ncmOk) {
            checks.add(pass("Produto e NCM", "Produto cadastrado e NCM com 8 dígitos.", "HIGH"));
        } else {
            checks.add(fail("Produto e NCM", "Produto ausente do catálogo ou NCM sem 8 dígitos.", "HIGH"));
        }
        checks.add(ref.countryKnown() ? pass("País de destino", "País reconhecido.", "HIGH")
                : fail("País de destino", "País de destino ausente ou inexistente no cadastro de países.", "HIGH"));
        checks.add(c.importerId() != null && ref.importerKnown()
                ? pass("Importador", "Importador cadastrado no CRM.", "MEDIUM")
                : fail("Importador", "Importador não encontrado no CRM.", "MEDIUM"));
        checks.add(c.tipo().compatibleWith(c.issuingAuthority())
                ? pass("Órgão emissor", "Órgão compatível com o tipo de certificado.", "MEDIUM")
                : fail("Órgão emissor", "Órgão emissor ausente ou incompatível com o tipo " + c.tipo().label() + ".",
                        "MEDIUM"));

        if (c.issueDate() == null || c.expiryDate() == null) {
            checks.add(new Check("Datas de emissão e validade", "warning", "Emissão ou validade não informada.",
                    "CRITICAL"));
            checks.add(new Check("Certificado não vencido", "warning", "Validade não informada.", "CRITICAL"));
            checks.add(pass("Vencimento próximo", "Sem validade para avaliar.", "MEDIUM"));
        } else {
            checks.add(!c.issueDate().isAfter(c.expiryDate())
                    ? pass("Datas de emissão e validade", "Emissão anterior ou igual à validade.", "CRITICAL")
                    : fail("Datas de emissão e validade", "A emissão é posterior à validade.", "CRITICAL"));
            boolean expired = c.expiryDate().isBefore(today);
            checks.add(!expired ? pass("Certificado não vencido", "Dentro da validade.", "CRITICAL")
                    : fail("Certificado não vencido", "Vencido em " + c.expiryDate() + ".", "CRITICAL"));
            long days = ChronoUnit.DAYS.between(today, c.expiryDate());
            if (!expired && days <= EXPIRING_DAYS) {
                checks.add(new Check("Vencimento próximo", "warning", "Vence em " + days + " dia(s).", "MEDIUM"));
            } else {
                checks.add(pass("Vencimento próximo", "Sem vencimento nos próximos " + EXPIRING_DAYS + " dias.",
                        "MEDIUM"));
            }
        }

        boolean needsFile = stored == CertStatus.EMITIDO || stored == CertStatus.VALIDO;
        checks.add(!needsFile || ref.hasFile() ? pass("Arquivo anexado",
                needsFile ? "Arquivo do certificado anexado." : "Não exigido nesta etapa.", "HIGH")
                : fail("Arquivo anexado", "Anexe o arquivo do certificado emitido.", "HIGH"));

        boolean linked = c.exportId() != null || c.dueId() != null;
        checks.add(linked ? pass("Vínculo com a operação", "Vinculado a exportação ou DU-E.", "LOW")
                : fail("Vínculo com a operação", "Sem vínculo com exportação ou DU-E.", "LOW"));

        if (!linked) {
            checks.add(new Check("Exigências obrigatórias", "warning",
                    "Sem vínculo com exportação ou DU-E; não é possível conferir as exigências.", "HIGH"));
        } else if (ref.missingMandatory().isEmpty()) {
            checks.add(pass("Exigências obrigatórias", "Exigências obrigatórias do país/NCM cobertas.", "HIGH"));
        } else {
            checks.add(fail("Exigências obrigatórias",
                    "Faltam certificados obrigatórios: " + String.join(", ", ref.missingMandatory()) + ".", "HIGH"));
        }

        int total = 0;
        int approved = 0;
        boolean criticalFail = false;
        boolean highFail = false;
        for (Check k : checks) {
            int w = weight(k.severity());
            total += w;
            if ("pass".equals(k.status())) {
                approved += w;
            } else if ("fail".equals(k.status())) {
                criticalFail |= "CRITICAL".equals(k.severity());
                highFail |= "HIGH".equals(k.severity());
            }
        }
        int score = total == 0 ? 0 : Math.round(100f * approved / total);
        return new Evaluation(checks, score, risk(score, criticalFail, highFail));
    }

    public static String risk(int score, boolean criticalFail, boolean highFail) {
        if (criticalFail) {
            return "HIGH";
        }
        if (highFail || score < 70) {
            return "MEDIUM";
        }
        return "LOW";
    }

    public static int weight(String severity) {
        return switch (severity) {
            case "CRITICAL" -> 4;
            case "HIGH" -> 3;
            case "MEDIUM" -> 2;
            default -> 1;
        };
    }

    /** Renovavel: VENCIDO, ou emitido/valido/vinculado vencendo em ate 30 dias. */
    public static boolean renewable(Cert c, LocalDate today) {
        CertStatus eff = c.effectiveStatus(today);
        if (eff == CertStatus.VENCIDO) {
            return true;
        }
        return c.status().expirable() && c.expiryDate() != null
                && ChronoUnit.DAYS.between(today, c.expiryDate()) <= EXPIRING_DAYS;
    }

    private static Check pass(String name, String msg, String sev) {
        return new Check(name, "pass", msg, sev);
    }

    private static Check fail(String name, String msg, String sev) {
        return new Check(name, "fail", msg, sev);
    }
}
