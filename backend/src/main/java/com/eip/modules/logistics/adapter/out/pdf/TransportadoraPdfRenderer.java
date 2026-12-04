package com.eip.modules.logistics.adapter.out.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;

import org.springframework.stereotype.Component;

import com.eip.modules.logistics.domain.port.out.TransportadoraPdfPort;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF: relatorio da lista de transportadoras em pt-BR (paisagem). */
@Component
class TransportadoraPdfRenderer implements TransportadoraPdfPort {

    private static final Color BRAND = new Color(0x0D, 0x3B, 0x66);
    private static final Color BORDER = new Color(0xD5, 0xDC, 0xE4);
    private static final Font TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, BRAND);
    private static final Font HEAD = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font CELL = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font KPI = new Font(Font.HELVETICA, 9, Font.BOLD, BRAND);
    private static final Font NOTE = new Font(Font.HELVETICA, 8, Font.ITALIC, new Color(0x55, 0x5F, 0x6B));

    @Override
    public byte[] relatorio(String tenant, String geradoEm, String filtros, List<Kpi> kpis, List<Linha> linhas) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 36, 36, 32, 32);
        try {
            PdfWriter.getInstance(doc, out);
            doc.addTitle("Relatório de Transportadoras");
            doc.open();
            doc.add(new Paragraph("Relatório de Transportadoras", TITLE));
            doc.add(new Paragraph(nvl(tenant), CELL));
            doc.add(new Paragraph("Gerado em " + nvl(geradoEm), NOTE));
            doc.add(new Paragraph("Filtros: " + nvl(filtros), NOTE));
            doc.add(new Paragraph(" "));

            for (Kpi k : kpis) {
                doc.add(new Paragraph(nvl(k.rotulo()) + ": " + nvl(k.valor()), KPI));
            }
            doc.add(new Paragraph(" "));

            PdfPTable t = new PdfPTable(new float[] {2.2f, 1.6f, 1.4f, 1.2f, 1.6f, 1f, 0.8f, 0.9f, 1.2f, 0.9f});
            t.setWidthPercentage(100);
            t.setHeaderRows(1);
            for (String h : new String[] {"Razão social", "Nome fantasia", "CNPJ", "Modal", "Localização", "Status",
                "Score", "SLA", "Custo/t (BRL)", "Entregas"}) {
                PdfPCell c = new PdfPCell(new Phrase(h, HEAD));
                c.setBackgroundColor(BRAND);
                c.setPadding(4);
                t.addCell(c);
            }
            for (Linha l : linhas) {
                row(t, l.razaoSocial(), l.nomeFantasia(), l.cnpj(), l.modalPrincipal(), l.localizacao(), l.status(),
                        l.score(), l.sla(), l.custoPorTonelada(), l.totalEntregas());
            }
            if (linhas.isEmpty()) {
                PdfPCell c = new PdfPCell(new Phrase("Nenhuma transportadora encontrada para os filtros.", NOTE));
                c.setColspan(10);
                c.setPadding(5);
                t.addCell(c);
            }
            doc.add(t);
            doc.close();
        } catch (DocumentException ex) {
            throw new IllegalStateException("Falha ao gerar o PDF de transportadoras", ex);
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
