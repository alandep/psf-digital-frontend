package com.eip.modules.superadmin.adapter.in.bff;

import com.eip.modules.superadmin.application.SaasLeadsService;
import com.eip.modules.superadmin.domain.port.out.SaasLeadsPort.Lead;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.reporting.ArquivoTabela;
import com.eip.platform.web.RespostaPreenchimentoIa;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Leads (CRM do SaaS) e Conversao por Canal. Somente Super Admin. */
@RestController
@RequiredArgsConstructor
public class SaasLeadsBffController {

    private static final String VIEW = "@rbac.can('super-admin/leads','view')";
    private static final String EDIT = "@rbac.can('super-admin/leads','edit')";
    private final SaasLeadsService service;

    public record LeadRequest(String nome, String empresa, String email, String telefone, String cnpj, String canal, String origem,
            String campanha, String mensagem, String notas) {
        SaasLeadsService.Novo_ novo() {
            return new SaasLeadsService.Novo_(nome, empresa, email, telefone, cnpj, canal, origem, campanha, mensagem);
        }
    }

    public record StatusRequest(String status, String motivo) {
    }

    public record TextoRequest(String texto) {
    }

    @GetMapping("/bff/super-admin/leads")
    @PreAuthorize(VIEW)
    public List<Lead> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(required = false) String canal, @RequestParam(required = false) String origem) {
        return service.listar(q, status, canal, origem);
    }

    @GetMapping("/bff/super-admin/leads/kpis")
    @PreAuthorize(VIEW)
    public SaasLeadsService.Kpis kpis() {
        return service.kpis();
    }

    @PostMapping("/bff/super-admin/leads/sincronizar")
    @PreAuthorize(EDIT)
    public SaasLeadsService.Kpis sincronizar() {
        service.sincronizar(true);
        return service.kpis();
    }

    @PostMapping("/bff/super-admin/leads")
    @PreAuthorize("@rbac.can('super-admin/leads','create')")
    public Lead criar(@RequestBody LeadRequest req) {
        return service.criar(req.novo());
    }

    @PutMapping("/bff/super-admin/leads/{id}")
    @PreAuthorize(EDIT)
    public Lead atualizar(@PathVariable UUID id, @RequestBody LeadRequest req) {
        return service.atualizar(id, req.novo(), req.notas());
    }

    @PatchMapping("/bff/super-admin/leads/{id}/status")
    @PreAuthorize(EDIT)
    public Lead status(@PathVariable UUID id, @RequestBody StatusRequest req) {
        return service.alterarStatus(id, req.status(), req.motivo());
    }

    @PostMapping("/bff/super-admin/leads/ia/texto")
    @PreAuthorize("@rbac.can('super-admin/leads','create')")
    public RespostaPreenchimentoIa iaTexto(@RequestBody TextoRequest req) {
        return service.preencherPorTexto(req == null ? null : req.texto());
    }

    @PostMapping(value = "/bff/super-admin/leads/ia/documento", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("@rbac.can('super-admin/leads','create')")
    public RespostaPreenchimentoIa iaDocumento(@RequestParam(value = "file", required = false) MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CamposInvalidosException(Map.of("file", "Arquivo ausente ou vazio"));
        }
        try {
            return service.preencherPorDocumento(file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new CamposInvalidosException(Map.of("file", "Falha ao ler o arquivo"));
        }
    }

    @GetMapping("/bff/super-admin/leads/relatorio.{tipo:csv|xlsx}")
    @PreAuthorize("@rbac.can('super-admin/leads','export')")
    public ResponseEntity<byte[]> relatorio(@PathVariable String tipo, @RequestParam(required = false) String q,
            @RequestParam(required = false) String status, @RequestParam(required = false) String canal,
            @RequestParam(required = false) String origem) {
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        List<String> cab = List.of("Nome", "Empresa", "E-mail", "Telefone", "CNPJ", "Canal", "Origem", "Status", "Criado em");
        List<List<String>> linhas = service.listar(q, status, canal, origem).stream().map(l -> List.of(nv(l.nome()), nv(l.empresa()),
                nv(l.email()), nv(l.telefone()), nv(l.cnpj()), nv(l.canal()), SaasLeadsService.rotuloOrigem(l.origem()), nv(l.status()),
                l.criadoEm() == null ? "" : f.format(l.criadoEm()))).toList();
        return "csv".equals(tipo) ? ArquivoTabela.csv("leads", cab, linhas) : ArquivoTabela.xlsx("leads", "Leads", cab, linhas);
    }

    @GetMapping("/bff/super-admin/conversao")
    @PreAuthorize("@rbac.can('super-admin/conversao','view') or @rbac.can('super-admin/leads','view')")
    public SaasLeadsService.Conversao conversao(@RequestParam(defaultValue = "0") int dias,
            @RequestParam(defaultValue = "origem") String agrupamento, @RequestParam(defaultValue = "true") boolean ia) {
        return service.conversao(dias, agrupamento, ia);
    }

    private static String nv(String s) {
        return s == null ? "" : s;
    }
}
