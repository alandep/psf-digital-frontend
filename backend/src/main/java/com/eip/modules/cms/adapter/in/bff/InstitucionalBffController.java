package com.eip.modules.cms.adapter.in.bff;

import com.eip.modules.cms.application.InstitucionalService;
import com.eip.modules.cms.application.InstitucionalService.DadosLink;
import com.eip.modules.cms.application.InstitucionalService.Link;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Conteudo Institucional (Super Admin): dados da empresa, Missao/Visao/Valores e links oficiais. */
@RestController
@RequestMapping("/bff/cms/institucional")
@RequiredArgsConstructor
public class InstitucionalBffController {

    private static final String VIEW = "@rbac.can('super-admin/institucional','view')";
    private static final String EDIT = "@rbac.can('super-admin/institucional','edit')";
    private final InstitucionalService service;

    public record DadosRequest(Map<String, String> dados) {
    }

    public record TextosRequest(String mission, String vision, String values) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public InstitucionalService.Painel painel() {
        return service.painel();
    }

    @PutMapping("/dados")
    @PreAuthorize(EDIT)
    public Map<String, String> salvar(@RequestBody DadosRequest req) {
        return service.salvarDados(req.dados());
    }

    @PostMapping("/textos/ia")
    @PreAuthorize(EDIT)
    public InstitucionalService.Sugestao sugerir(@RequestBody TextosRequest req) {
        return service.sugerirTextos(req.mission(), req.vision(), req.values());
    }

    @PostMapping("/links")
    @PreAuthorize(EDIT)
    public Link criar(@RequestBody DadosLink d) {
        return service.salvarLink(null, d);
    }

    @PutMapping("/links/{id}")
    @PreAuthorize(EDIT)
    public Link atualizar(@PathVariable UUID id, @RequestBody DadosLink d) {
        return service.salvarLink(id, d);
    }

    @PostMapping("/links/{id}/alternar")
    @PreAuthorize(EDIT)
    public Link alternar(@PathVariable UUID id) {
        return service.alternar(id);
    }

    @PostMapping("/links/{id}/{direcao:subir|descer}")
    @PreAuthorize(EDIT)
    public List<Link> mover(@PathVariable UUID id, @PathVariable String direcao) {
        return service.mover(id, "subir".equals(direcao));
    }

    @DeleteMapping("/links/{id}")
    @PreAuthorize(EDIT)
    public void excluir(@PathVariable UUID id) {
        service.excluir(id);
    }
}
