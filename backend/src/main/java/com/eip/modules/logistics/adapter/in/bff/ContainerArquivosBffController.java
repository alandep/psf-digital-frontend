package com.eip.modules.logistics.adapter.in.bff;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerArquivoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerArquivoDownloadDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerDetalheDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerOcrAplicarDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerOcrResultadoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.container.ContainerOcrSugestaoDTO;
import com.eip.modules.logistics.application.ContainerArquivoService;
import com.eip.modules.logistics.application.ContainerArquivoService.ArquivoView;
import com.eip.modules.logistics.application.EmbarqueArquivoService.OcrView;
import com.eip.modules.logistics.domain.model.LogisticsException;

import lombok.RequiredArgsConstructor;

/** Anexos do container, download por URL assinada e OCR com aplicacao explicita (docs/containers-contract.md). */
@RestController
@RequestMapping("/bff/logistica/containers/{id}/arquivos")
@RequiredArgsConstructor
public class ContainerArquivosBffController {

    private final ContainerArquivoService service;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@rbac.can('logistica/containers','edit')")
    public ContainerArquivoDTO anexar(@PathVariable UUID id,
            @RequestParam(value = "docKind", required = false) String docKind,
            @RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "file", "Arquivo ausente ou vazio.");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "file", "Falha ao ler o arquivo enviado.");
        }
        return toDto(service.anexar(id, docKind, file.getOriginalFilename(), bytes));
    }

    @GetMapping
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public List<ContainerArquivoDTO> listar(@PathVariable UUID id) {
        return service.listar(id).stream().map(ContainerArquivosBffController::toDto).toList();
    }

    @GetMapping("/{arquivoId}/download")
    @PreAuthorize("@rbac.can('logistica/containers','view')")
    public ContainerArquivoDownloadDTO download(@PathVariable UUID id, @PathVariable UUID arquivoId) {
        var d = service.download(id, arquivoId);
        return new ContainerArquivoDownloadDTO(d.url(), d.expiresAt() == null ? null : d.expiresAt().toInstant());
    }

    @PostMapping("/{arquivoId}/ocr")
    @PreAuthorize("@rbac.can('logistica/containers','edit')")
    public ContainerOcrResultadoDTO ocr(@PathVariable UUID id, @PathVariable UUID arquivoId) {
        OcrView v = service.extrair(id, arquivoId);
        return new ContainerOcrResultadoDTO(v.arquivoId().toString(), v.docKind(), v.ocrDisponivel(), v.score(),
                v.needsReview(), v.discrepancias(), v.sugestoes().stream()
                        .map(s -> new ContainerOcrSugestaoDTO(s.campo(), s.valorAtual(), s.valorSugerido(),
                                s.confianca()))
                        .toList());
    }

    @PostMapping("/{arquivoId}/ocr/aplicar")
    @PreAuthorize("@rbac.can('logistica/containers','edit')")
    public ContainerDetalheDTO aplicar(@PathVariable UUID id, @PathVariable UUID arquivoId,
            @RequestBody ContainerOcrAplicarDTO input) {
        return ContainerMapper.toDetalhe(
                service.aplicarOcr(id, arquivoId, input == null ? null : input.campos()), null);
    }

    private static ContainerArquivoDTO toDto(ArquivoView v) {
        return new ContainerArquivoDTO(v.id().toString(), v.containerId().toString(), v.docKind(), v.fileName(),
                v.mime(), v.sizeBytes(), v.uploadedBy() == null ? null : v.uploadedBy().toString(),
                v.uploadedAt() == null ? null : v.uploadedAt().toInstant(), v.ocrExecutado());
    }
}
