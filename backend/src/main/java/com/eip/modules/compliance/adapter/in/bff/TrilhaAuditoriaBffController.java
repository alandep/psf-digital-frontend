package com.eip.modules.compliance.adapter.in.bff;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.compliance.application.TrilhaAuditoriaService;
import com.eip.modules.compliance.application.TrilhaAuditoriaService.Evento;
import com.eip.modules.compliance.application.TrilhaAuditoriaService.Filtro;
import com.eip.modules.compliance.application.TrilhaAuditoriaService.Kpis;
import com.eip.modules.compliance.domain.port.out.TrilhaAuditoriaPort.Usuario;
import com.eip.platform.reporting.ArquivoTabela;

import lombok.RequiredArgsConstructor;

/** Trilha de Auditoria (docs/configuracoes-auditoria-contract.md). RBAC {@code admin/auditoria}. Somente leitura. */
@RestController
@RequestMapping("/bff/admin/auditoria")
@RequiredArgsConstructor
public class TrilhaAuditoriaBffController {

    static final String VIEW = "@rbac.can('admin/auditoria','view')";
    static final String EXPORT = "@rbac.can('admin/auditoria','export')";
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final TrilhaAuditoriaService service;

    public record EventoDTO(String id, String origem, Instant quando, String usuarioId, String usuarioNome, String usuarioEmail,
            String acao, String acaoOriginal, String modulo, String entidade, String entidadeId, String descricao, String metodo,
            String caminho, Integer status, String ip, String userAgent, Integer duracaoMs, String correlationId, boolean critico) {
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public List<EventoDTO> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String acao,
            @RequestParam(required = false) String modulo, @RequestParam(required = false) UUID usuarioId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) Boolean critico) {
        return service.listar(new Filtro(q, acao, modulo, usuarioId, dataInicio, dataFim, critico)).stream()
                .map(TrilhaAuditoriaBffController::dto).toList();
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public Kpis kpis(@RequestParam(required = false) String q, @RequestParam(required = false) String acao,
            @RequestParam(required = false) String modulo, @RequestParam(required = false) UUID usuarioId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) Boolean critico) {
        return service.kpis(new Filtro(q, acao, modulo, usuarioId, dataInicio, dataFim, critico));
    }

    @GetMapping("/usuarios")
    @PreAuthorize(VIEW)
    public List<Usuario> usuarios() {
        return service.usuarios();
    }

    @GetMapping("/relatorio.{tipo:csv|xlsx|pdf}")
    @PreAuthorize(EXPORT)
    public ResponseEntity<byte[]> relatorio(@PathVariable String tipo, @RequestParam(required = false) String q,
            @RequestParam(required = false) String acao, @RequestParam(required = false) String modulo,
            @RequestParam(required = false) UUID usuarioId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataInicio,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dataFim,
            @RequestParam(required = false) Boolean critico) {
        DateTimeFormatter d = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss").withZone(FUSO);
        List<String> cab = List.of("Data/hora", "Usu\u00e1rio", "E-mail", "A\u00e7\u00e3o", "M\u00f3dulo", "Entidade", "ID", "Descri\u00e7\u00e3o",
                "M\u00e9todo", "Rota", "Status", "IP", "Cr\u00edtico");
        List<List<String>> linhas = service.listar(new Filtro(q, acao, modulo, usuarioId, dataInicio, dataFim, critico)).stream()
                .map(e -> {
                    var l = e.linha();
                    return List.of(d.format(l.quando()), nv(l.usuarioNome()), nv(l.usuarioEmail()), e.acao(), e.modulo(),
                            nv(l.tipoRecurso()), nv(l.entidadeId()), nv(l.descricao() == null ? l.acaoBruta() : l.descricao()),
                            nv(l.metodo()), nv(l.caminho()), l.status() == null ? "" : String.valueOf(l.status()), nv(l.ip()),
                            e.critico() ? "Sim" : "N\u00e3o");
                }).toList();
        return switch (tipo) {
            case "xlsx" -> ArquivoTabela.xlsx("trilha-auditoria", "Auditoria", cab, linhas);
            case "csv" -> ArquivoTabela.csv("trilha-auditoria", cab, linhas);
            default -> ArquivoTabela.pdf("trilha-auditoria", "Trilha de Auditoria", List.of("Eventos: " + linhas.size()), cab, linhas);
        };
    }

    private static EventoDTO dto(Evento e) {
        var l = e.linha();
        return new EventoDTO(l.id(), l.origem(), l.quando(), l.usuarioId() == null ? null : l.usuarioId().toString(), l.usuarioNome(),
                l.usuarioEmail(), e.acao(), l.acaoBruta(), e.modulo(), l.tipoRecurso(), l.entidadeId(),
                l.descricao() == null ? l.acaoBruta() : l.descricao(), l.metodo(), l.caminho(), l.status(), l.ip(), l.userAgent(),
                l.duracaoMs(), l.correlationId(), e.critico());
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
