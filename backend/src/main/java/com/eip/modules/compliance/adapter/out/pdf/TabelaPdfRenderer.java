package com.eip.modules.compliance.adapter.out.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;

import org.springframework.stereotype.Component;

import com.eip.modules.compliance.domain.port.out.RelatorioTabelaPdfPort;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** Relatorio tabular em PDF (A4 paisagem, pt-BR) usado por Regulamentacoes e Sancoes. Sem dados inventados. */
@Component
class TabelaPdfRenderer implements RelatorioTabelaPdfPort {

    private static final Font TITULO = new Font(Font.HELVETICA, 15, Font.BOLD, new Color(21, 101, 192));
    private static final Font SECAO = new Font(Font.HELVETICA, 11, Font.BOLD);
    private static final Font NORMAL = new Font(Font.HELVETICA, 9);
    private static final Font CAB = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font CEL = new Font(Font.HELVETICA, 8);

    @Override
    public byte[] renderizar(Relatorio r) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 28, 28, 28, 28);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            doc.add(new Paragraph(r.titulo(), TITULO));
            doc.add(new Paragraph(r.tenant() + " \u2014 gerado em " + r.geradoEm(), NORMAL));
            if (r.filtros() != null && !r.filtros().isBlank()) {
                doc.add(new Paragraph("Filtros: " + r.filtros(), NORMAL));
            }
            if (!r.indicadores().isEmpty()) {
                doc.add(new Paragraph(" ", NORMAL));
                doc.add(new Paragraph("Indicadores", SECAO));
                for (String k : r.indicadores()) {
                    doc.add(new Paragraph("\u2022 " + k, NORMAL));
                }
            }
            for (Secao s : r.secoes()) {
                doc.add(new Paragraph(" ", NORMAL));
                doc.add(new Paragraph(s.titulo() + " (" + s.linhas().size() + ")", SECAO));
                if (s.linhas().isEmpty()) {
                    doc.add(new Paragraph("Nenhum registro.", NORMAL));
                    continue;
                }
                doc.add(tabela(s.cabecalho(), s.linhas()));
            }
            doc.close();
        } catch (DocumentException e) {
            throw new IllegalStateException("Falha ao gerar PDF", e);
        }
        return out.toByteArray();
    }

    private static PdfPTable tabela(List<String> cabecalho, List<List<String>> linhas) {
        PdfPTable t = new PdfPTable(cabecalho.size());
        t.setWidthPercentage(100);
        t.setSpacingBefore(4);
        t.setHeaderRows(1);
        for (String h : cabecalho) {
            PdfPCell c = new PdfPCell(new Phrase(h, CAB));
            c.setBackgroundColor(new Color(21, 101, 192));
            c.setPadding(4);
            t.addCell(c);
        }
        boolean zebra = false;
        for (List<String> l : linhas) {
            for (int i = 0; i < cabecalho.size(); i++) {
                String v = i < l.size() && l.get(i) != null ? l.get(i) : "\u2014";
                PdfPCell c = new PdfPCell(new Phrase(v, CEL));
                c.setPadding(3);
                if (zebra) {
                    c.setBackgroundColor(new Color(245, 247, 250));
                }
                t.addCell(c);
            }
            zebra = !zebra;
        }
        return t;
    }
}
