package com.eip.modules.superadmin.adapter.in.bff;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.superadmin.application.ConvitesExperimentacaoService;
import com.eip.modules.superadmin.application.ConvitesExperimentacaoService.Detalhe;
import com.eip.modules.superadmin.application.ConvitesExperimentacaoService.Entrada;
import com.eip.modules.superadmin.application.ConvitesExperimentacaoService.Kpis;
import com.eip.modules.superadmin.domain.port.out.ConvitesPort.Convite;

import lombok.RequiredArgsConstructor;

/** Convites de Experimentação. Somente Super Admin (as chamadas são registradas pela auditoria). */
@RestController
@RequestMapping("/bff/super-admin/convites")
@RequiredArgsConstructor
public class ConvitesExperimentacaoBffController {

    private static final String VIEW = "@rbac.can('super-admin/convites','view')";
    private static final String EDIT = "@rbac.can('super-admin/convites','edit')";

    private final ConvitesExperimentacaoService service;

    /** Visão do convite para a tela (sem o hash do token). */
    public record ConviteView(UUID id, String nome, String email, String telefone, String empresa, String pais,
            String cnpj, String taxIdType, String taxId, String segmento, int diasTeste, List<String> modulos,
            java.math.BigDecimal limiteIa, java.math.BigDecimal limiteOcr, boolean dadosDemo, String observacoes,
            String status, java.time.OffsetDateTime linkValidoAte, java.time.OffsetDateTime enviadoEm, int envios,
            java.time.OffsetDateTime ativadoEm, java.time.OffsetDateTime trialFim, UUID organizationId, UUID leadId,
            java.time.OffsetDateTime revogadoEm, String motivoRevogacao, java.time.OffsetDateTime convertidoEm,
            java.time.OffsetDateTime criadoEm, long version) {

        static ConviteView de(Convite c) {
            return new ConviteView(c.id(), c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(),
                    c.taxIdType(), c.taxId(), c.segmento(), c.diasTeste(), List.copyOf(c.modulos()), c.limiteIa(),
                    c.limiteOcr(), c.dadosDemo(), c.observacoes(), c.status(), c.tokenExpiraEm(), c.enviadoEm(),
                    c.envios(), c.ativadoEm(), c.trialFim(), c.organizationId(), c.leadId(), c.revogadoEm(),
                    c.motivoRevogacao(), c.convertidoEm(), c.criadoEm(), c.version());
        }
    }

    public record DetalheView(ConviteView convite, List<com.eip.modules.superadmin.domain.port.out.ConvitesPort.Evento> eventos,
            com.eip.modules.superadmin.domain.port.out.ConvitesPort.Uso uso, int registrosDemo) {
    }

    public record CriarRequest(Entrada dados, boolean enviar) {
    }

    public record AtualizarRequest(Entrada dados, long version) {
    }

    public record MotivoRequest(String motivo) {
    }

    public record ProrrogarRequest(int dias) {
    }

    public record Opcoes(List<Integer> dias, Map<String, String> modulos, List<String> status) {
    }

    @GetMapping("/opcoes")
    @PreAuthorize(VIEW)
    public Opcoes opcoes() {
        return new Opcoes(ConvitesExperimentacaoService.DIAS, ConvitesExperimentacaoService.MODULOS,
                ConvitesExperimentacaoService.STATUS);
    }

    @GetMapping
    @PreAuthorize(VIEW)
    public List<ConviteView> listar(@RequestParam(required = false) String q,
            @RequestParam(required = false) String status) {
        return service.listar(q, status).stream().map(ConviteView::de).toList();
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public Kpis kpis() {
        return service.kpis();
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    public DetalheView detalhe(@PathVariable UUID id) {
        Detalhe d = service.detalhe(id);
        return new DetalheView(ConviteView.de(d.convite()), d.eventos(), d.uso(), d.registrosDemo());
    }

    @PostMapping
    @PreAuthorize("@rbac.can('super-admin/convites','create')")
    public ConviteView criar(@RequestBody CriarRequest req) {
        return ConviteView.de(service.criar(req == null ? null : req.dados(), req != null && req.enviar()));
    }

    @PutMapping("/{id}")
    @PreAuthorize(EDIT)
    public ConviteView atualizar(@PathVariable UUID id, @RequestBody AtualizarRequest req) {
        return ConviteView.de(service.atualizar(id, req.dados(), req.version()));
    }

    @PostMapping("/{id}/enviar")
    @PreAuthorize(EDIT)
    public ConviteView enviar(@PathVariable UUID id) {
        return ConviteView.de(service.enviar(id));
    }

    @PostMapping("/{id}/revogar")
    @PreAuthorize(EDIT)
    public ConviteView revogar(@PathVariable UUID id, @RequestBody MotivoRequest req) {
        return ConviteView.de(service.revogar(id, req == null ? null : req.motivo()));
    }

    @PostMapping("/{id}/prorrogar")
    @PreAuthorize(EDIT)
    public ConviteView prorrogar(@PathVariable UUID id, @RequestBody ProrrogarRequest req) {
        return ConviteView.de(service.prorrogar(id, req == null ? 0 : req.dias()));
    }

    @PostMapping("/{id}/dados-demo")
    @PreAuthorize(EDIT)
    public Map<String, Integer> gerarDemo(@PathVariable UUID id) {
        return Map.of("registros", service.gerarDemo(id));
    }

    @DeleteMapping("/{id}/dados-demo")
    @PreAuthorize(EDIT)
    public Map<String, Integer> removerDemo(@PathVariable UUID id) {
        return Map.of("registros", service.removerDemo(id));
    }
}
