package com.eip.modules.customs.adapter.out.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.eip.modules.customs.domain.model.DueModel.Attribute;
import com.eip.modules.customs.domain.model.DueModel.Document;
import com.eip.modules.customs.domain.model.DueModel.Due;
import com.eip.modules.customs.domain.model.DueModel.Evaluation;
import com.eip.modules.customs.domain.model.DueModel.Item;
import com.eip.modules.customs.domain.model.DueModel.Metrics;
import com.eip.modules.customs.domain.model.DueModel.Summary;
import com.eip.modules.customs.domain.model.DueModel.Validation;
import com.eip.modules.customs.domain.port.out.DuePdfPort;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF: espelho da DU-E e relatorio da lista (Helvetica WinAnsi cobre os acentos pt-BR). */
@Component
class DuePdfRenderer implements DuePdfPort {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Color BRAND = new Color(0x0D, 0x3B, 0x66);
    private static final Color BORDER = new Color(0xD5, 0xDC, 0xE4);
    private static final Font TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, BRAND);
    private static final Font H2 = new Font(Font.HELVETICA, 11, Font.BOLD, BRAND);
    private static final Font HEAD = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font CELL = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font LABEL = new Font(Font.HELVETICA, 7, Font.NORMAL, new Color(0x55, 0x5F, 0x6B));
    private static final Font NOTE = new Font(Font.HELVETICA, 8, Font.ITALIC, new Color(0x55, 0x5F, 0x6B));

    @Override
    public byte[] mirror(Due d, List<Item> items, List<Attribute> attrs, List<Document> docs, Evaluation ev) {
        return render("Espelho da DU-E " + d.reference(), false, doc -> {
            doc.add(new Paragraph("Espelho da DU-E " + d.reference(), TITLE));
            doc.add(new Paragraph("Documento de conferência do EIP. Não substitui o registro no Portal Único Siscomex."
                    + (d.numeroOficial() == null ? "" : " Número oficial: " + d.numeroOficial() + "."), NOTE));
            doc.add(new Paragraph(" "));
            PdfPTable t = new PdfPTable(new float[] {1, 2, 1, 2});
            t.setWidthPercentage(100);
            kv(t, "Status", d.status().label());
            kv(t, "Referência", d.reference());
            kv(t, "Exportador", d.exporterName());
            kv(t, "CNPJ", d.exporterCnpj());
            kv(t, "Importador", d.importerName());
            kv(t, "País de destino", d.destinationCountry());
            kv(t, "Porto de origem", d.portOrigin());
            kv(t, "Porto de destino", d.portDestination());
            kv(t, "Incoterm", d.incoterm());
            kv(t, "Modal", d.transportMode());
            kv(t, "Contrato", d.contractNumber());
            kv(t, "Invoice", d.invoiceNumber());
            kv(t, "Valor total", money(d.totalValue()) + " " + nvl(d.currency()));
            kv(t, "Conformidade / Completude", ev.score() + "% / " + ev.completionPercentage() + "%");
            doc.add(t);

            section(doc, "Itens");
            PdfPTable it = table(new float[] {3, 1.2f, 1, 0.8f, 1.2f, 1.3f, 1, 1}, "Produto", "NCM", "Qtde", "Un.",
                    "Preço unit.", "Total", "Líq. kg", "Bruto kg");
            for (Item i : items) {
                row(it, i.productName(), i.ncm(), num(i.quantity()), i.unit(), money(i.unitPrice()),
                        money(i.totalValue()), num(i.netWeightKg()), num(i.grossWeightKg()));
            }
            empty(it, items.isEmpty(), 8, "Sem itens.");
            doc.add(it);

            section(doc, "Atributos");
            PdfPTable at = table(new float[] {1.2f, 2.5f, 3, 1, 1.2f}, "NCM", "Atributo", "Valor", "Obrig.", "Origem");
            for (Attribute a : attrs) {
                row(at, a.ncm(), a.name(), a.value(), a.required() ? "Sim" : "Não", a.source());
            }
            empty(at, attrs.isEmpty(), 5, "Sem atributos.");
            doc.add(at);

            section(doc, "Documentos");
            PdfPTable dt = table(new float[] {2.5f, 2, 1.2f, 1.5f}, "Tipo", "Número", "Status", "Emissão");
            for (Document c : docs) {
                row(dt, c.docType(), c.docNumber(), c.status(), c.issueDate() == null ? "" : c.issueDate().toString());
            }
            empty(dt, docs.isEmpty(), 4, "Sem documentos vinculados.");
            doc.add(dt);

            section(doc, "Validações");
            PdfPTable vt = table(new float[] {2.2f, 0.9f, 1, 4}, "Verificação", "Status", "Severidade", "Mensagem");
            for (Validation v : ev.validations()) {
                row(vt, v.checkName(), v.status(), v.severity(), v.message());
            }
            doc.add(vt);
        });
    }

    @Override
    public byte[] report(List<Summary> rows, Metrics m, String filters, String organizationName) {
        return render("Relatório de DU-E", true, doc -> {
            doc.add(new Paragraph("Relatório de DU-E", TITLE));
            doc.add(new Paragraph(nvl(organizationName) + "  |  Gerado em "
                    + DT.format(OffsetDateTime.now(ZONE)) + "  |  " + filters, NOTE));
            doc.add(new Paragraph("Total: " + m.total() + "  |  Rascunhos/validação: " + m.drafts() + "  |  Enviadas: "
                    + m.sent() + "  |  Aprovadas: " + m.approved() + "  |  Rejeitadas: " + m.rejected()
                    + "  |  Score médio: " + m.avgScore() + "%", CELL));
            doc.add(new Paragraph(" "));
            PdfPTable t = table(new float[] {1.6f, 1.3f, 2.2f, 2.2f, 1.2f, 2.4f, 1.2f, 1.2f, 0.8f, 0.8f},
                    "Referência", "Status", "Exportador", "Importador", "País", "Produto", "Valor", "Moeda", "Score",
                    "Compl.");
            for (Summary s : rows) {
                Due d = s.due();
                row(t, d.numeroOficial() != null ? d.numeroOficial() : d.reference(), d.status().label(),
                        d.exporterName(), d.importerName(), d.destinationCountry(), s.productName(),
                        money(d.totalValue()), d.currency(), d.complianceScore() + "%",
                        d.completionPercentage() + "%");
            }
            empty(t, rows.isEmpty(), 10, "Nenhuma DU-E encontrada para os filtros.");
            doc.add(t);
        });
    }

    private interface Body {
        void write(com.lowagie.text.Document doc) throws DocumentException;
    }

    private byte[] render(String title, boolean landscape, Body body) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        com.lowagie.text.Document doc = new com.lowagie.text.Document(
                landscape ? PageSize.A4.rotate() : PageSize.A4, 36, 36, 32, 32);
        try {
            PdfWriter.getInstance(doc, out);
            doc.addTitle(title);
            doc.open();
            body.write(doc);
            doc.close();
        } catch (DocumentException ex) {
            throw new IllegalStateException("Falha ao gerar o PDF da DU-E", ex);
        }
        return out.toByteArray();
    }

    private static void section(com.lowagie.text.Document doc, String name) throws DocumentException {
        Paragraph p = new Paragraph(name, H2);
        p.setSpacingBefore(10);
        p.setSpacingAfter(4);
        doc.add(p);
    }

    private static PdfPTable table(float[] widths, String... heads) {
        PdfPTable t = new PdfPTable(widths);
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        for (String h : heads) {
            PdfPCell c = new PdfPCell(new Phrase(h, HEAD));
            c.setBackgroundColor(BRAND);
            c.setPadding(4);
            t.addCell(c);
        }
        return t;
    }

    private static void row(PdfPTable t, String... values) {
        for (String v : values) {
            PdfPCell c = new PdfPCell(new Phrase(nvl(v), CELL));
            c.setPadding(3);
            c.setBorderColor(BORDER);
            t.addCell(c);
        }
    }

    private static void empty(PdfPTable t, boolean isEmpty, int cols, String msg) {
        if (isEmpty) {
            PdfPCell c = new PdfPCell(new Phrase(msg, NOTE));
            c.setColspan(cols);
            c.setPadding(5);
            t.addCell(c);
        }
    }

    private static void kv(PdfPTable t, String label, String value) {
        PdfPCell l = new PdfPCell(new Phrase(label, LABEL));
        l.setBorderColor(BORDER);
        l.setPadding(4);
        PdfPCell v = new PdfPCell(new Phrase(nvl(value), CELL));
        v.setBorderColor(BORDER);
        v.setPadding(4);
        v.setHorizontalAlignment(Element.ALIGN_LEFT);
        t.addCell(l);
        t.addCell(v);
    }

    private static String money(BigDecimal n) {
        return n == null ? "" : NumberFormat.getNumberInstance(Locale.of("pt", "BR")).format(n);
    }

    private static String num(BigDecimal n) {
        return n == null ? "" : n.stripTrailingZeros().toPlainString();
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
