package com.eip.modules.intelligence.adapter.in.bff;

import com.eip.modules.intelligence.application.CmsCuradoriaService;
import com.eip.modules.intelligence.domain.port.out.CmsCuradoriaPort.Item;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Curadoria do CMS Intelligence (Super Admin): painel, agendamento, rejeicao e analise por IA. */
@RestController
@RequestMapping("/bff/cms/intelligence/curadoria")
@RequiredArgsConstructor
public class CmsCuradoriaBffController {

    private final CmsCuradoriaService service;

    public record AgendarRequest(OffsetDateTime quando) {
    }

    @GetMapping
    @PreAuthorize("@rbac.can('super-admin/cms-intelligence','view')")
    public CmsCuradoriaService.Painel painel() {
        return service.painel();
    }

    @PostMapping("/{id}/agendar")
    @PreAuthorize("@rbac.can('super-admin/cms-intelligence','edit')")
    public Item agendar(@PathVariable UUID id, @RequestBody AgendarRequest req) {
        return service.agendar(id, req.quando());
    }

    @PostMapping("/{id}/rejeitar")
    @PreAuthorize("@rbac.can('super-admin/cms-intelligence','edit')")
    public Item rejeitar(@PathVariable UUID id) {
        return service.rejeitar(id);
    }

    @PostMapping("/{id}/analisar-ia")
    @PreAuthorize("@rbac.can('super-admin/cms-intelligence','edit')")
    public CmsCuradoriaService.ResultadoIa analisar(@PathVariable UUID id) {
        return service.analisar(id);
    }
}
