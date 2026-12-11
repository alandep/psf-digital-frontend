package com.eip.modules.esg.adapter.in;

import java.io.IOException;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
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

import com.eip.modules.esg.application.EsgSustentabilidadeService;
import com.eip.modules.esg.application.EsgSustentabilidadeService.Entrada;
import com.eip.modules.esg.application.EsgSustentabilidadeService.Filtro;
import com.eip.modules.esg.application.EsgSustentabilidadeService.OperacaoEsg;
import com.eip.modules.esg.application.EsgSustentabilidadeService.Painel;
import com.eip.modules.esg.domain.EsgPort.Certificacao;
import com.eip.modules.esg.domain.EsgPort.Opcao;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.reporting.ArquivoTabela;
import com.eip.platform.web.RespostaPreenchimentoIa;

import lombok.RequiredArgsConstructor;

/** ESG &amp; Sustentabilidade (docs/esg-contract.md). RBAC {@code esg/sustentabilidade}. */
@RestController
@RequestMapping("/bff/esg/sustentabilidade")
@RequiredArgsConstructor
public class EsgSustentabilidadeBffController {

    static final String VIEW = "@rbac.can('esg/sustentabilidade','view')";
    static final String CREATE = "@rbac.can('esg/sustentabilidade','create')";
    static final String EDIT = "@rbac.can('esg/sustentabilidade','edit')";
    static final String DELETE = "@rbac.can('esg/sustentabilidade','delete')";
    static final String EXPORT = "@rbac.can('esg/sustentabilidade','export')";
    private static final Map<String, String> RASTREIO = Map.of("COMPLETA", "Completa", "PARCIAL", "Parcial",
            "NAO_RASTREADA", "N\u00e3o rastreada");

    private final EsgSustentabilidadeService service;

    public record OperacaoDTO(String exportId, String referencia, String cliente, String produto, String ncm,
            String destinoCodigo, String destino, String modal, String portoOrigem, String portoDestino, Double massaKg,
            String fonteMassa, Double producaoKg, Double transporteKg, Double pegadaKg, boolean fatorGenerico,
            int distanciaKm, String rastreabilidade, int itensRastreabilidade, boolean temInvoice, boolean temPackingList,
            boolean temBl, boolean temCertificado, List<String> certificacoes, int score, String rating) {
    }

    public record OpcaoDTO(String value, String nome, String codigo) {
    }

    public record TextoDTO(String texto) {
    }

    @GetMapping("/painel")
    @PreAuthorize(VIEW)
    public Painel painel(@RequestParam(required = false) String q, @RequestParam(required = false) String rating,
            @RequestParam(required = false) String rastreabilidade, @RequestParam(required = false) String certificacao) {
        return service.painel(new Filtro(q, rating, rastreabilidade, certificacao));
    }

    @GetMapping("/operacoes")
    @PreAuthorize(VIEW)
    public List<OperacaoDTO> operacoes(@RequestParam(required = false) String q,
            @RequestParam(required = false) String rating, @RequestParam(required = false) String rastreabilidade,
            @RequestParam(required = false) String certificacao) {
        return service.operacoes(new Filtro(q, rating, rastreabilidade, certificacao)).stream()
                .map(EsgSustentabilidadeBffController::dto).toList();
    }

    @GetMapping("/certificacoes")
    @PreAuthorize(VIEW)
    public List<Certificacao> certificacoes() {
        return service.certificacoes();
    }

    @GetMapping("/opcoes")
    @PreAuthorize(VIEW)
    public Map<String, Object> opcoes() {
        Map<String, List<Opcao>> o = service.opcoes();
        return Map.of("tipos", EsgSustentabilidadeService.TIPOS, "exportacoes", dto(o.get("exportacoes")), "produtos",
                dto(o.get("produtos")));
    }

    @PostMapping("/certificacoes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public Certificacao criar(@RequestBody Entrada body) {
        return service.criar(body);
    }

    @PutMapping("/certificacoes/{id}")
    @PreAuthorize(EDIT)
    public Certificacao atualizar(@PathVariable UUID id, @RequestBody Entrada body) {
        return service.atualizar(id, body);
    }

