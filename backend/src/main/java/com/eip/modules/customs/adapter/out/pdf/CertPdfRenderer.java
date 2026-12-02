package com.eip.modules.customs.adapter.out.pdf;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.stereotype.Component;

import com.eip.modules.customs.domain.model.CertModel.Cert;
import com.eip.modules.customs.domain.model.CertModel.Check;
import com.eip.modules.customs.domain.model.CertModel.Document;
import com.eip.modules.customs.domain.model.CertModel.Metrics;
import com.eip.modules.customs.domain.port.out.CertPdfPort;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/** OpenPDF: ficha do certificado e relatorio da lista (Helvetica WinAnsi cobre os acentos pt-BR). */
@Component
class CertPdfRenderer implements CertPdfPort {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Color BRAND = new Color(0x0D, 0x3B, 0x66);
    private static final Color BORDER = new Color(0xD5, 0xDC, 0xE4);
    private static final Font TITLE = new Font(Font.HELVETICA, 16, Font.BOLD, BRAND);
    private static final Font H2 = new Font(Font.HELVETICA, 11, Font.BOLD, BRAND);
    private static final Font HEAD = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
    private static final Font CELL = new Font(Font.HELVETICA, 8, Font.NORMAL, Color.BLACK);
    private static final Font LABEL = new Font(Font.HELVETICA, 7, Font.NORMAL, new Color(0x55, 0x5F, 0x6B));
    private static final Font NOTE = new Font(Font.HELVETICA, 8, Font.ITALIC, new Color(0x55, 0x5F, 0x6B));

    @Override
    public byte[] detail(Cert c, String statusLabel, List<Check> checks, List<Document> docs) {
        return render("Certificado " + c.certificateNumber(), false, doc -> {
            doc.add(new Paragraph("Certificado de exportação " + c.certificateNumber(), TITLE));
            doc.add(new Paragraph("Gerado em " + DT.format(OffsetDateTime.now(ZONE)), NOTE));
            doc.add(new Paragraph(" "));
            PdfPTable t = new PdfPTable(new float[] {1, 2, 1, 2});
            t.setWidthPercentage(100);
            kv(t, "Tipo", c.tipo().label());
            kv(t, "Status", statusLabel);
            kv(t, "Produto", c.productName());
            kv(t, "NCM", c.ncm());
            kv(t, "País de destino", c.destinationCountry());
            kv(t, "Exportador", c.exporterName());
            kv(t, "Importador", c.importerName());
            kv(t, "Órgão emissor", c.issuingAuthority());
            kv(t, "Emissão", c.issueDate() == null ? "" : D.format(c.issueDate()));
            kv(t, "Validade", c.expiryDate() == null ? "" : D.format(c.expiryDate()));
            kv(t, "Exportação", c.exportReference());
            kv(t, "DU-E", c.dueNumber());
            kv(t, "Lote", c.lotNumber());
            kv(t, "Score de conformidade", c.complianceScore() == null ? "" : c.complianceScore() + "%");
            kv(t, "Risco de rejeição", c.rejectionRisk());
            kv(t, "Observações", c.notes());
            doc.add(t);

            section(doc, "Validações");
            PdfPTable vt = table(new float[] {3, 1, 1.2f, 5}, "Verificação", "Resultado", "Severidade", "Mensagem");
            for (Check k : checks) {
                row(vt, k.name(), k.status(), k.severity(), k.message());
            }
            empty(vt, checks.isEmpty(), 4, "Sem validações.");
            doc.add(vt);

            section(doc, "Documentos");
            PdfPTable dt = table(new float[] {2, 2.5f, 2.5f, 2}, "Tipo", "Número", "Entidade", "Arquivo");
            for (Document d : docs) {
                row(dt, d.documentType() == null ? d.kind() : d.documentType(), d.documentNumber(), d.entity(),
                        d.fileName());
            }
            empty(dt, docs.isEmpty(), 4, "Sem documentos.");
            doc.add(dt);
        });
    }

    @Override
    public byte[] report(List<Cert> rows, Metrics m, String filters) {
        return render("Relatório de certificados", true, doc -> {
            doc.add(new Paragraph("Relatório de certificados de exportação", TITLE));
            doc.add(new Paragraph("Gerado em " + DT.format(OffsetDateTime.now(ZONE)) + "  |  " + filters, NOTE));
            doc.add(new Paragraph("Total: " + m.total() + "  |  Válidos: " + m.valid() + "  |  Vencidos: "
                    + m.expired() + "  |  Pendentes: " + m.pending() + "  |  Vencendo em 30 dias: "
                    + m.expiringSoon() + "  |  Score médio: " + m.avgComplianceScore() + "%", CELL));
            doc.add(new Paragraph(" "));
            PdfPTable t = table(new float[] {1.8f, 1.8f, 1.2f, 2.5f, 1.2f, 2.2f, 1.2f, 1.2f, 1}, "Número", "Tipo",
                    "Status", "Produto", "País", "Órgão", "Emissão", "Validade", "Score");
            java.time.LocalDate today = java.time.LocalDate.now(ZONE);
            for (Cert c : rows) {
                row(t, c.certificateNumber(), c.tipo().label(), c.effectiveStatus(today).label(), c.productName(),
                        c.destinationCountry(), c.issuingAuthority(),
                        c.issueDate() == null ? "" : D.format(c.issueDate()),
                        c.expiryDate() == null ? "" : D.format(c.expiryDate()),
                        c.complianceScore() == null ? "" : c.complianceScore() + "%");
            }
            empty(t, rows.isEmpty(), 9, "Nenhum certificado encontrado para os filtros.");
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
            throw new IllegalStateException("Falha ao gerar o PDF do certificado", ex);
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

    private static String nvl(String s) {
        return s == null ? "" : s;
    }
}
