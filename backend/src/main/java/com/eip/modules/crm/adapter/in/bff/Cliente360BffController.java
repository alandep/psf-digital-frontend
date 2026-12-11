package com.eip.modules.crm.adapter.in.bff;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.MDC;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.crm.application.Cliente360Service;
import com.eip.modules.crm.application.Cliente360Service.ClienteInvalidoException;
import com.eip.modules.crm.application.Cliente360Service.Detalhe;
import com.eip.modules.crm.application.Cliente360Service.Entrada;
import com.eip.modules.crm.application.Cliente360Service.Filtro;
import com.eip.modules.crm.application.Cliente360Service.Item;
import com.eip.modules.crm.application.Cliente360Service.Kpis;
import com.eip.modules.crm.domain.port.out.Cliente360Port.Linha;
import com.eip.platform.error.BusinessRuleException;
import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import lombok.RequiredArgsConstructor;

/**
 * Clientes — Visao 360 (docs/clientes-360-contract.md). RBAC {@code clientes/visao-360}. Mesmo cadastro de clientes
 * usado em exportacoes, Due Diligence e construtor de telas.
 */
@RestController
@RequestMapping("/bff/clientes-360")
@RequiredArgsConstructor
public class Cliente360BffController {

    static final String VIEW = "@rbac.can('clientes/visao-360','view')";
    static final String CREATE = "@rbac.can('clientes/visao-360','create')";
    static final String EDIT = "@rbac.can('clientes/visao-360','edit')";
    static final String EXPORT = "@rbac.can('clientes/visao-360','export')";
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final Cliente360Service service;

    public record ClienteDTO(String id, String razaoSocial, String nomeFantasia, String documento, String paisCodigo,
            String pais, String cidade, String endereco, String segmento, String contatoNome, String contatoEmail,
            String contatoTelefone, String website, String observacoes, String status, BigDecimal receitaUsd,
            long exportacoesAtivas, long exportacoesTotal, long recebimentosVencidos, String riscoScreening,
            Integer scoreRisco, Instant ultimaInteracao, long oportunidadesAbertas, BigDecimal pipelineUsd, long version) {
    }

    public record KpisDTO(long totalClientes, BigDecimal receitaTotalUsd, long exportacoesAtivas,
            Integer scoreMedioRisco, long oportunidadesAbertas, BigDecimal pipelineUsd) {
    }

    public record DetalheDTO(ClienteDTO cliente, List<?> exportacoes, List<?> interacoes, List<?> oportunidades) {
    }

    public record InteracaoDTO(String tipo, String descricao, Instant ocorridoEm) {
    }

    public record OpcaoDTO(String value, String label) {
    }

