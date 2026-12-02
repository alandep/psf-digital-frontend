package com.eip.modules.customs.adapter.out.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

import com.eip.modules.customs.domain.model.BlModel.BillOfLading;
import com.eip.modules.customs.domain.model.BlModel.Metrics;
import com.eip.modules.customs.domain.port.out.BlPdfPort;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF: copia nao negociavel do BL em ingles e relatorio da lista em pt-BR. */
@Component
class BlPdfRenderer implements BlPdfPort {

    private static final String WATERMARK = "Gerado pelo EIP — não substitui o BL emitido pelo armador";
    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter D_EN = DateTimeFormatter.ofPattern("MMM dd, yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter D_BR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Color BRAND = new Color(0x0D, 0x3B, 0x66);
    private static final Color BORDER = new Color(0xD5, 0xDC, 0xE4);
    private static final Font TITLE = new Font(Font.HELVETICA, 20, Font.BOLD, BRAND);
    private static final Font H2 = new Font(Font.HELVETICA, 10, Font.BOLD, BRAND);
    private static final Font HEAD = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font CELL = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font BOLD = new Font(Font.HELVETICA, 8, Font.BOLD, Color.BLACK);
    private static final Font LABEL = new Font(Font.HELVETICA, 7, Font.NORMAL, new Color(0x55, 0x5F, 0x6B));
    private static final Font NOTE = new Font(Font.HELVETICA, 8, Font.ITALIC, new Color(0x55, 0x5F, 0x6B));

    @Override
    public byte[] billOfLadingPdf(BillOfLading b) {
        return render("Bill of Lading " + b.number(), false, doc -> {
            Paragraph title = new Paragraph(b.type().label().toUpperCase(Locale.ENGLISH), TITLE);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);
            Paragraph mark = new Paragraph("NON-NEGOTIABLE COPY — " + WATERMARK, NOTE);
            mark.setAlignment(Element.ALIGN_CENTER);
            doc.add(mark);
            doc.add(new Paragraph(" "));

            PdfPTable parties = new PdfPTable(new float[] {1, 1});
            parties.setWidthPercentage(100);
            parties.addCell(party("SHIPPER", nvl(b.shipper())));
            parties.addCell(party("B/L NO.", nvl(b.number())));
            parties.addCell(party("CONSIGNEE", nvl(b.consignee())));
            parties.addCell(party("NOTIFY PARTY", nvl(b.notifyParty())));
            doc.add(parties);

            section(doc, "Transport");
            PdfPTable t = new PdfPTable(new float[] {1, 1.6f, 1, 1.6f});
            t.setWidthPercentage(100);
            kv(t, "Vessel", b.vessel());
            kv(t, "Voyage", b.voyage());
            kv(t, "Port of loading", b.portLoading());
            kv(t, "Port of discharge", b.portDischarge());
            kv(t, "Place of delivery", b.placeDelivery());
            kv(t, "Freight", freightEn(b.freightTerms()));
            kv(t, "Date of issue", b.issueDate() == null ? "" : D_EN.format(b.issueDate()));
            kv(t, "Shipped on board", b.shippedOnBoard() == null ? "" : D_EN.format(b.shippedOnBoard()));
            doc.add(t);

            section(doc, "Containers");
            PdfPTable ct = table(new float[] {0.5f, 3}, "#", "Container No.");
            int n = 1;
            for (String c : b.containers()) {
                row(ct, String.valueOf(n++), c);
            }
            if (b.containers().isEmpty()) {
                PdfPCell c = new PdfPCell(new Phrase("No containers.", NOTE));
                c.setColspan(2);
                c.setPadding(5);
                ct.addCell(c);
            }
            doc.add(ct);

            section(doc, "Cargo");
            PdfPTable cargo = new PdfPTable(new float[] {3, 1, 1});
            cargo.setWidthPercentage(100);
            for (String h : new String[] {"Description of goods", "Gross weight (kg)", "Measurement (m3)"}) {
                PdfPCell c = new PdfPCell(new Phrase(h, HEAD));
                c.setBackgroundColor(BRAND);
                c.setPadding(4);
                cargo.addCell(c);
            }
            row(cargo, b.description(), num(b.grossWeight()), num(b.measurement()));
            doc.add(cargo);

            if (has(b.observations())) {
                Paragraph o = new Paragraph("Remarks: " + b.observations(), NOTE);
                o.setSpacingBefore(8);
                doc.add(o);
            }
            Paragraph foot = new Paragraph(WATERMARK, NOTE);
            foot.setSpacingBefore(14);
            foot.setAlignment(Element.ALIGN_CENTER);
            doc.add(foot);
        });
    }

    @Override
    public byte[] reportPdf(List<BillOfLading> rows, Metrics m, String filters) {
        return render("Relatório de Bills of Lading", true, doc -> {
            doc.add(new Paragraph("Relatório de Bills of Lading", new Font(Font.HELVETICA, 16, Font.BOLD, BRAND)));
            doc.add(new Paragraph("Gerado em " + DT.format(OffsetDateTime.now(ZONE)) + "  |  " + filters, NOTE));
            doc.add(new Paragraph("Total: " + m.totalBLs() + "  |  Emitidos: " + m.emitidos() + "  |  Pendentes: "
                    + m.pendentes() + "  |  Surrendered: " + m.surrendered(), CELL));
            doc.add(new Paragraph(" "));
            PdfPTable t = table(new float[] {1.4f, 0.8f, 1.1f, 2f, 2f, 1.6f, 1.3f, 1.3f, 1.1f, 0.8f, 1.1f},
                    "Número", "Tipo", "Status", "Shipper", "Consignee", "Navio", "Embarque", "Descarga",
                    "Peso bruto (kg)", "Score", "Emissão");
            for (BillOfLading b : rows) {
                row(t, b.number(), b.type().name(), b.status().label(), b.shipper(), b.consignee(), b.vessel(),
                        b.portLoading(), b.portDischarge(), num(b.grossWeight()), b.complianceScore() + "%",
                        b.issueDate() == null ? "" : D_BR.format(b.issueDate()));
            }
            if (rows.isEmpty()) {
                PdfPCell c = new PdfPCell(new Phrase("Nenhum BL encontrado para os filtros.", NOTE));
                c.setColspan(11);
                c.setPadding(5);
                t.addCell(c);
            }
            doc.add(t);
        });
    }

    // ------------------------------------------------------------------ helpers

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
            throw new IllegalStateException("Falha ao gerar o PDF do BL", ex);
        }
        return out.toByteArray();
    }

    private static void section(com.lowagie.text.Document doc, String name) throws DocumentException {
        Paragraph p = new Paragraph(name, H2);
        p.setSpacingBefore(10);
        p.setSpacingAfter(4);
        doc.add(p);
    }

    private static PdfPCell party(String label, String name) {
        PdfPCell c = new PdfPCell();
        c.setBorderColor(BORDER);
        c.setPadding(6);
        c.addElement(new Paragraph(label, LABEL));
        c.addElement(new Paragraph(name, BOLD));
        return c;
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

    private static String freightEn(String code) {
        if (code == null) {
            return "";
        }
        return switch (code) {
            case "PREPAID" -> "Freight prepaid";
            case "COLLECT" -> "Freight collect";
            default -> code;
        };
    }

    private static String num(BigDecimal v) {
        return v == null ? "0.000" : String.format(Locale.US, "%,.3f", v);
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
