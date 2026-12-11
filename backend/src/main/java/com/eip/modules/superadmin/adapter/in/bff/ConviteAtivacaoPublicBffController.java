package com.eip.modules.superadmin.adapter.in.bff;

import java.time.OffsetDateTime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.superadmin.application.ConvitesExperimentacaoService;
import com.eip.modules.superadmin.application.ConvitesExperimentacaoService.Ativacao;
import com.eip.modules.superadmin.application.ConvitesExperimentacaoService.Ativado;
import com.eip.modules.superadmin.application.ConvitesExperimentacaoService.ConvitePublico;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

/**
 * Ativação pública do Convite de Experimentação (sem sessão; {@code /bff/public/**} é liberado na segurança).
 * O token de uso único vai no corpo/consulta e nunca é registrado em log.
 */
@RestController
@RequestMapping("/bff/public/convites")
@RequiredArgsConstructor
public class ConviteAtivacaoPublicBffController {

    private static final Logger log = LoggerFactory.getLogger(ConviteAtivacaoPublicBffController.class);

    private final ConvitesExperimentacaoService service;

    public record AtivarRequest(String token, Ativacao dados) {
    }

    public record AtivadoView(String email, OffsetDateTime trialFim, boolean dadosDemo) {
    }

    @GetMapping
    public ConvitePublico consultar(@RequestParam String token) {
        return service.consultarPorToken(token);
    }

    @PostMapping("/ativar")
    public AtivadoView ativar(@RequestBody AtivarRequest req, HttpServletRequest http) {
        Ativado a = service.ativar(req == null ? null : req.token(), req == null || req.dados() == null
                ? new Ativacao(null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                        false, false)
                : req.dados(), ip(http));
        if (a.dadosDemo()) {
            try {
                service.gerarDemoAposAtivacao(a.organizationId());
            } catch (RuntimeException ex) {
                log.warn("Dados demonstrativos nao gerados na ativacao (org {}): {}", a.organizationId(),
                        ex.getClass().getSimpleName());
                service.registrarFalhaDemo(a.organizationId());
            }
        }
        return new AtivadoView(a.email(), a.trialFim(), a.dadosDemo());
    }

    private static String ip(HttpServletRequest r) {
        String fwd = r.getHeader("X-Forwarded-For");
        String ip = fwd != null && !fwd.isBlank() ? fwd.split(",")[0].trim() : r.getRemoteAddr();
        return ip == null || ip.length() > 64 ? null : ip;
    }
}
