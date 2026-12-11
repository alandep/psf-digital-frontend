package com.eip.modules.construtor.adapter.in;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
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
import org.springframework.web.bind.annotation.DeleteMapping;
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

import com.eip.modules.construtor.application.TelasService;
import com.eip.modules.construtor.application.TelasService.Entrada;
import com.eip.modules.construtor.application.TelasService.RegistroInvalidoException;
import com.eip.modules.construtor.application.TelasService.RegistroView;
import com.eip.modules.construtor.application.TelasService.TelaView;
import com.eip.modules.construtor.domain.DefinicaoTela.Campo;
import com.eip.modules.construtor.domain.DefinicaoTela.Definicao;
import com.eip.modules.construtor.domain.DefinicaoTela.FonteReferencia;
import com.eip.modules.construtor.domain.TelasPort.Opcao;
import com.eip.platform.error.BusinessRuleException;

import lombok.RequiredArgsConstructor;

/**
 * Construtor de telas (docs/construtor-telas-contract.md): exemplos, gerador por IA, CRUD das telas do Tenant, combos
 * dos cadastros do EIP e registros das telas publicadas. RBAC {@code construtor/nova-tela} e
 * {@code construtor/minhas-telas}.
 */
@RestController
@RequestMapping("/bff/construtor")
@RequiredArgsConstructor
public class TelasBffController {

    static final String VIEW = "@rbac.can('construtor/minhas-telas','view')";
    static final String CREATE = "@rbac.can('construtor/nova-tela','create')";
    static final String EDIT = "@rbac.can('construtor/minhas-telas','edit')";
    static final String DELETE = "@rbac.can('construtor/minhas-telas','delete')";
    static final String EXPORT = "@rbac.can('construtor/minhas-telas','export')";

    private final TelasService service;

    public record TelaDTO(String id, String nome, String descricao, String icone, String status, String origem,
            Definicao definicao, long version, String criadoPorNome, Instant createdAt, Instant updatedAt,
            long totalRegistros) {
    }

    public record RegistroDTO(String id, Map<String, Object> dados, long version, String criadoPorNome,
            Instant createdAt, Instant updatedAt) {
    }

    public record PaginaDTO(List<RegistroDTO> items, long total, int page, int size) {
    }

    public record RegistroEntradaDTO(Map<String, Object> dados, Long version) {
    }

    public record GerarDTO(String prompt) {
    }

    public record ErroDTO(String code, String message, String correlationId, List<Map<String, String>> errors) {
    }

    @GetMapping("/exemplos")
    @PreAuthorize(VIEW)
    public List<TelasService.Exemplo> exemplos() {
        return service.exemplos();
    }

    @PostMapping("/ia/gerar")
    @PreAuthorize(CREATE)
    public TelasService.Rascunho gerar(@RequestBody GerarDTO body) {
        return service.gerar(body == null ? null : body.prompt());
    }

    @GetMapping("/referencias/{fonte}")
    @PreAuthorize(VIEW)
    public List<Opcao> referencias(@PathVariable String fonte, @RequestParam(required = false) String q) {
        FonteReferencia f;
        try {
            f = FonteReferencia.valueOf(fonte.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException("VALIDATION_ERROR", "fonte: cadastro desconhecido");
        }
        return service.opcoes(f, q);
    }

    @GetMapping("/telas")
    @PreAuthorize(VIEW)
    public List<TelaDTO> listar() {
        return service.listar().stream().map(TelasBffController::dto).toList();
    }

    @GetMapping("/telas/{id}")
    @PreAuthorize(VIEW)
    public TelaDTO porId(@PathVariable UUID id) {
        return dto(service.porId(id));
    }

    @PostMapping("/telas")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public TelaDTO criar(@RequestBody Entrada body) {
        return dto(service.criar(body));
    }

    @PutMapping("/telas/{id}")
    @PreAuthorize(EDIT)
    public TelaDTO atualizar(@PathVariable UUID id, @RequestBody Entrada body) {
        return dto(service.atualizar(id, body));
    }

    @DeleteMapping("/telas/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(DELETE)
    public void remover(@PathVariable UUID id) {
        service.remover(id);
    }

    @GetMapping("/telas/{id}/registros")
    @PreAuthorize(VIEW)
    public PaginaDTO registros(@PathVariable UUID id, @RequestParam(required = false) String q,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        TelasService.PaginaRegistros p = service.registros(id, q, page, size);
        return new PaginaDTO(p.itens().stream().map(TelasBffController::registro).toList(), p.total(), p.page(), p.size());
    }

    @PostMapping("/telas/{id}/registros")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(VIEW)
    public RegistroDTO criarRegistro(@PathVariable UUID id, @RequestBody RegistroEntradaDTO body) {
        return registro(service.criarRegistro(id, body == null ? Map.of() : body.dados()));
    }

    @PutMapping("/telas/{id}/registros/{registroId}")
    @PreAuthorize(VIEW)
    public RegistroDTO atualizarRegistro(@PathVariable UUID id, @PathVariable UUID registroId,
            @RequestBody RegistroEntradaDTO body) {
        return registro(service.atualizarRegistro(id, registroId, body == null ? Map.of() : body.dados(),
                body == null ? null : body.version()));
    }

    @DeleteMapping("/telas/{id}/registros/{registroId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(VIEW)
    public void removerRegistro(@PathVariable UUID id, @PathVariable UUID registroId) {
        service.removerRegistro(id, registroId);
    }

    @GetMapping("/telas/{id}/registros.csv")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> csv(@PathVariable UUID id) {
        TelaView t = service.porId(id);
        List<Campo> campos = t.definicao().campos();
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(String.join(";", campos.stream().map(c -> esc(c.rotulo())).toList())).append(";Criado em\r\n");
        for (RegistroView r : service.todosRegistros(id)) {
            for (Campo c : campos) {
                Object v = r.dados().get(c.chave());
                sb.append(esc(v == null ? "" : String.valueOf(v))).append(';');
            }
            sb.append(r.registro().criadoEm()).append("\r\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("registros.csv").build().toString())
                .contentType(MediaType.parseMediaType("text/csv; charset=UTF-8"))
                .body(sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    @ExceptionHandler(RegistroInvalidoException.class)
    public ResponseEntity<ErroDTO> registroInvalido(RegistroInvalidoException ex) {
        String cid = MDC.get("correlationId");
        return ResponseEntity.unprocessableEntity().body(new ErroDTO("VALIDATION_ERROR", ex.getMessage(),
                cid == null ? UUID.randomUUID().toString() : cid,
                ex.erros().entrySet().stream().map(e -> Map.of("field", e.getKey(), "message", e.getValue())).toList()));
    }

    private static TelaDTO dto(TelaView v) {
        var t = v.tela();
        return new TelaDTO(t.id().toString(), t.nome(), t.descricao(), t.icone(), t.status(), t.origem(), v.definicao(),
                t.version(), t.criadoPorNome(), t.criadoEm(), t.atualizadoEm(), t.totalRegistros());
    }

    private static RegistroDTO registro(RegistroView r) {
        var x = r.registro();
        return new RegistroDTO(x.id().toString(), r.dados(), x.version(), x.criadoPorNome(), x.criadoEm(), x.atualizadoEm());
    }

    private static String esc(String v) {
        String s = !v.isEmpty() && "=+-@\t\r".indexOf(v.charAt(0)) >= 0 ? "'" + v : v;
        return s.contains(";") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
