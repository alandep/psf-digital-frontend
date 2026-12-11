package com.eip.modules.export.adapter.in.bff;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.export.application.ExportacaoPainelService;
import com.eip.modules.export.application.ExportacaoPainelService.Validacao;
import com.eip.modules.export.domain.port.in.CriarExportacaoUseCase.CriarExportacaoCommand;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.web.RespostaPreenchimentoIa;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

/**
 * Gerenciar Exportacoes (lista consolidada, painel, validacao, assistente) e Nova Exportacao (gravacao completa do
 * stepper, Preencher com IA). Contrato: docs/rodada9-contracts.md.
 */
@RestController
@RequestMapping("/bff/exportacoes")
public class ExportacaoPainelBffController {

    private final ExportacaoPainelService service;

    public ExportacaoPainelBffController(ExportacaoPainelService service) {
        this.service = service;
    }

    /** Corpo da gravacao completa: agregado + campos de tela ({@code detalhes}). */
    public record SalvarRequest(UUID customerId, UUID legalEntityId, String destinationCountry, String incoterm,
            String currency, @NotEmpty @Valid List<CriarExportacaoRequest.ItemRequest> itens, BigDecimal totalCost,
            Map<String, Object> detalhes, String origem) {

        CriarExportacaoCommand toCommand() {
            return new CriarExportacaoRequest(customerId, legalEntityId, destinationCountry, incoterm, currency, itens,
                    totalCost).toCommand();
        }
    }

    public record PerguntaRequest(String pergunta, UUID exportId) {
    }

    public record TextoRequest(String texto) {
    }

    @GetMapping("/painel/lista")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','view')")
    public List<Map<String, Object>> lista() {
        return service.lista();
    }

    @GetMapping("/painel")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','view')")
    public Map<String, Object> painel() {
        return service.painel();
    }

    @GetMapping("/{id}/completa")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','view')")
    public Map<String, Object> detalhe(@PathVariable UUID id) {
        return service.detalhe(id);
    }

    @GetMapping("/{id}/validacao")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','view')")
    public Validacao validar(@PathVariable UUID id) {
        return service.validar(id);
    }

    @PostMapping("/completa")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','create')")
    public Map<String, Object> criar(@Valid @RequestBody SalvarRequest r) {
        return service.salvar(null, r.toCommand(), r.detalhes(), r.origem());
    }

    @PutMapping("/{id}/completa")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','edit')")
    public Map<String, Object> atualizar(@PathVariable UUID id, @Valid @RequestBody SalvarRequest r) {
        return service.salvar(id, r.toCommand(), r.detalhes(), r.origem());
    }

    @PostMapping("/assistente")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','view')")
    public Map<String, Object> assistente(@RequestBody PerguntaRequest r) {
        return service.assistente(r.pergunta(), r.exportId());
    }

    @PostMapping("/ia/texto")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','create')")
    public RespostaPreenchimentoIa preencherPorTexto(@RequestBody TextoRequest r) {
        return service.preencherPorTexto(r.texto());
    }

    @PostMapping("/ia/documento")
    @PreAuthorize("@rbac.can('exportacoes/gerenciar','create')")
    public RespostaPreenchimentoIa preencherPorDocumento(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CamposInvalidosException(Map.of("file", "Arquivo ausente ou vazio"));
        }
        try {
            return service.preencherPorDocumento(file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new CamposInvalidosException(Map.of("file", "Falha ao ler o arquivo"));
        }
    }
}
