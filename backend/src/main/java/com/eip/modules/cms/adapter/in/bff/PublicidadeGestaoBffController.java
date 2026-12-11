package com.eip.modules.cms.adapter.in.bff;

import com.eip.modules.cms.application.PublicidadeGestaoService;
import com.eip.modules.cms.application.PublicidadeGestaoService.CampanhaView;
import com.eip.modules.cms.domain.port.out.PublicidadeGestaoPort.Anunciante;
import com.eip.modules.cms.domain.port.out.PublicidadeGestaoPort.DadosAnunciante;
import com.eip.modules.cms.domain.port.out.PublicidadeGestaoPort.DadosCampanha;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.web.RespostaPreenchimentoIa;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.net.URI;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Gestao de publicidade (Super Admin) e entrega publica dos anuncios PATROCINADOS. */
@RestController
@RequiredArgsConstructor
public class PublicidadeGestaoBffController {

    private static final String BASE = "/bff/cms/publicidade/gestao";
    private static final String VIEW = "@rbac.can('super-admin/publicidade','view')";
    private static final String EDIT = "@rbac.can('super-admin/publicidade','edit')";
    private static final String CREATE = "@rbac.can('super-admin/publicidade','create')";
    private final PublicidadeGestaoService service;

    public record StatusRequest(boolean ativo) {
    }

    public record CriativoRequest(UUID anuncianteId, String briefing, String posicionamento) {
    }

    public record AnuncioPublico(UUID id, String anunciante, String titulo, String descricao, String cta, String url, String selo) {
    }

    @GetMapping(BASE)
    @PreAuthorize(VIEW)
    public PublicidadeGestaoService.Painel painel() {
        return service.painel();
    }

    @PostMapping(BASE + "/anunciantes")
    @PreAuthorize(CREATE)
    public Anunciante criarAnunciante(@RequestBody DadosAnunciante d) {
        return service.salvarAnunciante(null, d);
    }

    @PutMapping(BASE + "/anunciantes/{id}")
    @PreAuthorize(EDIT)
    public Anunciante atualizarAnunciante(@PathVariable UUID id, @RequestBody DadosAnunciante d) {
        return service.salvarAnunciante(id, d);
    }

    @PostMapping(BASE + "/anunciantes/{id}/status")
    @PreAuthorize(EDIT)
    public Anunciante statusAnunciante(@PathVariable UUID id, @RequestBody StatusRequest req) {
        return service.alterarStatusAnunciante(id, req.ativo());
    }

    @PostMapping(value = BASE + "/anunciantes/ia/documento", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(CREATE)
    public RespostaPreenchimentoIa ocrAnunciante(@RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CamposInvalidosException(Map.of("file", "Arquivo ausente ou vazio"));
        }
        try {
            return service.preencherAnunciante(file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new CamposInvalidosException(Map.of("file", "Falha ao ler o arquivo"));
        }
    }

    @PostMapping(BASE + "/campanhas")
    @PreAuthorize(CREATE)
    public CampanhaView criarCampanha(@RequestBody DadosCampanha d) {
        return service.salvarCampanha(null, d);
    }

    @PutMapping(BASE + "/campanhas/{id}")
    @PreAuthorize(EDIT)
    public CampanhaView atualizarCampanha(@PathVariable UUID id, @RequestBody DadosCampanha d) {
        return service.salvarCampanha(id, d);
    }

    @PostMapping(BASE + "/campanhas/{id}/{acao:enviar|ativar|pausar|encerrar}")
    @PreAuthorize(EDIT)
    public CampanhaView acao(@PathVariable UUID id, @PathVariable String acao) {
        return service.acao(id, acao);
    }

    @PostMapping(BASE + "/campanhas/ia/criativo")
    @PreAuthorize(CREATE)
    public PublicidadeGestaoService.Criativo criativo(@RequestBody CriativoRequest req) {
        return service.gerarCriativo(req.anuncianteId(), req.briefing(), req.posicionamento());
    }

    // ------------------------------------------------------------------ publico

    @GetMapping("/bff/public/anuncios")
    public ResponseEntity<AnuncioPublico> anuncio(@RequestParam String posicionamento, HttpServletRequest req) {
        return service.servir(posicionamento, visitante(req))
                .map(a -> ResponseEntity.ok(new AnuncioPublico(a.id(), a.anunciante(), a.titulo(), a.descricao(),
                        a.cta() == null ? "Saiba mais" : a.cta(), "/bff/public/anuncios/" + a.id() + "/clique", "PATROCINADO")))
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/bff/public/anuncios/{id}/clique")
    public ResponseEntity<Void> clique(@PathVariable UUID id, HttpServletRequest req) {
        String destino = service.clicar(id, visitante(req)).orElse("/");
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(destino))
                .header("Cache-Control", "no-store").header("Referrer-Policy", "no-referrer").build();
    }

    private static String visitante(HttpServletRequest req) {
        String fwd = req.getHeader("X-Forwarded-For");
        String ip = fwd != null && !fwd.isBlank() ? fwd.split(",")[0].trim() : req.getRemoteAddr();
        String ua = req.getHeader("User-Agent");
        return ip + "|" + (ua == null ? 0 : ua.hashCode());
    }
}
