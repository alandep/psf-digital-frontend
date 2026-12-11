package com.eip.modules.contratos.adapter.in.bff;

import com.eip.modules.contratos.application.ContratosService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Contratos (contratos/novo e contratos/ativos) e Templates (contratos/templates). */
@RestController
@RequiredArgsConstructor
public class ContratosBffController {

    private static final String VIEW = "@rbac.can('contratos/ativos','view') or @rbac.can('contratos/novo','view')";
    private static final String EDIT = "@rbac.can('contratos/ativos','edit') or @rbac.can('contratos/novo','create')";
    private static final String TPL_VIEW = "@rbac.can('contratos/templates','view')";
    private static final String TPL_EDIT = "@rbac.can('contratos/templates','edit') or @rbac.can('contratos/templates','create')";
    private final ContratosService service;

    public record NomeRequest(String name) {
    }

    @PostMapping("/bff/contratos/consulta")
    @PreAuthorize(VIEW)
    public List<Map<String, Object>> listar(@RequestBody(required = false) Map<String, Object> filtros) {
        return service.contratos(filtros);
    }

    @GetMapping("/bff/contratos/opcoes")
    @PreAuthorize(VIEW + " or " + TPL_VIEW)
    public Map<String, Object> opcoes() {
        return service.opcoes();
    }

    @GetMapping("/bff/contratos/{id}")
    @PreAuthorize(VIEW)
    public Map<String, Object> porId(@PathVariable UUID id) {
        return service.contrato(id);
    }

    @PostMapping("/bff/contratos")
    @PreAuthorize("@rbac.can('contratos/novo','create')")
    public Map<String, Object> criar(@RequestBody Map<String, Object> c) {
        return service.salvarContrato(null, c);
    }

    @PutMapping("/bff/contratos/{id}")
    @PreAuthorize(EDIT)
    public Map<String, Object> atualizar(@PathVariable UUID id, @RequestBody Map<String, Object> c) {
        return service.salvarContrato(id, c);
    }

    @DeleteMapping("/bff/contratos/{id}")
    @PreAuthorize("@rbac.can('contratos/novo','delete') or @rbac.can('contratos/ativos','delete')")
    public void excluir(@PathVariable UUID id) {
        service.excluirContrato(id);
    }

    @GetMapping("/bff/contratos/{id}/contrato.pdf")
    @PreAuthorize(VIEW)
    public ResponseEntity<byte[]> pdf(@PathVariable UUID id) {
        byte[] b = service.pdf(id);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("contrato.pdf").build().toString()).body(b);
    }

    // ------------------------------------------------------------------ templates

    @PostMapping("/bff/contratos/templates/consulta")
    @PreAuthorize(TPL_VIEW)
    public List<Map<String, Object>> templates(@RequestBody(required = false) Map<String, Object> filtros) {
        return service.templates(filtros);
    }

    @GetMapping("/bff/contratos/templates/{id}")
    @PreAuthorize(TPL_VIEW)
    public Map<String, Object> template(@PathVariable UUID id) {
        return service.template(id);
    }

    @GetMapping("/bff/contratos/templates/{id}/historico")
    @PreAuthorize(TPL_VIEW)
    public List<Map<String, Object>> historico(@PathVariable UUID id) {
        return service.historico(id);
    }

    @PostMapping("/bff/contratos/templates")
    @PreAuthorize("@rbac.can('contratos/templates','create')")
    public Map<String, Object> criarTemplate(@RequestBody Map<String, Object> t) {
        return service.salvarTemplate(null, t);
    }

    @PutMapping("/bff/contratos/templates/{id}")
    @PreAuthorize("@rbac.can('contratos/templates','edit')")
    public Map<String, Object> atualizarTemplate(@PathVariable UUID id, @RequestBody Map<String, Object> t) {
        return service.salvarTemplate(id, t);
    }

    @DeleteMapping("/bff/contratos/templates/{id}")
    @PreAuthorize("@rbac.can('contratos/templates','delete')")
    public void excluirTemplate(@PathVariable UUID id) {
        service.excluirTemplate(id);
    }

    @PostMapping("/bff/contratos/templates/{id}/duplicar")
    @PreAuthorize("@rbac.can('contratos/templates','create')")
    public Map<String, Object> duplicar(@PathVariable UUID id, @RequestBody NomeRequest r) {
        return service.duplicar(id, r.name());
    }

    @PostMapping("/bff/contratos/templates/{id}/versao")
    @PreAuthorize("@rbac.can('contratos/templates','edit')")
    public Map<String, Object> versao(@PathVariable UUID id) {
        return service.novaVersao(id);
    }

    @PostMapping("/bff/contratos/templates/validacao")
    @PreAuthorize(TPL_VIEW)
    public Map<String, Object> validar(@RequestBody Map<String, Object> t) {
        Object id = t.get("template_id");
        UUID uuid = null;
        try {
            uuid = id == null || String.valueOf(id).isBlank() ? null : UUID.fromString(String.valueOf(id));
        } catch (IllegalArgumentException ignored) {
            // template novo
        }
        return service.validarTemplate(t, uuid);
    }

    @PostMapping("/bff/contratos/templates/ia/risco")
    @PreAuthorize(TPL_VIEW)
    public Map<String, Object> risco(@RequestBody Map<String, Object> t) {
        return service.analisarRisco(t);
    }

    @PostMapping("/bff/contratos/templates/ia/texto")
    @PreAuthorize(TPL_EDIT)
    public Map<String, Object> texto(@RequestBody Map<String, Object> t) {
        return service.gerarTexto(t);
    }
}
