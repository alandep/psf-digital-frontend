package com.eip.modules.logistics.adapter.in.bff;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerDetalheDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerEntradaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerIaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerPaginaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerResumoListaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerStatusEntradaDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.OpcaoReferenciaDTO;
import com.eip.modules.logistics.application.ContainerApplicationService;
import com.eip.modules.logistics.application.ContainerApplicationService.Filtro;
import com.eip.modules.logistics.application.ContainerApplicationService.Pagina;
import com.eip.modules.logistics.application.ContainerRelatorioService;
import com.eip.modules.logistics.domain.model.ContainerSize;
import com.eip.modules.logistics.domain.model.ContainerStatus;
import com.eip.modules.logistics.domain.model.EquipmentType;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.TipoOpcao;

import lombok.RequiredArgsConstructor;

/**
 * BFF da tela Containers (docs/containers-contract.md, secao 2): lista, resumo (KPIs e chips), detalhe, cadastro,
 * edicao, mudanca de status, IA, opcoes de combos e exportacao CSV/PDF. A aba Containers do embarque continua em
 * {@code EmbarqueContainerBffController}, sobre a mesma tabela.
 */
@RestController
@RequestMapping("/bff/logistica/containers")
@RequiredArgsConstructor
public class ContainersBffController {

    private static final MediaType CSV = new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8);

    private final ContainerApplicationService service;
    private final ContainerRelatorioService relatorio;

    @GetMapping
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public ContainerPaginaDTO listar(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tamanho,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) UUID navioId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        Pagina p = service.listar(filtro(q, tamanho, tipo, navioId, status), sort, page, size);
        return new ContainerPaginaDTO(p.itens().stream().map(ContainerMapper::toResumo).toList(), p.page(),
                p.size(), p.total());
    }

    @GetMapping("/resumo")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public ContainerResumoListaDTO resumo(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tamanho,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) UUID navioId,
            @RequestParam(required = false) String status) {
        return ContainerMapper.toResumoLista(service.resumo(filtro(q, tamanho, tipo, navioId, status)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public ContainerDetalheDTO detalhe(@PathVariable UUID id) {
        return ContainerMapper.toDetalhe(service.detalhe(id), service.iaEmCache(id).orElse(null));
    }

    @GetMapping("/{id}/ia")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public ContainerIaDTO ia(@PathVariable UUID id) {
        return ContainerMapper.toIa(service.ia(id));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@rbac.can('logistica/containers','create')")
    public ContainerDetalheDTO criar(@RequestBody ContainerEntradaDTO entrada) {
        return ContainerMapper.toDetalhe(service.criar(ContainerMapper.toComando(entrada)), null);
    }

    @PutMapping("/{id}")
    @PreAuthorize("@rbac.can('logistica/containers','edit')")
    public ContainerDetalheDTO atualizar(@PathVariable UUID id, @RequestBody ContainerEntradaDTO entrada) {
        return ContainerMapper.toDetalhe(service.atualizar(id, ContainerMapper.toComando(entrada)), null);
    }

    @PostMapping("/{id}/status")
    @PreAuthorize("@rbac.can('logistica/containers','edit')")
    public ContainerDetalheDTO mudarStatus(@PathVariable UUID id, @RequestBody ContainerStatusEntradaDTO entrada) {
        return ContainerMapper.toDetalhe(service.mudarStatus(id, entrada.status(), entrada.date(), entrada.version()),
                null);
    }

    // ------------------------------------------------------------------ opcoes dos combos

    @GetMapping("/opcoes/embarques")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public List<OpcaoReferenciaDTO> opcoesEmbarques() {
        return opcoes(TipoOpcao.EMBARQUE);
    }

    @GetMapping("/opcoes/navios")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public List<OpcaoReferenciaDTO> opcoesNavios() {
        return opcoes(TipoOpcao.NAVIO);
    }

    @GetMapping("/opcoes/bls")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public List<OpcaoReferenciaDTO> opcoesBls() {
        return opcoes(TipoOpcao.BL);
    }

    @GetMapping("/opcoes/produtos")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public List<OpcaoReferenciaDTO> opcoesProdutos() {
        return opcoes(TipoOpcao.PRODUTO);
    }

    @GetMapping("/opcoes/clientes")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public List<OpcaoReferenciaDTO> opcoesClientes() {
        return opcoes(TipoOpcao.CLIENTE);
    }

    @GetMapping("/opcoes/portos")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public List<OpcaoReferenciaDTO> opcoesPortos() {
        return opcoes(TipoOpcao.PORTO);
    }

    private List<OpcaoReferenciaDTO> opcoes(TipoOpcao tipo) {
        return service.opcoes(tipo).stream().map(o -> new OpcaoReferenciaDTO(o.id().toString(), o.nome())).toList();
    }

    // ------------------------------------------------------------------ exportacao

    @GetMapping("/relatorio.csv")
    @PreAuthorize("@rbac.can('logistica/containers','export')")
    public ResponseEntity<byte[]> csv(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tamanho,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) UUID navioId,
            @RequestParam(required = false) String status) {
        return download(relatorio.csv(filtro(q, tamanho, tipo, navioId, status)), CSV, "containers.csv");
    }

    @GetMapping("/relatorio.pdf")
    @PreAuthorize("@rbac.can('logistica/containers','export')")
    public ResponseEntity<byte[]> pdf(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String tamanho,
            @RequestParam(required = false) String tipo,
            @RequestParam(required = false) UUID navioId,
            @RequestParam(required = false) String status) {
        return download(relatorio.pdf(filtro(q, tamanho, tipo, navioId, status)), MediaType.APPLICATION_PDF,
                "containers.pdf");
    }

    private static ResponseEntity<byte[]> download(byte[] body, MediaType type, String filename) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .contentType(type)
                .body(body);
    }

    // ------------------------------------------------------------------ filtros

    static Filtro filtro(String q, String tamanho, String tipo, UUID navioId, String status) {
        ContainerSize t = null;
        if (tamanho != null && !tamanho.isBlank()) {
            t = ContainerSize.fromCode(tamanho.trim()).orElseThrow(
                    () -> LogisticsException.unprocessable("VALIDATION_ERROR", "tamanho", "Tamanho inv\u00e1lido"));
        }
        EquipmentType e = null;
        if (tipo != null && !tipo.isBlank()) {
            try {
                e = EquipmentType.valueOf(tipo.trim());
            } catch (IllegalArgumentException ex) {
                throw LogisticsException.unprocessable("VALIDATION_ERROR", "tipo", "Tipo inv\u00e1lido");
            }
        }
        ContainerStatus s = null;
        if (status != null && !status.isBlank()) {
            try {
                s = ContainerStatus.valueOf(status.trim());
            } catch (IllegalArgumentException ex) {
                throw LogisticsException.unprocessable("VALIDATION_ERROR", "status", "Status inv\u00e1lido");
            }
        }
        return new Filtro(q, t, e, navioId, s);
    }
}
