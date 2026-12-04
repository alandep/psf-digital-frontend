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

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.ArquivoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.ArquivoDownloadDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.EmbarqueDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.OcrAplicarInput;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.OcrResultadoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.OcrSugestaoDTO;
import com.eip.modules.logistics.application.EmbarqueArquivoService;
import com.eip.modules.logistics.application.EmbarqueArquivoService.ArquivoView;
import com.eip.modules.logistics.application.EmbarqueArquivoService.OcrView;
import com.eip.modules.logistics.domain.model.LogisticsException;

import lombok.RequiredArgsConstructor;

/** Anexos do embarque, download por URL assinada e OCR com aplicacao explicita (contrato 5.3). */
@RestController
@RequestMapping("/bff/logistica/embarques/{id}/arquivos")
@RequiredArgsConstructor
public class EmbarqueArquivoBffController {

    private final EmbarqueArquivoService service;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public ArquivoDTO anexar(@PathVariable UUID id, @RequestParam(value = "docKind", required = false) String docKind,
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
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public List<ArquivoDTO> listar(@PathVariable UUID id) {
        return service.listar(id).stream().map(EmbarqueArquivoBffController::toDto).toList();
    }

    @GetMapping("/{arquivoId}/download")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public ArquivoDownloadDTO download(@PathVariable UUID id, @PathVariable UUID arquivoId) {
        var d = service.download(id, arquivoId);
        return new ArquivoDownloadDTO(d.url(), d.expiresAt());
    }

    @PostMapping("/{arquivoId}/ocr")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public OcrResultadoDTO ocr(@PathVariable UUID id, @PathVariable UUID arquivoId) {
        OcrView v = service.extrair(id, arquivoId);
        return new OcrResultadoDTO(v.arquivoId(), v.docKind(), v.ocrDisponivel(), v.score(), v.needsReview(),
                v.discrepancias(), v.sugestoes().stream()
                        .map(s -> new OcrSugestaoDTO(s.campo(), s.valorAtual(), s.valorSugerido(), s.confianca()))
                        .toList());
    }

    @PostMapping("/{arquivoId}/ocr/aplicar")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public EmbarqueDTO aplicar(@PathVariable UUID id, @PathVariable UUID arquivoId,
            @RequestBody OcrAplicarInput input) {
        return EmbarqueListaMapper.toDto(service.aplicarOcr(id, arquivoId, input == null ? null : input.campos()));
    }

    private static ArquivoDTO toDto(ArquivoView v) {
        return new ArquivoDTO(v.id(), v.embarqueId(), v.docKind(), v.fileName(), v.mime(), v.sizeBytes(),
                v.uploadedBy(), v.uploadedAt(), v.ocrExecutado());
    }
}
