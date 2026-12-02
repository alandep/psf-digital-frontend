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

import com.eip.modules.customs.domain.model.PackModel.Item;
import com.eip.modules.customs.domain.model.PackModel.Metrics;
import com.eip.modules.customs.domain.model.PackModel.PackingList;
import com.eip.modules.customs.domain.port.out.PackPdfPort;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF: packing list em ingles (layout comercial) e relatorio da lista em pt-BR. */
@Component
class PackPdfRenderer implements PackPdfPort {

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
    public byte[] packingListPdf(PackingList pl, List<Item> items) {
        return render("Packing List " + pl.number(), false, doc -> {
            Paragraph title = new Paragraph("PACKING LIST", TITLE);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);
            doc.add(new Paragraph(" "));

            PdfPTable head = new PdfPTable(new float[] {1, 1});
            head.setWidthPercentage(100);
            head.addCell(party("EXPORTER / SELLER", nvl(pl.exporterName()),
                    has(pl.exporterCnpj()) ? "CNPJ: " + pl.exporterCnpj() : ""));
            head.addCell(party("CONSIGNEE / BUYER", nvl(pl.buyerName()), nvl(pl.buyerCountry())));
            doc.add(head);

            section(doc, "Shipment");
            PdfPTable t = new PdfPTable(new float[] {1, 1.6f, 1, 1.6f});
            t.setWidthPercentage(100);
            kv(t, "Packing List No.", pl.number());
            kv(t, "Date", pl.issueDate() == null ? "" : D_EN.format(pl.issueDate()));
            kv(t, "Port of loading", pl.portOrigin());
            kv(t, "Port of discharge", pl.portDestination());
            kv(t, "Invoice No.", pl.invoiceNumber());
            kv(t, "Shipment", pl.embarqueNumber());
            doc.add(t);

            section(doc, "Items");
            PdfPTable it = table(new float[] {0.5f, 3f, 1.2f, 1, 0.8f, 1.4f, 0.9f, 1.4f, 1.2f, 1.2f, 1.4f}, "#",
                    "Description", "HS/NCM", "Qty", "Unit", "Package type", "Pkgs", "Dimensions (cm)", "Marks",
                    "Net kg", "Gross kg");
            int n = 1;
            for (Item i : items) {
                row(it, String.valueOf(n++), describe(i), nvl(i.ncm()), num(i.quantity()), nvl(i.unit()),
                        packageEn(i.packageType()), String.valueOf(i.packageCount()), nvl(i.dimensions()),
                        nvl(i.marks()), kg(i.netWeightKg()), kg(i.grossWeightKg()));
            }
            if (items.isEmpty()) {
                PdfPCell c = new PdfPCell(new Phrase("No items.", NOTE));
                c.setColspan(11);
                c.setPadding(5);
                it.addCell(c);
            }
            doc.add(it);

            PdfPTable totals = new PdfPTable(new float[] {3, 1.4f});
            totals.setWidthPercentage(40);
            totals.setHorizontalAlignment(Element.ALIGN_RIGHT);
            totals.setSpacingBefore(8);
            totalRow(totals, "Total packages", String.valueOf(pl.totalPackages()), false);
            totalRow(totals, "Total net weight (kg)", kg(pl.totalNetWeight()), false);
            totalRow(totals, "TOTAL GROSS WEIGHT (kg)", kg(pl.totalGrossWeight()), true);
            totalRow(totals, "Total volume (m3)", kg(pl.totalVolume()), false);
            doc.add(totals);

            if (has(pl.observations())) {
                Paragraph o = new Paragraph("Remarks: " + pl.observations(), NOTE);
                o.setSpacingBefore(8);
                doc.add(o);
            }
        });
    }

    @Override
    public byte[] reportPdf(List<PackingList> rows, Metrics m, String filters) {
        return render("Relatório de packing lists", true, doc -> {
            doc.add(new Paragraph("Relatório de packing lists", new Font(Font.HELVETICA, 16, Font.BOLD, BRAND)));
            doc.add(new Paragraph("Gerado em " + DT.format(OffsetDateTime.now(ZONE)) + "  |  " + filters, NOTE));
            doc.add(new Paragraph("Total: " + m.totalPackingLists() + "  |  Pendentes de validação: "
                    + m.pendentesValidacao() + "  |  Score médio de completude: " + m.scoreCompletudeMedia()
                    + "%  |  Vinculadas a embarques: " + m.vinculadosEmbarques(), CELL));
            doc.add(new Paragraph(" "));
            PdfPTable t = table(new float[] {1.4f, 1.6f, 1.4f, 2.4f, 0.7f, 0.9f, 1.3f, 1.3f, 1.1f, 1, 1.1f},
                    "Número", "Status", "Invoice", "Comprador", "País", "Volumes", "Peso bruto (kg)",
                    "Peso líquido (kg)", "Discrep. (%)", "Score", "Emissão");
            for (PackingList p : rows) {
                row(t, p.number(), p.status().label(), p.invoiceNumber(), p.buyerName(), p.buyerCountry(),
                        String.valueOf(p.totalPackages()), kg(p.totalGrossWeight()), kg(p.totalNetWeight()),
                        p.weightDiscrepancyPercent() == null ? "" : p.weightDiscrepancyPercent().toPlainString(),
                        p.completenessScore() + "%", p.issueDate() == null ? "" : D_BR.format(p.issueDate()));
            }
            if (rows.isEmpty()) {
                PdfPCell c = new PdfPCell(new Phrase("Nenhuma packing list encontrada para os filtros.", NOTE));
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
            throw new IllegalStateException("Falha ao gerar o PDF da packing list", ex);
        }
        return out.toByteArray();
    }

    private static void section(com.lowagie.text.Document doc, String name) throws DocumentException {
        Paragraph p = new Paragraph(name, H2);
        p.setSpacingBefore(10);
        p.setSpacingAfter(4);
        doc.add(p);
    }

    private static PdfPCell party(String label, String name, String detail) {
        PdfPCell c = new PdfPCell();
        c.setBorderColor(BORDER);
        c.setPadding(6);
        c.addElement(new Paragraph(label, LABEL));
        c.addElement(new Paragraph(name, BOLD));
        c.addElement(new Paragraph(detail, CELL));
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

    private static void totalRow(PdfPTable t, String label, String value, boolean strong) {
        PdfPCell l = new PdfPCell(new Phrase(label, strong ? BOLD : CELL));
        l.setBorderColor(BORDER);
        l.setPadding(4);
        PdfPCell v = new PdfPCell(new Phrase(value, strong ? BOLD : CELL));
        v.setBorderColor(BORDER);
        v.setPadding(4);
        v.setHorizontalAlignment(Element.ALIGN_RIGHT);
        t.addCell(l);
        t.addCell(v);
    }

    private static String describe(Item i) {
        return has(i.description()) ? i.description() : nvl(i.productName());
    }

    private static String packageEn(String code) {
        if (code == null) {
            return "";
        }
        return switch (code) {
            case "SACARIA" -> "Sack";
            case "BIG_BAG" -> "Big bag";
            case "CAIXA" -> "Box";
            case "PALETE" -> "Pallet";
            case "FARDO" -> "Bale";
            case "TAMBOR" -> "Drum";
            case "CONTEINER_GRANEL" -> "Bulk in container";
            case "OUTRO" -> "Other";
            default -> code;
        };
    }

    private static String kg(BigDecimal v) {
        return v == null ? "0.000" : String.format(Locale.US, "%,.3f", v);
    }

    private static String num(BigDecimal v) {
        return v == null ? "0" : v.stripTrailingZeros().toPlainString();
    }

    private static boolean has(String s) {
        return s != null && !s.isBlank();
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