    @DeleteMapping("/certificacoes/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(DELETE)
    public void remover(@PathVariable UUID id) {
        service.remover(id);
    }

    @PostMapping(value = "/certificacoes/ia/documento", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(CREATE)
    public RespostaPreenchimentoIa documento(@RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CamposInvalidosException(Map.of("file", "Arquivo ausente ou vazio"));
        }
        try {
            return service.preencherPorDocumento(file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new CamposInvalidosException(Map.of("file", "Falha ao ler o arquivo"));
        }
    }

    @PostMapping("/certificacoes/ia/texto")
    @PreAuthorize(CREATE)
    public RespostaPreenchimentoIa texto(@RequestBody TextoDTO body) {
        return service.preencherPorTexto(body == null ? null : body.texto());
    }

    @GetMapping("/relatorio.{tipo:csv|pdf}")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> relatorio(@PathVariable String tipo, @RequestParam(required = false) String q,
            @RequestParam(required = false) String rating, @RequestParam(required = false) String rastreabilidade,
            @RequestParam(required = false) String certificacao) {
        Filtro f = new Filtro(q, rating, rastreabilidade, certificacao);
        NumberFormat n = NumberFormat.getNumberInstance(Locale.forLanguageTag("pt-BR"));
        n.setMaximumFractionDigits(0);
        List<String> cab = List.of("Exporta\u00e7\u00e3o", "Produto", "Destino", "Massa (kg)", "Produ\u00e7\u00e3o (kg CO2e)",
                "Transporte (kg CO2e)", "Pegada (kg CO2e)", "Rastreabilidade", "Certifica\u00e7\u00f5es", "Score", "Rating");
        List<List<String>> linhas = service.operacoes(f).stream().map(o -> List.of(nv(o.operacao().referencia()),
                nv(o.operacao().produtoNome()), nv(o.operacao().destinoNome()), num(n, o.pegada().massaKg()),
                num(n, o.pegada().producaoKg()), num(n, o.pegada().transporteKg()), num(n, o.pegada().totalKg()),
                RASTREIO.getOrDefault(o.rastreabilidade(), ""), String.join(", ", o.certificacoes()), String.valueOf(o.score()),
                o.rating())).toList();
        if ("csv".equals(tipo)) {
            return ArquivoTabela.csv("esg-operacoes", cab, linhas);
        }
        Painel p = service.painel(f);
        return ArquivoTabela.pdf("esg-operacoes", "ESG & Sustentabilidade", List.of(
                "Pegada total: " + n.format(p.pegadaTotalKg()) + " kg CO2e",
                "Rastreabilidade completa: " + (p.rastreabilidadePct() == null ? "sem dados" : p.rastreabilidadePct() + "%"),
                "Certifica\u00e7\u00f5es ativas: " + p.certificacoesAtivas(),
                "Score m\u00e9dio: " + (p.scoreMedio() == null ? "sem dados" : p.scoreMedio() + " (" + p.ratingMedio() + ")"),
                "Opera\u00e7\u00f5es: " + p.operacoes(), "Gerado em " + LocalDate.now()), cab, linhas);
    }

    private static OperacaoDTO dto(OperacaoEsg o) {
        var e = o.operacao();
        var p = o.pegada();
        return new OperacaoDTO(e.exportId().toString(), e.referencia(), e.clienteNome(), e.produtoNome(), e.ncm(),
                e.destinoCodigo(), e.destinoNome(), e.modal(), e.portoOrigem(), e.portoDestino(), p.massaKg(), p.fonteMassa(),
                p.producaoKg(), p.transporteKg(), p.totalKg(), p.fatorGenerico(), p.distanciaKm(), o.rastreabilidade(),
                o.itensRastreabilidade(), e.temInvoice(), e.temPackingList(), e.temBl(), e.temCertificado(), o.certificacoes(),
                o.score(), o.rating());
    }

    private static List<OpcaoDTO> dto(List<Opcao> l) {
        return l.stream().map(o -> new OpcaoDTO(o.id().toString(), o.nome(), o.codigo())).toList();
    }

    private static String num(NumberFormat n, Double v) {
        return v == null ? "" : n.format(v);
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
