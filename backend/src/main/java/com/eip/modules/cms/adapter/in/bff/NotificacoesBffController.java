package com.eip.modules.cms.adapter.in.bff;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.cms.application.NotificacaoCentroService;
import com.eip.modules.cms.application.NotificacaoCentroService.Filtro;
import com.eip.modules.cms.application.NotificacaoCentroService.Kpis;
import com.eip.modules.cms.domain.port.out.NotificacaoCentroPort.Linha;

import lombok.RequiredArgsConstructor;

/**
 * Central de Notificacoes (docs/notificacoes-contract.md). RBAC {@code notificacoes/centro}. O sino do cabecalho usa
 * {@code /recentes} e {@code /nao-lidas}.
 */
@RestController
@RequestMapping("/bff/notificacoes")
@RequiredArgsConstructor
public class NotificacoesBffController {

    static final String VIEW = "@rbac.can('notificacoes/centro','view')";
    static final String EDIT = "@rbac.can('notificacoes/centro','edit')";

    private final NotificacaoCentroService service;

    public record UnreadCount(long count) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public List<Linha> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String canal,
            @RequestParam(required = false) String prioridade, @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String status) {
        return service.listar(new Filtro(q, canal, prioridade, categoria, status));
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public Kpis kpis() {
        return service.kpis();
    }

    @GetMapping("/recentes")
    @PreAuthorize(VIEW)
    public List<Linha> recentes(@RequestParam(defaultValue = "5") int limite) {
        return service.recentes(limite);
    }

    @GetMapping("/nao-lidas")
    @PreAuthorize(VIEW)
    public UnreadCount naoLidas() {
        return new UnreadCount(service.naoLidas());
    }

    @PostMapping("/{id}/lida")
    @PreAuthorize(EDIT)
    public void marcarLida(@PathVariable UUID id) {
        service.marcar(id, true);
    }

    @PostMapping("/{id}/nao-lida")
    @PreAuthorize(EDIT)
    public void marcarNaoLida(@PathVariable UUID id) {
        service.marcar(id, false);
    }

    @PostMapping("/lidas")
    @PreAuthorize(EDIT)
    public Map<String, Integer> marcarTodasLidas() {
        return Map.of("marcadas", service.marcarTodas());
    }
}
