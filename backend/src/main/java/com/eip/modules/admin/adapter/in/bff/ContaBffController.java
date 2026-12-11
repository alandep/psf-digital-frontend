package com.eip.modules.admin.adapter.in.bff;

import com.eip.modules.admin.application.ContaService;
import com.eip.platform.error.CamposInvalidosException;
import java.io.IOException;
import java.net.URI;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Meu Perfil: o proprio usuario autenticado (sem RBAC de tela). */
@RestController
@RequestMapping("/bff/conta")
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class ContaBffController {

    private final ContaService service;

    public record SenhaRequest(String atual, String nova, String confirmacao) {
    }

    @GetMapping("/perfil")
    public ContaService.Perfil perfil() {
        return service.perfil();
    }

    @PutMapping("/perfil")
    public ContaService.Perfil salvar(@RequestBody ContaService.DadosPerfil d) {
        return service.salvar(d);
    }

    @PostMapping(value = "/foto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ContaService.Perfil foto(@RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CamposInvalidosException(Map.of("file", "Selecione uma imagem"));
        }
        try {
            service.salvarFoto(file.getBytes());
        } catch (IOException e) {
            throw new CamposInvalidosException(Map.of("file", "Falha ao ler a imagem"));
        }
        return service.perfil();
    }

    @DeleteMapping("/foto")
    public ContaService.Perfil removerFoto() {
        service.removerFoto();
        return service.perfil();
    }

    /** Redireciona para a URL assinada (curta) da foto no Cloud Storage; 204 sem foto. */
    @GetMapping("/foto")
    public ResponseEntity<Void> verFoto() {
        return service.urlFoto().map(u -> ResponseEntity.status(HttpStatus.FOUND).location(URI.create(u))
                .header("Cache-Control", "private, max-age=300").<Void>build()).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/senha")
    public void senha(@RequestBody SenhaRequest req) {
        service.trocarSenha(req.atual(), req.nova(), req.confirmacao());
    }
}