    public record ErroDTO(String code, String message, String correlationId, List<Map<String, String>> errors) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public List<ClienteDTO> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String segmento, @RequestParam(required = false) String status) {
        return service.listar(new Filtro(q, pais, segmento, status)).stream().map(Cliente360BffController::dto).toList();
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public KpisDTO kpis(@RequestParam(required = false) String q, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String segmento, @RequestParam(required = false) String status) {
        Kpis k = service.kpis(new Filtro(q, pais, segmento, status));
        return new KpisDTO(k.totalClientes(), k.receitaTotalUsd(), k.exportacoesAtivas(), k.scoreMedioRisco(),
                k.oportunidadesAbertas(), k.pipelineUsd());
    }

    @GetMapping("/segmentos")
    @PreAuthorize(VIEW)
    public List<OpcaoDTO> segmentos() {
        Map<String, String> l = Map.of("AGRO", "Agro", "TRADING", "Trading", "INDUSTRIA", "Ind\u00fastria", "VAREJO",
                "Varejo", "SERVICOS", "Servi\u00e7os", "DISTRIBUIDOR", "Distribuidor", "OUTRO", "Outro");
        return Cliente360Service.SEGMENTOS.stream().map(s -> new OpcaoDTO(s, l.get(s))).toList();
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    public DetalheDTO detalhe(@PathVariable UUID id) {
        return detalhe(service.detalhe(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public DetalheDTO criar(@RequestBody Entrada body) {
        return detalhe(service.criar(body));
    }

    @PutMapping("/{id}")
    @PreAuthorize(EDIT)
    public DetalheDTO atualizar(@PathVariable UUID id, @RequestBody Entrada body) {
        return detalhe(service.atualizar(id, body));
    }

    @PostMapping("/{id}/interacoes")
    @PreAuthorize(EDIT)
    public DetalheDTO interacao(@PathVariable UUID id, @RequestBody InteracaoDTO body) {
        if (body == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "Corpo ausente");
        }
        return detalhe(service.registrarInteracao(id, body.tipo(), body.descricao(), body.ocorridoEm()));
    }

    @PostMapping(value = "/ocr", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(CREATE)
    public Cliente360Service.Ocr ocr(@RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException("VALIDATION_ERROR", "file: arquivo ausente ou vazio");
        }
        try {
            return service.preencherComIa(file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new BusinessRuleException("VALIDATION_ERROR", "file: falha ao ler o arquivo");
        }
    }

    @GetMapping("/relatorio.csv")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> csv(@RequestParam(required = false) String q, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String segmento, @RequestParam(required = false) String status) {
        StringBuilder sb = new StringBuilder("\uFEFFRaz\u00e3o social;Nome fantasia;Documento;Pa\u00eds;Segmento;Contato;"
                + "E-mail;Receita (USD);Exporta\u00e7\u00f5es ativas;Score risco;Oportunidades;Pipeline (USD);"
                + "\u00daltima intera\u00e7\u00e3o\r\n");
        for (Item i : service.listar(new Filtro(q, pais, segmento, status))) {
            Linha l = i.linha();
            sb.append(String.join(";", List.of(esc(l.razaoSocial()), esc(l.nomeFantasia()), esc(l.documento()),
                    esc(l.paisNome()), esc(l.segmento()), esc(l.contatoNome()), esc(l.contatoEmail()),
                    i.agregado().receitaUsd().toPlainString(), String.valueOf(i.agregado().exportacoesAtivas()),
                    i.scoreRisco() == null ? "" : String.valueOf(i.scoreRisco()),
                    String.valueOf(i.agregado().oportunidadesAbertas()), i.agregado().pipelineUsd().toPlainString(),
                    i.agregado().ultimaInteracao() == null ? "" : i.agregado().ultimaInteracao().toString())))
                    .append("\r\n");
        }
        return arquivo(sb.toString().getBytes(StandardCharsets.UTF_8), "clientes.csv", "text/csv; charset=UTF-8");
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> pdf(@RequestParam(required = false) String q, @RequestParam(required = false) String pais,
            @RequestParam(required = false) String segmento, @RequestParam(required = false) String status) {
        Filtro f = new Filtro(q, pais, segmento, status);
        Kpis k = service.kpis(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4.rotate(), 28, 28, 28, 28);
        try {
            PdfWriter.getInstance(doc, out);
            doc.open();
            doc.add(new Paragraph("Clientes \u2014 Vis\u00e3o 360", new Font(Font.HELVETICA, 15, Font.BOLD, new Color(21, 101, 192))));
            Font n = new Font(Font.HELVETICA, 9);
            doc.add(new Paragraph("Gerado em " + ZonedDateTime.now(FUSO).format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")), n));
            doc.add(new Paragraph("Clientes: " + k.totalClientes() + "  \u2022  Receita (USD): " + k.receitaTotalUsd().toPlainString()
                    + "  \u2022  Exporta\u00e7\u00f5es ativas: " + k.exportacoesAtivas() + "  \u2022  Score m\u00e9dio de risco: "
                    + (k.scoreMedioRisco() == null ? "Sem dados" : k.scoreMedioRisco()) + "  \u2022  Pipeline (USD): "
                    + k.pipelineUsd().toPlainString(), n));
            List<String> cab = List.of("Empresa", "Documento", "Pa\u00eds", "Segmento", "Contato", "Receita USD",
                    "Export. ativas", "Score", "Oportunidades");
            PdfPTable t = new PdfPTable(cab.size());
            t.setWidthPercentage(100);
            t.setSpacingBefore(8);
            t.setHeaderRows(1);
            Font cf = new Font(Font.HELVETICA, 8, Font.BOLD, Color.WHITE);
            for (String h : cab) {
                PdfPCell c = new PdfPCell(new Phrase(h, cf));
                c.setBackgroundColor(new Color(21, 101, 192));
                t.addCell(c);
            }
            Font df = new Font(Font.HELVETICA, 8);
            for (Item i : service.listar(f)) {
                Linha l = i.linha();
                for (String v : List.of(nv(l.razaoSocial()), nv(l.documento()), nv(l.paisNome()), nv(l.segmento()),
                        nv(l.contatoNome()), i.agregado().receitaUsd().toPlainString(),
                        String.valueOf(i.agregado().exportacoesAtivas()),
                        i.scoreRisco() == null ? "\u2014" : String.valueOf(i.scoreRisco()),
                        String.valueOf(i.agregado().oportunidadesAbertas()))) {
                    t.addCell(new PdfPCell(new Phrase(v, df)));
                }
            }
            doc.add(t);
            doc.close();
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao gerar PDF", e);
        }
        return arquivo(out.toByteArray(), "clientes.pdf", MediaType.APPLICATION_PDF_VALUE);
    }

    @ExceptionHandler(ClienteInvalidoException.class)
    public ResponseEntity<ErroDTO> invalido(ClienteInvalidoException ex) {
        String cid = MDC.get("correlationId");
        return ResponseEntity.unprocessableEntity().body(new ErroDTO("VALIDATION_ERROR", ex.getMessage(),
                cid == null ? UUID.randomUUID().toString() : cid,
                ex.erros().entrySet().stream().map(e -> Map.of("field", e.getKey(), "message", e.getValue())).toList()));
    }

    // ------------------------------------------------------------ mapeamento

    private static DetalheDTO detalhe(Detalhe d) {
        return new DetalheDTO(dto(d.item()), d.exportacoes(), d.interacoes(), d.oportunidades());
    }

    private static ClienteDTO dto(Item i) {
        Linha l = i.linha();
        var a = i.agregado();
        return new ClienteDTO(l.id().toString(), l.razaoSocial(), l.nomeFantasia(), l.documento(), l.paisCodigo(),
                l.paisNome(), l.cidade(), l.endereco(), l.segmento(), l.contatoNome(), l.contatoEmail(),
                l.contatoTelefone(), l.website(), l.observacoes(), l.status(), a.receitaUsd(), a.exportacoesAtivas(),
                a.exportacoesTotal(), a.recebimentosVencidos(), a.riscoScreening(), i.scoreRisco(), a.ultimaInteracao(),
                a.oportunidadesAbertas(), a.pipelineUsd(), l.version());
    }

    private static ResponseEntity<byte[]> arquivo(byte[] b, String nome, String tipo) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nome).build().toString())
                .contentType(MediaType.parseMediaType(tipo)).body(b);
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }

    private static String esc(String v) {
        if (v == null) {
            return "";
        }
        String s = !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
        return s.contains(";") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }

}
