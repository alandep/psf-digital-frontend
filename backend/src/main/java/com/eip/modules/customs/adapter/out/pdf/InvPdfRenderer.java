package com.eip.modules.customs.adapter.out.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.eip.modules.customs.domain.model.InvModel.Invoice;
import com.eip.modules.customs.domain.model.InvModel.Item;
import com.eip.modules.customs.domain.model.InvModel.Metrics;
import com.eip.modules.customs.domain.port.out.InvPdfPort;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF e DOCX: commercial invoice em ingles (layout comercial) e relatorio da lista em pt-BR. */
@Component
class InvPdfRenderer implements InvPdfPort {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter D_EN = DateTimeFormatter.ofPattern("MMM dd, yyyy", java.util.Locale.ENGLISH);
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

    // ------------------------------------------------------------------ invoice

    @Override
    public byte[] invoicePdf(Invoice inv, List<Item> items) {
        return render("Commercial Invoice " + inv.invoiceNumber(), false, doc -> {
            Paragraph title = new Paragraph("COMMERCIAL INVOICE", TITLE);
            title.setAlignment(Element.ALIGN_CENTER);
            doc.add(title);
            doc.add(new Paragraph(" "));

            PdfPTable head = new PdfPTable(new float[] {1, 1});
            head.setWidthPercentage(100);
            head.addCell(party("EXPORTER / SELLER", nvl(inv.exporterName()),
                    inv.exporterCnpj() == null || inv.exporterCnpj().isBlank() ? "" : "CNPJ: " + inv.exporterCnpj()));
            head.addCell(party("CONSIGNEE / BUYER", nvl(inv.buyerName()),
                    nvl(inv.buyerAddress()) + (has(inv.buyerCountry()) ? "\n" + inv.buyerCountry() : "")));
            doc.add(head);

            section(doc, "Shipment and terms");
            PdfPTable t = new PdfPTable(new float[] {1, 1.6f, 1, 1.6f});
            t.setWidthPercentage(100);
            kv(t, "Invoice No.", inv.invoiceNumber());
            kv(t, "Date", inv.issueDate() == null ? "" : D_EN.format(inv.issueDate()));
            kv(t, "Port of loading", inv.portOrigin());
            kv(t, "Port of discharge", inv.portDestination());
            kv(t, "Incoterm", inv.incoterm());
            kv(t, "Currency", inv.currency());
            kv(t, "Payment method", paymentEn(inv.paymentMethod()));
            kv(t, "Payment terms", saleEn(inv.saleCondition()));
            kv(t, "Contract No.", inv.contractNumber());
            kv(t, "Packing list", inv.packingListNumber());
            kv(t, "Export reference", inv.exportReference());
            kv(t, "Exchange rate", rateText(inv));
            doc.add(t);

            section(doc, "Items");
            PdfPTable it = table(new float[] {0.5f, 3f, 1.2f, 1, 0.8f, 1.2f, 1.2f, 1, 1.3f}, "#", "Description",
                    "HS/NCM", "Qty", "Unit", "Unit price", "Net/Gross kg", "Origin", "Amount");
            int n = 1;
            for (Item i : items) {
                row(it, String.valueOf(n++), describe(i), nvl(i.ncm()), num(i.quantity()), nvl(i.unit()),
                        money(i.unitPrice()), num(i.netWeightKg()) + " / " + num(i.grossWeightKg()),
                        nvl(i.countryOrigin()), money(i.totalValue()));
            }
            if (items.isEmpty()) {
                PdfPCell c = new PdfPCell(new Phrase("No items.", NOTE));
                c.setColspan(9);
                c.setPadding(5);
                it.addCell(c);
            }
            doc.add(it);

            PdfPTable totals = new PdfPTable(new float[] {3, 1.2f});
            totals.setWidthPercentage(40);
            totals.setHorizontalAlignment(Element.ALIGN_RIGHT);
            totals.setSpacingBefore(8);
            totalRow(totals, "Subtotal", money(inv.subtotal()), false);
            totalRow(totals, "Freight", money(inv.freight()), false);
            totalRow(totals, "Insurance", money(inv.insurance()), false);
            totalRow(totals, "Other expenses", money(inv.otherExpenses()), false);
            totalRow(totals, "Discount", "-" + money(inv.discount()), false);
            totalRow(totals, "TOTAL " + nvl(inv.currency()), money(inv.totalValue()), true);
            doc.add(totals);

            Paragraph w = new Paragraph("Total quantity: " + num(inv.totalQuantity()) + "   |   Net weight: "
                    + num(inv.totalNetWeight()) + " kg   |   Gross weight: " + num(inv.totalGrossWeight()) + " kg",
                    NOTE);
            w.setSpacingBefore(6);
            doc.add(w);
        });
    }

