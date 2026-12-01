package com.eip.modules.customs.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Item;

/** XML de conferencia do EIP. NAO e o layout oficial de registro do Portal Unico. */
final class DueXmlBuilder {

    private DueXmlBuilder() {
    }

    static byte[] build(Due d, List<Item> items, List<Attribute> attrs, List<Document> docs) {
        StringBuilder x = new StringBuilder(2048);
        x.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        x.append("<!-- XML de conferência do EIP. Não é o layout oficial de registro da DU-E no Portal Único Siscomex. -->\n");
        x.append("<dueConferencia oficial=\"false\" origem=\"EIP\">\n");
        x.append("  <aviso>Documento de conferência gerado pelo EIP; não possui validade para registro no Portal Único.</aviso>\n");
        tag(x, 1, "referencia", d.reference());
        tag(x, 1, "numeroOficial", d.numeroOficial());
        tag(x, 1, "status", d.status().name());
        x.append("  <exportador>\n");
        tag(x, 2, "nome", d.exporterName());
        tag(x, 2, "cnpj", d.exporterCnpj());
        x.append("  </exportador>\n");
        tag(x, 1, "importador", d.importerName());
        tag(x, 1, "paisDestino", d.destinationCountry());
        tag(x, 1, "portoOrigem", d.portOrigin());
        tag(x, 1, "portoDestino", d.portDestination());
        tag(x, 1, "incoterm", d.incoterm());
        tag(x, 1, "modalTransporte", d.transportMode());
        tag(x, 1, "contrato", d.contractNumber());
        tag(x, 1, "invoice", d.invoiceNumber());
        tag(x, 1, "moeda", d.currency());
        tag(x, 1, "valorTotal", num(d.totalValue()));
        tag(x, 1, "scoreConformidade", String.valueOf(d.complianceScore()));
        x.append("  <itens>\n");
        for (Item i : items) {
            x.append("    <item>\n");
            tag(x, 3, "produto", i.productName());
            tag(x, 3, "ncm", i.ncm());
            tag(x, 3, "quantidade", num(i.quantity()));
            tag(x, 3, "unidade", i.unit());
            tag(x, 3, "precoUnitario", num(i.unitPrice()));
            tag(x, 3, "valorTotal", num(i.totalValue()));
            tag(x, 3, "pesoLiquidoKg", num(i.netWeightKg()));
            tag(x, 3, "pesoBrutoKg", num(i.grossWeightKg()));
            if (i.lots() != null) {
                for (String l : i.lots()) {
                    tag(x, 3, "lote", l);
                }
            }
            x.append("    </item>\n");
        }
        x.append("  </itens>\n  <atributos>\n");
        for (Attribute a : attrs) {
            x.append("    <atributo ncm=\"").append(esc(a.ncm())).append("\" nome=\"").append(esc(a.name()))
                    .append("\" obrigatorio=\"").append(a.required()).append("\" origem=\"")
                    .append(esc(a.source())).append("\">").append(esc(a.value())).append("</atributo>\n");
        }
        x.append("  </atributos>\n  <documentos>\n");
        for (Document c : docs) {
            x.append("    <documento tipo=\"").append(esc(c.docType())).append("\" numero=\"")
                    .append(esc(c.docNumber())).append("\" status=\"").append(esc(c.status())).append("\"/>\n");
        }
        x.append("  </documentos>\n</dueConferencia>\n");
        return x.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void tag(StringBuilder x, int level, String name, String value) {
        x.append("  ".repeat(level)).append('<').append(name).append('>').append(esc(value)).append("</")
                .append(name).append(">\n");
    }

    private static String num(BigDecimal n) {
        return n == null ? "" : n.toPlainString();
    }

    /** Escapa os cinco caracteres reservados e remove caracteres invalidos em XML 1.0. */
    static String esc(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder b = new StringBuilder(s.length() + 8);
        s.codePoints().forEach(c -> {
            boolean valid = c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c <= 0xD7FF)
                    || (c >= 0xE000 && c <= 0xFFFD) || (c >= 0x10000 && c <= 0x10FFFF);
            if (!valid) {
                return;
            }
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&apos;");
                default -> b.appendCodePoint(c);
            }
        });
        return b.toString();
    }
}
