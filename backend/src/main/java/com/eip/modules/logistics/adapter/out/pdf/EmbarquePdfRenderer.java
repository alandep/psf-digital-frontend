package com.eip.modules.logistics.adapter.out.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;

import org.springframework.stereotype.Component;

import com.eip.modules.logistics.domain.port.out.EmbarquePdfPort;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF: relatorio da lista de embarques em pt-BR (paisagem). */
@Component
class EmbarquePdfRenderer implements EmbarquePdfPort {

    private static final Color BRAND = new Color(0x0D, 0x3B, 0x66);
    private static final Color BORDER = new Color(0xD5, 0xDC, 0xE4);
    private static final Font TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, BRAND);
    private static final Font HEAD = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font CELL = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font NOTE = new Font(Font.HELVETICA, 8, Font.ITALIC, new Color(0x55, 0x5F, 0x6B));

    @Override
    public byte[] relatorio(String tenant, String geradoEm, String filtros, int total, List<Linha> linhas) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 36, 36, 32, 32);
        try {
            PdfWriter.getInstance(doc, out);
            doc.addTitle("Relatório de Embarques");
            doc.open();
            doc.add(new Paragraph("Relatório de Embarques", TITLE));
            doc.add(new Paragraph(nvl(tenant), CELL));
            doc.add(new Paragraph("Gerado em " + nvl(geradoEm), NOTE));
            doc.add(new Paragraph("Filtros: " + nvl(filtros), NOTE));
            doc.add(new Paragraph("Total: " + total, CELL));
            doc.add(new Paragraph(" "));

            PdfPTable t = new PdfPTable(new float[] {1.4f, 1f, 0.9f, 2f, 1.6f, 1.2f, 1.6f, 1.6f, 1f, 1f, 0.8f});
            t.setWidthPercentage(100);
            t.setHeaderRows(1);
            for (String h : new String[] {"Número", "Status", "Tracking", "Exportador", "Commodity", "Quantidade",
                "Origem", "Destino", "ETD", "ETA", "Atraso (d)"}) {
                PdfPCell c = new PdfPCell(new Phrase(h, HEAD));
                c.setBackgroundColor(BRAND);
                c.setPadding(4);
                t.addCell(c);
            }
            for (Linha l : linhas) {
                row(t, l.numero(), l.status(), l.tracking(), l.exportador(), l.commodity(), l.quantidade(),
                        l.origem(), l.destino(), l.etd(), l.eta(), l.diasAtraso());
            }
            if (linhas.isEmpty()) {
                PdfPCell c = new PdfPCell(new Phrase("Nenhum embarque encontrado para os filtros.", NOTE));
                c.setColspan(11);
                c.setPadding(5);
                t.addCell(c);
            }
            doc.add(t);
            doc.close();
        } catch (DocumentException ex) {
            throw new IllegalStateException("Falha ao gerar o PDF de embarques", ex);
        }
        return out.toByteArray();
    }

    private static void row(PdfPTable t, String... values) {
        for (String v : values) {
            PdfPCell c = new PdfPCell(new Phrase(nvl(v), CELL));
            c.setPadding(3);
            c.setBorderColor(BORDER);
            t.addCell(c);
        }
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