    @Override
    public byte[] invoiceDocx(Invoice inv, List<Item> items) {
        InvDocxWriter w = new InvDocxWriter().title("COMMERCIAL INVOICE");
        w.table(List.of(List.of("EXPORTER / SELLER", "CONSIGNEE / BUYER"),
                List.of(nvl(inv.exporterName()) + (has(inv.exporterCnpj()) ? " - CNPJ: " + inv.exporterCnpj() : ""),
                        nvl(inv.buyerName()) + " - " + nvl(inv.buyerAddress())
                                + (has(inv.buyerCountry()) ? " (" + inv.buyerCountry() + ")" : ""))));
        w.heading("Shipment and terms");
        List<List<String>> terms = new ArrayList<>();
        terms.add(List.of("Field", "Value"));
        terms.add(List.of("Invoice No.", nvl(inv.invoiceNumber())));
        terms.add(List.of("Date", inv.issueDate() == null ? "" : D_EN.format(inv.issueDate())));
        terms.add(List.of("Port of loading", nvl(inv.portOrigin())));
        terms.add(List.of("Port of discharge", nvl(inv.portDestination())));
        terms.add(List.of("Incoterm", nvl(inv.incoterm())));
        terms.add(List.of("Currency", nvl(inv.currency())));
        terms.add(List.of("Payment method", paymentEn(inv.paymentMethod())));
        terms.add(List.of("Payment terms", saleEn(inv.saleCondition())));
        terms.add(List.of("Contract No.", nvl(inv.contractNumber())));
        terms.add(List.of("Packing list", nvl(inv.packingListNumber())));
        terms.add(List.of("Exchange rate", rateText(inv)));
        w.table(terms);
        w.heading("Items");
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of("#", "Description", "HS/NCM", "Qty", "Unit", "Unit price", "Net kg", "Gross kg", "Origin",
                "Amount"));
        int n = 1;
        for (Item i : items) {
            rows.add(List.of(String.valueOf(n++), describe(i), nvl(i.ncm()), num(i.quantity()), nvl(i.unit()),
                    money(i.unitPrice()), num(i.netWeightKg()), num(i.grossWeightKg()), nvl(i.countryOrigin()),
                    money(i.totalValue())));
        }
        w.table(rows);
        w.heading("Totals (" + nvl(inv.currency()) + ")");
        w.table(List.of(List.of("Item", "Amount"), List.of("Subtotal", money(inv.subtotal())),
                List.of("Freight", money(inv.freight())), List.of("Insurance", money(inv.insurance())),
                List.of("Other expenses", money(inv.otherExpenses())),
                List.of("Discount", "-" + money(inv.discount())), List.of("TOTAL", money(inv.totalValue()))));
        w.paragraph("Total quantity: " + num(inv.totalQuantity()) + " | Net weight: " + num(inv.totalNetWeight())
                + " kg | Gross weight: " + num(inv.totalGrossWeight()) + " kg");
        return w.build();
    }

    // ------------------------------------------------------------------ relatorio

    @Override
    public byte[] reportPdf(List<Invoice> rows, Metrics m, String filters) {
        return render("Relatório de invoices", true, doc -> {
            doc.add(new Paragraph("Relatório de commercial invoices", new Font(Font.HELVETICA, 16, Font.BOLD, BRAND)));
            doc.add(new Paragraph("Gerado em " + DT.format(OffsetDateTime.now(ZONE)) + "  |  " + filters, NOTE));
            doc.add(new Paragraph(summary(m), CELL));
            doc.add(new Paragraph(" "));
            PdfPTable t = table(new float[] {1.6f, 1.2f, 2.5f, 0.8f, 1.2f, 1, 1.4f, 1.2f, 1}, "Número", "Status",
                    "Comprador", "País", "Moeda", "Incoterm", "Total", "Emissão", "Score");
            for (Invoice i : rows) {
                row(t, i.invoiceNumber(), i.status().label(), i.buyerName(), i.buyerCountry(), i.currency(),
                        i.incoterm(), money(i.totalValue()), i.issueDate() == null ? "" : D_BR.format(i.issueDate()),
                        i.docScore() == null ? "" : i.docScore() + "%");
            }
            if (rows.isEmpty()) {
                PdfPCell c = new PdfPCell(new Phrase("Nenhuma invoice encontrada para os filtros.", NOTE));
                c.setColspan(9);
                c.setPadding(5);
                t.addCell(c);
            }
            doc.add(t);
        });
    }

    @Override
    public byte[] reportDocx(List<Invoice> rows, Metrics m, String filters) {
        InvDocxWriter w = new InvDocxWriter().title("Relatório de commercial invoices")
                .paragraph("Gerado em " + DT.format(OffsetDateTime.now(ZONE)) + " | " + filters)
                .paragraph(summary(m));
        List<List<String>> table = new ArrayList<>();
        table.add(List.of("Número", "Status", "Comprador", "País", "Moeda", "Incoterm", "Total", "Emissão", "Score"));
        for (Invoice i : rows) {
            table.add(List.of(nvl(i.invoiceNumber()), i.status().label(), nvl(i.buyerName()), nvl(i.buyerCountry()),
                    nvl(i.currency()), nvl(i.incoterm()), money(i.totalValue()),
                    i.issueDate() == null ? "" : D_BR.format(i.issueDate()),
                    i.docScore() == null ? "" : i.docScore() + "%"));
        }
        w.table(table);
        return w.build();
    }

    private static String summary(Metrics m) {
        return "Total: " + m.totalInvoices() + "  |  Rascunhos: " + m.draftCount() + "  |  Aprovadas: "
                + m.approvedCount() + "  |  Enviadas: " + m.sentCount() + "  |  Valor em USD: "
                + money(m.totalValueUsd()) + "  |  Score médio: " + m.avgDocScore() + "%";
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
            throw new IllegalStateException("Falha ao gerar o PDF da invoice", ex);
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
        String d = has(i.commercialDescription()) ? i.commercialDescription() : nvl(i.productName());
        return has(i.lot()) ? d + " (Lot " + i.lot() + ")" : d;
    }

    private static String rateText(Invoice inv) {
        if (inv.exchangeRate() == null) {
            return "";
        }
        LocalDate d = inv.exchangeRateDate();
        return inv.exchangeRate().stripTrailingZeros().toPlainString() + (d == null ? "" : " (" + D_EN.format(d) + ")");
    }

    private static String paymentEn(String code) {
        if (code == null) {
            return "";
        }
        return switch (code) {
            case "CARTA_CREDITO" -> "Letter of Credit (L/C)";
            case "PAGAMENTO_ANTECIPADO" -> "Advance Payment";
            case "COBRANCA_DOCUMENTARIA" -> "Documentary Collection";
            case "REMESSA_SEM_SAQUE" -> "Open Account";
            case "CONSIGNACAO" -> "Consignment";
            default -> code;
        };
    }

    private static String saleEn(String code) {
        if (code == null) {
            return "";
        }
        return switch (code) {
            case "A_VISTA" -> "Cash (at sight)";
            case "A_PRAZO_30" -> "30 days";
            case "A_PRAZO_60" -> "60 days";
            case "A_PRAZO_90" -> "90 days";
            case "A_PRAZO_120" -> "120 days";
            default -> code;
        };
    }

    private static String money(BigDecimal v) {
        return v == null ? "0.00" : String.format(java.util.Locale.US, "%,.2f", v);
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
