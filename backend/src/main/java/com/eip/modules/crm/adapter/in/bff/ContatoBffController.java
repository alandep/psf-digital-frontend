package com.eip.modules.crm.adapter.in.bff;

import java.io.IOException;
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

import com.eip.modules.crm.application.ContatoService;
import com.eip.modules.crm.application.ContatoService.Entrada;
import com.eip.modules.crm.application.ContatoService.Filtro;
import com.eip.modules.crm.domain.port.out.ContatoPort.Linha;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.reporting.ArquivoTabela;
import com.eip.platform.web.RespostaPreenchimentoIa;

import lombok.RequiredArgsConstructor;

/** Contatos dos clientes (docs/contatos-oportunidades-contract.md). RBAC {@code clientes/contatos}. */
@RestController
@RequestMapping("/bff/clientes/contatos")
@RequiredArgsConstructor
public class ContatoBffController {

    static final String VIEW = "@rbac.can('clientes/contatos','view')";
    static final String CREATE = "@rbac.can('clientes/contatos','create')";
    static final String EDIT = "@rbac.can('clientes/contatos','edit')";
    static final String DELETE = "@rbac.can('clientes/contatos','delete')";
    static final String EXPORT = "@rbac.can('clientes/contatos','export')";

    private final ContatoService service;

    public record OpcaoDTO(String value, String nome, String codigo, String pais) {
    }

    public record TextoDTO(String texto) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public List<Linha> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID clienteId) {
        return service.listar(new Filtro(q, status, clienteId));
    }

    @GetMapping("/clientes")
    @PreAuthorize(VIEW)
    public List<OpcaoDTO> clientes() {
        return service.clientes().stream().map(c -> new OpcaoDTO(c.id().toString(), c.nome(), c.documento(), c.paisCodigo()))
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public Linha criar(@RequestBody Entrada body) {
        return service.criar(body);
    }

    @PutMapping("/{id}")
    @PreAuthorize(EDIT)
    public Linha atualizar(@PathVariable UUID id, @RequestBody Entrada body) {
        return service.atualizar(id, body);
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
            @RequestParam(required = false) String status, @RequestParam(required = false) UUID clienteId) {
        List<Linha> l = service.listar(new Filtro(q, status, clienteId));
        List<String> cab = List.of("Nome", "E-mail", "Telefone", "Cargo", "Departamento", "Cliente", "Principal", "Status");
        List<List<String>> linhas = l.stream().map(c -> List.of(nv(c.nome()), nv(c.email()), nv(c.telefone()), nv(c.cargo()),
                nv(c.departamento()), nv(c.clienteNome()), c.principal() ? "Sim" : "N\u00e3o",
                "ATIVO".equals(c.status()) ? "Ativo" : "Inativo")).toList();
        return "csv".equals(tipo) ? ArquivoTabela.csv("contatos", cab, linhas)
                : ArquivoTabela.pdf("contatos", "Contatos", List.of("Contatos: " + l.size()), cab, linhas);
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
