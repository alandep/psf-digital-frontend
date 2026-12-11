package com.eip.modules.supplychain.adapter.in;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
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

import com.eip.modules.supplychain.application.FornecedorService;
import com.eip.modules.supplychain.application.FornecedorService.Detalhe;
import com.eip.modules.supplychain.application.FornecedorService.Entrada;
import com.eip.modules.supplychain.application.FornecedorService.Filtro;
import com.eip.modules.supplychain.application.FornecedorService.Item;
import com.eip.modules.supplychain.application.FornecedorService.Kpis;
import com.eip.modules.supplychain.application.FornecedorService.NovaAvaliacao;
import com.eip.modules.supplychain.domain.FornecedorPort.Avaliacao;
import com.eip.modules.supplychain.domain.FornecedorPort.Linha;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.reporting.ArquivoTabela;
import com.eip.platform.web.RespostaPreenchimentoIa;

import lombok.RequiredArgsConstructor;

/** Gestao de Fornecedores (docs/fornecedores-contract.md). RBAC {@code supply-chain/fornecedores}. */
@RestController
@RequestMapping("/bff/supply-chain/fornecedores")
@RequiredArgsConstructor
public class FornecedorBffController {

    static final String VIEW = "@rbac.can('supply-chain/fornecedores','view')";
    static final String CREATE = "@rbac.can('supply-chain/fornecedores','create')";
    static final String EDIT = "@rbac.can('supply-chain/fornecedores','edit')";
    static final String DELETE = "@rbac.can('supply-chain/fornecedores','delete')";
    static final String EXPORT = "@rbac.can('supply-chain/fornecedores','export')";
    private static final Map<String, String> CAT = Map.of("MATERIA_PRIMA", "Mat\u00e9ria-prima", "EMBALAGEM", "Embalagem",
            "LOGISTICA", "Log\u00edstica", "EQUIPAMENTOS", "Equipamentos", "SERVICOS", "Servi\u00e7os", "INSUMOS_AGRICOLAS",
            "Insumos agr\u00edcolas", "OUTRO", "Outro");
    private static final Map<String, String> ST = Map.of("PENDENTE", "Pendente", "QUALIFICADO", "Qualificado",
            "CONDICIONAL", "Condicional", "REPROVADO", "Reprovado", "BLOQUEADO", "Bloqueado");

    private final FornecedorService service;

    public record FornecedorDTO(String id, String razaoSocial, String nomeFantasia, String documento, String paisCodigo,
            String pais, String cidade, String categoria, String status, String contatoNome, String email, String telefone,
            String website, int contratosAtivos, String observacoes, int scoreRisco, boolean altoRisco,
            Integer performanceEntrega, LocalDate ultimaAuditoria, Integer ultimaNota, boolean auditoriaVencida,
            String riscoScreening, long version) {
    }

    public record DetalheDTO(FornecedorDTO fornecedor, List<Avaliacao> avaliacoes) {
    }

    public record TextoDTO(String texto) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public List<FornecedorDTO> listar(@RequestParam(required = false) String q,
            @RequestParam(required = false) String categoria, @RequestParam(required = false) String status,
            @RequestParam(required = false) String pais) {
        return service.listar(new Filtro(q, categoria, status, pais)).stream().map(FornecedorBffController::dto).toList();
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public Kpis kpis(@RequestParam(required = false) String q, @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String status, @RequestParam(required = false) String pais) {
        return service.kpis(new Filtro(q, categoria, status, pais));
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    public DetalheDTO detalhe(@PathVariable UUID id) {
        return dto(service.detalhe(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public DetalheDTO criar(@RequestBody Entrada body) {
        return dto(service.criar(body));
    }

    @PutMapping("/{id}")
    @PreAuthorize(EDIT)
    public DetalheDTO atualizar(@PathVariable UUID id, @RequestBody Entrada body) {
        return dto(service.atualizar(id, body));
    }

    @PostMapping("/{id}/avaliacoes")
    @PreAuthorize(EDIT)
    public DetalheDTO avaliar(@PathVariable UUID id, @RequestBody NovaAvaliacao body) {
        return dto(service.avaliar(id, body));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(DELETE)
    public void remover(@PathVariable UUID id) {
        service.remover(id);
    }

    @PostMapping(value = "/ia/documento", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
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

    @PostMapping("/ia/texto")
    @PreAuthorize(CREATE)
    public RespostaPreenchimentoIa texto(@RequestBody TextoDTO body) {
        return service.preencherPorTexto(body == null ? null : body.texto());
    }

    @GetMapping("/relatorio.{tipo:csv|pdf}")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> relatorio(@PathVariable String tipo, @RequestParam(required = false) String q,
            @RequestParam(required = false) String categoria, @RequestParam(required = false) String status,
            @RequestParam(required = false) String pais) {
        Filtro f = new Filtro(q, categoria, status, pais);
        DateTimeFormatter d = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        List<String> cab = List.of("Raz\u00e3o social", "Documento", "Pa\u00eds", "Categoria", "Status", "Score risco",
                "Entrega no prazo (%)", "\u00daltima auditoria", "Nota", "Contratos");
        List<List<String>> linhas = service.listar(f).stream().map(i -> {
            Linha l = i.fornecedor();
            var ind = i.indicadores();
            return List.of(nv(l.razaoSocial()), nv(l.documento()), nv(l.paisNome()), CAT.getOrDefault(l.categoria(), ""),
                    ST.getOrDefault(l.status(), ""), String.valueOf(i.scoreRisco()),
                    i.performanceEntrega() == null ? "" : String.valueOf(i.performanceEntrega()),
                    ind == null || ind.ultimaAuditoria() == null ? "" : ind.ultimaAuditoria().format(d),
                    ind == null || ind.ultimaNota() == null ? "" : String.valueOf(ind.ultimaNota()),
                    String.valueOf(l.contratosAtivos()));
        }).toList();
        if ("csv".equals(tipo)) {
            return ArquivoTabela.csv("fornecedores", cab, linhas);
        }
        Kpis k = service.kpis(f);
        return ArquivoTabela.pdf("fornecedores", "Gest\u00e3o de Fornecedores", List.of("Fornecedores: " + k.total(),
                "Qualificados: " + k.qualificados(), "Pendentes: " + k.pendentes(), "Alto risco: " + k.altoRisco(),
                "Score m\u00e9dio: " + (k.scoreMedioRisco() == null ? "sem dados" : k.scoreMedioRisco()),
                "Entrega no prazo: " + (k.performanceEntrega() == null ? "sem dados" : k.performanceEntrega() + "%")),
                cab, linhas);
    }

    private static DetalheDTO dto(Detalhe d) {
        return new DetalheDTO(dto(d.item()), d.avaliacoes());
    }

    private static FornecedorDTO dto(Item i) {
        Linha l = i.fornecedor();
        var ind = i.indicadores();
        return new FornecedorDTO(l.id().toString(), l.razaoSocial(), l.nomeFantasia(), l.documento(), l.paisCodigo(),
                l.paisNome(), l.cidade(), l.categoria(), l.status(), l.contatoNome(), l.email(), l.telefone(), l.website(),
                l.contratosAtivos(), l.observacoes(), i.scoreRisco(), i.scoreRisco() >= FornecedorService.ALTO_RISCO,
                i.performanceEntrega(), ind == null ? null : ind.ultimaAuditoria(), ind == null ? null : ind.ultimaNota(),
                i.auditoriaVencida(), ind == null ? null : ind.riscoScreening(), l.version());
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
