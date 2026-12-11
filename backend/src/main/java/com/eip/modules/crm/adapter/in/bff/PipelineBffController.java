package com.eip.modules.crm.adapter.in.bff;

import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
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

import com.eip.modules.crm.application.OportunidadePipelineService;
import com.eip.modules.crm.application.OportunidadePipelineService.Entrada;
import com.eip.modules.crm.application.OportunidadePipelineService.Filtro;
import com.eip.modules.crm.application.OportunidadePipelineService.Resumo;
import com.eip.modules.crm.domain.port.out.OportunidadePipelinePort.Linha;
import com.eip.modules.crm.domain.port.out.OportunidadePipelinePort.Opcao;
import com.eip.platform.reporting.ArquivoTabela;
import com.eip.platform.web.RespostaPreenchimentoIa;

import lombok.RequiredArgsConstructor;

/** Oportunidades / pipeline (docs/contatos-oportunidades-contract.md). RBAC {@code clientes/oportunidades}. */
@RestController
@RequestMapping("/bff/clientes/oportunidades")
@RequiredArgsConstructor
public class PipelineBffController {

    static final String VIEW = "@rbac.can('clientes/oportunidades','view')";
    static final String CREATE = "@rbac.can('clientes/oportunidades','create')";
    static final String EDIT = "@rbac.can('clientes/oportunidades','edit')";
    static final String DELETE = "@rbac.can('clientes/oportunidades','delete')";
    static final String EXPORT = "@rbac.can('clientes/oportunidades','export')";
    private static final Map<String, String> ROTULO = Map.of("PROSPECCAO", "Prospec\u00e7\u00e3o", "QUALIFICACAO",
            "Qualifica\u00e7\u00e3o", "PROPOSTA", "Proposta", "NEGOCIACAO", "Negocia\u00e7\u00e3o", "GANHA", "Ganho",
            "PERDIDA", "Perdido");

    private final OportunidadePipelineService service;

    public record OpcaoDTO(String value, String nome, String codigo) {
    }

    public record MoverDTO(String estagio, String motivoPerda, Long version) {
    }

    public record TextoDTO(String texto) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public List<Linha> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String estagio,
            @RequestParam(required = false) UUID responsavelId, @RequestParam(required = false) UUID clienteId) {
        return service.listar(new Filtro(q, estagio, responsavelId, clienteId));
    }

    @GetMapping("/resumo")
    @PreAuthorize(VIEW)
    public Resumo resumo(@RequestParam(required = false) String q, @RequestParam(required = false) String estagio,
            @RequestParam(required = false) UUID responsavelId, @RequestParam(required = false) UUID clienteId) {
        return service.resumo(new Filtro(q, estagio, responsavelId, clienteId));
    }

    @GetMapping("/opcoes")
    @PreAuthorize(VIEW)
    public Map<String, List<OpcaoDTO>> opcoes() {
        Map<String, List<Opcao>> o = service.opcoes();
        return Map.of("clientes", dto(o.get("clientes")), "responsaveis", dto(o.get("responsaveis")), "produtos",
                dto(o.get("produtos")));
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

    @PostMapping("/{id}/estagio")
    @PreAuthorize(EDIT)
    public Linha mover(@PathVariable UUID id, @RequestBody MoverDTO body) {
        return service.mover(id, body == null ? null : body.estagio(), body == null ? null : body.motivoPerda(),
                body == null ? null : body.version());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize(DELETE)
    public void remover(@PathVariable UUID id) {
        service.remover(id);
    }

    @PostMapping("/ia/texto")
    @PreAuthorize(CREATE)
    public RespostaPreenchimentoIa texto(@RequestBody TextoDTO body) {
        return service.preencherPorTexto(body == null ? null : body.texto());
    }

    @GetMapping("/relatorio.{tipo:csv|pdf}")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> relatorio(@PathVariable String tipo, @RequestParam(required = false) String q,
            @RequestParam(required = false) String estagio, @RequestParam(required = false) UUID responsavelId,
            @RequestParam(required = false) UUID clienteId) {
        Filtro f = new Filtro(q, estagio, responsavelId, clienteId);
        DateTimeFormatter d = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        NumberFormat n = NumberFormat.getNumberInstance(Locale.forLanguageTag("pt-BR"));
        n.setMinimumFractionDigits(2);
        n.setMaximumFractionDigits(2);
        List<String> cab = List.of("T\u00edtulo", "Cliente", "Valor", "Moeda", "Probabilidade (%)", "Est\u00e1gio",
                "Previs\u00e3o", "Respons\u00e1vel", "Produto");
        List<List<String>> linhas = service.listar(f).stream().map(o -> List.of(nv(o.titulo()), nv(o.clienteNome()),
                o.valor() == null ? "" : n.format(o.valor()), nv(o.moeda()),
                o.probabilidade() == null ? "" : String.valueOf(o.probabilidade()), ROTULO.getOrDefault(o.estagio(), o.estagio()),
                o.fechamentoPrevisto() == null ? "" : o.fechamentoPrevisto().format(d), nv(o.responsavelNome()),
                nv(o.produtoNome()))).toList();
        if ("csv".equals(tipo)) {
            return ArquivoTabela.csv("oportunidades", cab, linhas);
        }
        Resumo r = service.resumo(f);
        return ArquivoTabela.pdf("oportunidades", "Oportunidades", List.of("Oportunidades: " + r.total(),
                "Pipeline aberto (USD): " + n.format(r.pipelineAbertoUsd()),
                "Previs\u00e3o ponderada (USD): " + n.format(r.previsaoPonderadaUsd()),
                "Convers\u00e3o: " + (r.taxaConversao() == null ? "sem dados" : r.taxaConversao() + "%")), cab, linhas);
    }

    private static List<OpcaoDTO> dto(List<Opcao> l) {
        return l.stream().map(o -> new OpcaoDTO(o.id().toString(), o.nome(), o.codigo())).toList();
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
