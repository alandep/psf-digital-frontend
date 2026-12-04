package com.eip.modules.logistics.adapter.in.bff;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.DocumentacaoDetalheDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.DocumentacaoDetalheDTO.DocumentoVinculadoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.DocumentacaoInput;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.GerarDocumentosResultadoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.GerarDocumentosResultadoDTO.DocumentoGeradoDTO;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.GerarDocumentosResultadoDTO.OmitidoDTO;
import com.eip.modules.logistics.application.EmbarqueDocumentacaoService;
import com.eip.modules.logistics.application.EmbarqueDocumentacaoService.DocumentoGerado;
import com.eip.modules.logistics.application.EmbarqueDocumentacaoService.Resultado;
import com.eip.modules.logistics.application.EmbarqueDocumentacaoService.Visao;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.EmbarqueDocumentacaoPort.Vinculos;

import lombok.RequiredArgsConstructor;

/** Aba Documentacao do embarque: vinculos com o Customs e "Gerar Documentos" (somente rascunhos). */
@RestController
@RequestMapping("/bff/logistica/embarques/{id}")
@RequiredArgsConstructor
public class EmbarqueDocumentacaoBffController {

    private final EmbarqueDocumentacaoService service;

    @GetMapping("/documentacao")
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public DocumentacaoDetalheDTO obter(@PathVariable UUID id) {
        return toDto(service.obter(id));
    }

    @PutMapping("/documentacao")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public DocumentacaoDetalheDTO vincular(@PathVariable UUID id, @RequestBody DocumentacaoInput input) {
        return toDto(service.vincular(id, toVinculos(input)));
    }

    @PostMapping("/gerar-documentos")
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public GerarDocumentosResultadoDTO gerarDocumentos(@PathVariable UUID id) {
        return toDto(service.gerar(id));
    }

    private static Vinculos toVinculos(DocumentacaoInput in) {
        List<FieldIssue> erros = new ArrayList<>();
        Vinculos v = new Vinculos(
                uuid(erros, "dueId", in.dueId()),
                uuid(erros, "reId", in.reId()),
                uuid(erros, "invoiceId", in.invoiceId()),
                uuid(erros, "packingListId", in.packingListId()),
                uuid(erros, "certificateId", in.certificateId()),
                uuid(erros, "billOfLadingId", in.billOfLadingId()));
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        return v;
    }

    private static UUID uuid(List<FieldIssue> erros, String campo, String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(valor.trim());
        } catch (IllegalArgumentException ex) {
            erros.add(new FieldIssue(campo, "Identificador inv\u00e1lido"));
            return null;
        }
    }

    private static DocumentacaoDetalheDTO toDto(Visao v) {
        Vinculos x = v.vinculos();
        List<DocumentoVinculadoDTO> docs = v.documentos().stream()
                .map(d -> new DocumentoVinculadoDTO(d.tipo().name(), str(d.id()), d.numero(), d.status(),
                        d.vigencia()))
                .toList();
        return new DocumentacaoDetalheDTO(str(x.dueId()), str(x.reId()), str(x.invoiceId()),
                str(x.packingListId()), str(x.certificateId()), str(x.billOfLadingId()),
                v.documentosObrigatorios(), v.documentosPresentes(), docs);
    }

    private static GerarDocumentosResultadoDTO toDto(Resultado r) {
        return new GerarDocumentosResultadoDTO(
                r.criados().stream().map(EmbarqueDocumentacaoBffController::toGeradoDto).toList(),
                r.reutilizados().stream().map(EmbarqueDocumentacaoBffController::toGeradoDto).toList(),
                r.omitidos().stream()
                        .map(o -> new OmitidoDTO(o.documento().name(), o.camposFaltantes())).toList());
    }

    private static DocumentoGeradoDTO toGeradoDto(DocumentoGerado d) {
        return new DocumentoGeradoDTO(d.tipo().name(), str(d.id()), d.numero(), d.status());
    }

    private static String str(UUID id) {
        return id == null ? null : id.toString();
    }
}
