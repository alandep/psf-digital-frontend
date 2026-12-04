package com.eip.modules.logistics.adapter.in.bff;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.application.EmbarqueStatusOficialService;
import com.eip.modules.logistics.application.EmbarqueStatusOficialService.Item;
import com.eip.modules.logistics.application.EmbarqueStatusOficialService.Visao;

import lombok.RequiredArgsConstructor;

/** "Consultar status oficial": leitura de DU-E, LPCO e PTAX (somente GET; nao escreve em orgao). */
@RestController
@RequestMapping("/bff/logistica/embarques/{id}/status-oficial")
@RequiredArgsConstructor
public class EmbarqueStatusOficialBffController {

    private final EmbarqueStatusOficialService service;

    /** Item do status oficial. */
    public record ItemDTO(String kind, String status, String source, Instant queriedAt, String ambiente,
            boolean cached, String estado, String codigoErro) {
    }

    /** Resposta; Vigiagro e liberacao MAPA sao somente leitura. */
    public record StatusOficialDTO(List<ItemDTO> itens, String statusVigiagro, String liberacaoMapa) {
    }

    @GetMapping
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public StatusOficialDTO consultar(@PathVariable UUID id) {
        Visao v = service.consultar(id);
        return new StatusOficialDTO(v.itens().stream().map(EmbarqueStatusOficialBffController::toDto).toList(),
                v.statusVigiagro(), v.liberacaoMapa());
    }

    private static ItemDTO toDto(Item i) {
        return new ItemDTO(i.kind(), i.status(), i.source(), i.queriedAt(), i.ambiente(), i.cached(), i.estado(),
                i.codigoErro());
    }
}
