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

import com.eip.modules.customs.domain.model.ReModel.Divergence;
import com.eip.modules.customs.domain.model.ReModel.Document;
import com.eip.modules.customs.domain.model.ReModel.Item;
import com.eip.modules.customs.domain.model.ReModel.Metrics;
import com.eip.modules.customs.domain.model.ReModel.Re;
import com.eip.modules.customs.domain.port.out.RePdfPort;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF: espelho do RE e relatorio da lista (Helvetica WinAnsi cobre os acentos pt-BR). */
@Component
class RePdfRenderer implements RePdfPort {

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
    public byte[] mirror(Re r, List<Item> items, List<Document> docs, List<Divergence> divs) {
        return render("RE " + r.reNumber(), false, doc -> {
            doc.add(new Paragraph("Registro de Exportação (legado) " + r.reNumber(), TITLE));
            doc.add(new Paragraph("Documento de conferência do EIP. O RE foi substituído pela DU-E no Portal Único.",
                    NOTE));
            doc.add(new Paragraph(" "));
            PdfPTable t = new PdfPTable(new float[] {1, 2, 1, 2});
            t.setWidthPercentage(100);
            kv(t, "Status", r.status().label());
            kv(t, "Origem", r.originalSource());
            kv(t, "Exportador", r.exporterName());
            kv(t, "CNPJ", r.exporterCnpj());
            kv(t, "Cliente", r.clientName());
            kv(t, "País de destino", r.destinationCountry());
            kv(t, "Porto de origem", r.portOrigin());
            kv(t, "Incoterm", r.incoterm());
            kv(t, "Modal", r.transportMode());
            kv(t, "Natureza da operação", r.operationNature());
            kv(t, "Valor total", money(r.totalValue()) + " " + nvl(r.currency()));
            kv(t, "Data original", r.originalDate() == null ? "" : r.originalDate().toString());
            kv(t, "Score de migração", r.migrationScore() == null ? "" : r.migrationScore() + "%");
            kv(t, "Score de consistência", r.consistencyScore() == null ? "" : r.consistencyScore() + "%");
            kv(t, "DU-E vinculada", r.linkedDueNumber());
            doc.add(t);

            section(doc, "Itens");
            PdfPTable it = table(new float[] {3, 1.2f, 1, 0.8f, 1.3f, 1, 1, 1}, "Produto", "NCM", "Qtde", "Un.",
                    "Valor", "Líq. kg", "Bruto kg", "Lote");
            for (Item i : items) {
                row(it, i.productName(), i.ncm(), num(i.quantity()), i.unit(), money(i.value()),
                        num(i.netWeightKg()), num(i.grossWeightKg()), i.lot());
            }
            empty(it, items.isEmpty(), 8, "Sem itens.");
            doc.add(it);

            section(doc, "Documentos");
            PdfPTable dt = table(new float[] {2.5f, 2, 1.2f, 1.5f}, "Tipo", "Número", "Status", "Emissão");
            for (Document c : docs) {
                row(dt, c.docType(), c.docNumber(), c.status(), c.issueDate() == null ? "" : c.issueDate().toString());
            }
            empty(dt, docs.isEmpty(), 4, "Sem documentos.");
            doc.add(dt);

            section(doc, "Divergências com os cadastros atuais");
            PdfPTable vt = table(new float[] {2, 2, 2, 1, 4}, "Campo", "Valor no RE", "Valor atual", "Severidade",
                    "Sugestão");
            for (Divergence d : divs) {
                row(vt, d.field(), d.reValue(), d.currentValue(), d.severity(), d.suggestion());
            }
            empty(vt, divs.isEmpty(), 5, "Nenhuma divergência.");
            doc.add(vt);
        });
    }

    @Override
    public byte[] report(List<Re> rows, Metrics m, String filters, String organizationName) {
        return render("Relatório de RE", true, doc -> {
            doc.add(new Paragraph("Relatório de RE legado", TITLE));
            doc.add(new Paragraph(nvl(organizationName) + "  |  Gerado em "
                    + DT.format(OffsetDateTime.now(ZONE)) + "  |  " + filters, NOTE));
            doc.add(new Paragraph("Total: " + m.total() + "  |  Importados: " + m.imported() + "  |  Convertidos: "
                    + m.converted() + "  |  Pendentes: " + m.pending() + "  |  Divergentes: " + m.divergent()
                    + "  |  Score médio de migração: " + m.avgMigrationScore() + "%", CELL));
            doc.add(new Paragraph(" "));
            PdfPTable t = table(new float[] {1.6f, 1.3f, 2.2f, 2.2f, 1.2f, 2.2f, 1.2f, 0.8f, 0.9f, 0.9f},
                    "RE", "Status", "Exportador", "Cliente", "País", "Produto", "Valor", "Moeda", "Migração",
                    "Consist.");
            for (Re r : rows) {
                row(t, r.reNumber(), r.status().label(), r.exporterName(), r.clientName(), r.destinationCountry(),
                        r.productName(), money(r.totalValue()), r.currency(),
                        r.migrationScore() == null ? "" : r.migrationScore() + "%",
                        r.consistencyScore() == null ? "" : r.consistencyScore() + "%");
            }
            empty(t, rows.isEmpty(), 10, "Nenhum RE encontrado para os filtros.");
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
            throw new IllegalStateException("Falha ao gerar o PDF do RE", ex);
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
