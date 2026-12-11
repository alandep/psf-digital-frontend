package com.eip.platform.reporting;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

/**
 * Exportacao tabular gerada no servidor (CSV ';' com BOM e PDF paisagem), compartilhada pelas telas de listagem.
 * Celulas iniciadas por = + - @ recebem apostrofo (protecao contra formula injection no Excel).
 */
public final class ArquivoTabela {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private ArquivoTabela() {
    }

    public static ResponseEntity<byte[]> csv(String nome, List<String> cabecalho, List<List<String>> linhas) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", cabecalho.stream().map(ArquivoTabela::esc).toList())).append("\r\n");
        for (List<String> l : linhas) {
            sb.append(String.join(";", l.stream().map(ArquivoTabela::esc).toList())).append("\r\n");
        }
        return arquivo(sb.toString().getBytes(StandardCharsets.UTF_8), nome + ".csv", "text/csv; charset=UTF-8");
    }

    public static ResponseEntity<byte[]> pdf(String nome, String titulo, List<String> resumo, List<String> cabecalho,
            List<List<String>> linhas) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 28, 28, 28, 28);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            doc.add(new Paragraph(titulo, new Font(Font.HELVETICA, 15, Font.BOLD, new Color(21, 101, 192))));
            Font n = new Font(Font.HELVETICA, 9);
            doc.add(new Paragraph("Gerado em "
                    + ZonedDateTime.now(FUSO).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")), n));
            if (resumo != null && !resumo.isEmpty()) {
                doc.add(new Paragraph(String.join("  \u2022  ", resumo), n));
            }
            PdfPTable t = new PdfPTable(cabecalho.size());
            t.setWidthPercentage(100);
            t.setSpacingBefore(8);
            t.setHeaderRows(1);
            Font cf = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
            for (String h : cabecalho) {
                PdfPCell c = new PdfPCell(new Phrase(h, cf));
                c.setBackgroundColor(new Color(21, 101, 192));
                t.addCell(c);
            }
            Font df = new Font(Font.HELVETICA, 8);
            for (List<String> l : linhas) {
                for (String v : l) {
                    t.addCell(new PdfPCell(new Phrase(v == null || v.isEmpty() ? "\u2014" : v, df)));
                }
            }
            if (linhas.isEmpty()) {
                PdfPCell vazio = new PdfPCell(new Phrase("Nenhum registro.", df));
                vazio.setColspan(cabecalho.size());
                t.addCell(vazio);
            }
            doc.add(t);
            doc.close();
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao gerar PDF", e);
        }
        return arquivo(out.toByteArray(), nome + ".pdf", MediaType.APPLICATION_PDF_VALUE);
    }

    /**
     * Planilha Excel (.xlsx, Office Open XML) com uma aba, cabecalho em negrito e celulas numericas quando o texto e um
     * numero simples ({@code 1234.5}). Gerada sem dependencias externas.
     */
    public static ResponseEntity<byte[]> xlsx(String nome, String aba, List<String> cabecalho, List<List<String>> linhas) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream z = new java.util.zip.ZipOutputStream(out, StandardCharsets.UTF_8)) {
            entrada(z, "[Content_Types].xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                    + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                    + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                    + "</Types>");
            entrada(z, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                    + "</Relationships>");
            entrada(z, "xl/workbook.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                    + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>"
                    + "<sheet name=\"" + xml(aba.length() > 31 ? aba.substring(0, 31) : aba) + "\" sheetId=\"1\" r:id=\"rId1\"/>"
                    + "</sheets></workbook>");
            entrada(z, "xl/_rels/workbook.xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                    + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>"
                    + "</Relationships>");
            entrada(z, "xl/styles.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                    + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                    + "<fills count=\"2\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill></fills>"
                    + "<borders count=\"1\"><border/></borders><cellStyleXfs count=\"1\"><xf/></cellStyleXfs>"
                    + "<cellXfs count=\"2\"><xf fontId=\"0\"/><xf fontId=\"1\" applyFont=\"1\"/></cellXfs></styleSheet>");
            StringBuilder s = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
            linha(s, 1, cabecalho, true);
            int r = 2;
            for (List<String> l : linhas) {
                linha(s, r++, l, false);
            }
            s.append("</sheetData></worksheet>");
            entrada(z, "xl/worksheets/sheet1.xml", s.toString());
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Falha ao gerar planilha", e);
        }
        return arquivo(out.toByteArray(), nome + ".xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    }

    private static void linha(StringBuilder s, int r, List<String> valores, boolean cabecalho) {
        s.append("<row r=\"").append(r).append("\">");
        for (String v : valores) {
            if (!cabecalho && v != null && v.matches("-?\\d{1,15}(\\.\\d{1,6})?")) {
                s.append("<c><v>").append(v).append("</v></c>");
            } else {
                s.append("<c t=\"inlineStr\"").append(cabecalho ? " s=\"1\"" : "").append("><is><t xml:space=\"preserve\">")
                        .append(xml(v == null ? "" : v)).append("</t></is></c>");
            }
        }
        s.append("</row>");
    }

    private static void entrada(java.util.zip.ZipOutputStream z, String nome, String conteudo) throws java.io.IOException {
        z.putNextEntry(new java.util.zip.ZipEntry(nome));
        z.write(conteudo.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static String xml(String v) {
        return v.replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", "").replace("&", "&amp;").replace("<", "&lt;")
                .replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static String esc(String v) {
        if (v == null) {
            return "";
        }
        String s = !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
        return s.contains(";") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

    private static ResponseEntity<byte[]> arquivo(byte[] b, String nome, String tipo) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nome).build().toString())
                .contentType(MediaType.parseMediaType(tipo)).body(b);
    }
}
