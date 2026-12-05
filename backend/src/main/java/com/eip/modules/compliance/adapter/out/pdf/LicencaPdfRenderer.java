package com.eip.modules.compliance.adapter.out.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;

import org.springframework.stereotype.Component;

import com.eip.modules.compliance.domain.port.out.LicencaPdfPort;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF: relatorio de licencas em pt-BR (paisagem), no padrao dos relatorios de Logistica. */
@Component
class LicencaPdfRenderer implements LicencaPdfPort {

    private static final Color BRAND = new Color(0x0D, 0x3B, 0x66);
    private static final Color BORDER = new Color(0xD5, 0xDC, 0xE4);
    private static final Font TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, BRAND);
    private static final Font SUB = new Font(Font.HELVETICA, 11, Font.BOLD, BRAND);
    private static final Font HEAD = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font CELL = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font NOTE = new Font(Font.HELVETICA, 8, Font.ITALIC, new Color(0x55, 0x5F, 0x6B));

    @Override
    public byte[] relatorio(String tenant, String geradoEm, String filtros, List<String> kpis,
            List<RestricaoLinha> restricoes, int total, List<Linha> linhas) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 36, 36, 32, 32);
        try {
            PdfWriter.getInstance(doc, out);
            doc.addTitle("Relat\u00f3rio de Licen\u00e7as");
            doc.open();
            doc.add(new Paragraph("Relat\u00f3rio de Licen\u00e7as", TITLE));
            doc.add(new Paragraph(nvl(tenant), CELL));
            doc.add(new Paragraph("Gerado em " + nvl(geradoEm), NOTE));
            doc.add(new Paragraph("Filtros: " + nvl(filtros), NOTE));
            doc.add(new Paragraph(" "));
            for (String k : kpis) {
                doc.add(new Paragraph(nvl(k), CELL));
            }
            doc.add(new Paragraph(" "));
            doc.add(new Paragraph("Restri\u00e7\u00f5es e Embargos Ativos", SUB));
            PdfPTable r = tabela(new float[] {0.9f, 1.4f, 0.7f, 1.6f, 3f, 1f, 1f},
                    "Severidade", "Tipo", "Pa\u00eds", "Produto", "Descri\u00e7\u00e3o", "In\u00edcio", "Fim");
            for (RestricaoLinha x : restricoes) {
                linha(r, x.severidade(), x.tipo(), x.pais(), x.produto(), x.descricao(), x.inicio(), x.fim());
            }
            if (restricoes.isEmpty()) {
                vazio(r, 7, "Nenhuma restri\u00e7\u00e3o cadastrada.");
            }
            doc.add(r);
            doc.add(new Paragraph(" "));
            doc.add(new Paragraph("Licen\u00e7as (" + total + ")", SUB));
            PdfPTable t = tabela(new float[] {1.3f, 1.3f, 1.3f, 1.8f, 1.8f, 0.9f, 0.6f, 1f, 1f, 0.6f, 0.9f},
                    "N\u00famero", "N\u00ba oficial", "Tipo", "Empresa", "Produto", "\u00d3rg\u00e3o", "Pa\u00eds",
                    "Status", "Validade", "Score", "Risco");
            for (Linha l : linhas) {
                linha(t, l.numero(), l.numeroOficial(), l.tipo(), l.empresa(), l.produto(), l.orgao(), l.pais(),
                        l.status(), l.validade(), l.score(), l.risco());
            }
            if (linhas.isEmpty()) {
                vazio(t, 11, "Nenhuma licen\u00e7a encontrada para os filtros.");
            }
            doc.add(t);
            doc.close();
        } catch (DocumentException ex) {
            throw new IllegalStateException("Falha ao gerar o PDF de licen\u00e7as", ex);
        }
        return out.toByteArray();
    }

    private static PdfPTable tabela(float[] larguras, String... cabecalhos) {
        PdfPTable t = new PdfPTable(larguras);
        t.setWidthPercentage(100);
        t.setHeaderRows(1);
        for (String h : cabecalhos) {
            PdfPCell c = new PdfPCell(new Phrase(h, HEAD));
            c.setBackgroundColor(BRAND);
            c.setPadding(4);
            t.addCell(c);
        }
        return t;
    }

    private static void linha(PdfPTable t, String... values) {
        for (String v : values) {
            PdfPCell c = new PdfPCell(new Phrase(nvl(v), CELL));
            c.setPadding(3);
            c.setBorderColor(BORDER);
            t.addCell(c);
        }
    }

    private static void vazio(PdfPTable t, int colunas, String texto) {
        PdfPCell c = new PdfPCell(new Phrase(texto, NOTE));
        c.setColspan(colunas);
        c.setPadding(5);
        t.addCell(c);
    }

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
