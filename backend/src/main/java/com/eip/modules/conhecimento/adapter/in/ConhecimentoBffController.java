package com.eip.modules.conhecimento.adapter.in;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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

import com.eip.modules.conhecimento.application.ConhecimentoService;
import com.eip.modules.conhecimento.application.ConhecimentoService.Detalhe;
import com.eip.modules.conhecimento.application.ConhecimentoService.Entrada;
import com.eip.modules.conhecimento.application.ConhecimentoService.Item;
import com.eip.modules.conhecimento.application.ConhecimentoService.Kpis;
import com.eip.modules.conhecimento.application.ConhecimentoService.Rascunho;
import com.eip.modules.conhecimento.application.ConhecimentoService.Resposta;
import com.eip.modules.conhecimento.domain.ConhecimentoPort.Artigo;

import lombok.RequiredArgsConstructor;

/** Central de Conhecimento (docs/conhecimento-contract.md). RBAC {@code conhecimento/centro}. */
@RestController
@RequestMapping("/bff/conhecimento")
@RequiredArgsConstructor
public class ConhecimentoBffController {

    static final String VIEW = "@rbac.can('conhecimento/centro','view')";
    static final String CREATE = "@rbac.can('conhecimento/centro','create')";
    static final String EDIT = "@rbac.can('conhecimento/centro','edit')";
    static final String DELETE = "@rbac.can('conhecimento/centro','delete')";

    private final ConhecimentoService service;

    public record ArtigoDTO(String id, boolean global, String tipo, String titulo, String resumo, String nivel, String autor,
            List<String> tags, String videoUrl, String rota, String origem, long views, double rating, long avaliacoes,
            long version, Instant atualizadoEm) {
    }

    public record DetalheDTO(ArtigoDTO artigo, String conteudo, Integer minhaNota, List<ArtigoDTO> relacionados) {
    }

    public record DestaquesDTO(List<ArtigoDTO> maisAcessados, List<ArtigoDTO> recentes) {
    }

    public record NotaDTO(Integer nota) {
    }

    public record PerguntaDTO(String pergunta) {
    }

    public record TemaDTO(String tema, String tipo) {
    }

    @GetMapping("/artigos")
    @PreAuthorize(VIEW)
    public List<ArtigoDTO> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String tipo,
            @RequestParam(required = false) String nivel) {
        return service.listar(q, tipo, nivel).stream().map(ConhecimentoBffController::dto).toList();
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public Kpis kpis() {
        return service.kpis();
    }

    @GetMapping("/destaques")
    @PreAuthorize(VIEW)
    public DestaquesDTO destaques() {
        var d = service.destaques();
        return new DestaquesDTO(d.maisAcessados().stream().map(ConhecimentoBffController::dto).toList(),
                d.recentes().stream().map(ConhecimentoBffController::dto).toList());
    }

    @GetMapping("/artigos/{id}")
    @PreAuthorize(VIEW)
    public DetalheDTO abrir(@PathVariable UUID id) {
        Detalhe d = service.abrir(id);
        return new DetalheDTO(dto(d.item()), d.item().artigo().conteudo(), d.minhaNota(),
                d.relacionados().stream().map(ConhecimentoBffController::dto).toList());
    }

    @PostMapping("/artigos/{id}/avaliacao")
    @PreAuthorize(VIEW)
    public void avaliar(@PathVariable UUID id, @RequestBody NotaDTO body) {
        service.avaliar(id, body == null ? null : body.nota());
    }

    @PostMapping("/artigos")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize(CREATE)
    public Artigo criar(@RequestBody Entrada body) {
        return service.criar(body);
    }

    @PutMapping("/artigos/{id}")
    @PreAuthorize(EDIT)
    public Artigo atualizar(@PathVariable UUID id, @RequestBody Entrada body) {
        return service.atualizar(id, body);
    }

    @DeleteMapping("/artigos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(DELETE)
    public void remover(@PathVariable UUID id) {
        service.remover(id);
    }

    @PostMapping("/perguntar")
    @PreAuthorize(VIEW)
    public Resposta perguntar(@RequestBody PerguntaDTO body) {
        return service.perguntar(body == null ? null : body.pergunta());
    }

    @PostMapping("/ia/rascunho")
    @PreAuthorize(CREATE)
    public Rascunho rascunho(@RequestBody TemaDTO body) {
        return service.rascunho(body == null ? null : body.tema(), body == null ? null : body.tipo());
    }

    private static ArtigoDTO dto(Item i) {
        Artigo a = i.artigo();
        return new ArtigoDTO(a.id().toString(), a.global(), a.tipo(), a.titulo(), a.resumo(), a.nivel(), a.autor(),
                a.tags() == null || a.tags().isBlank() ? List.of() : List.of(a.tags().split(",")), a.videoUrl(), a.rota(),
                a.origem(), i.estatistica().views(), i.estatistica().rating(), i.estatistica().avaliacoes(), a.version(),
                a.atualizadoEm());
    }
}
