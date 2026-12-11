package com.eip.modules.automacao.adapter.in;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.automacao.application.AutomacaoExecutor;
import com.eip.modules.automacao.application.AutomacaoService;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;

/**
 * Webhook de entrada das regras com gatilho WEBHOOK ({@code /webhooks/**} e publico no SecurityConfig). Exige o
 * header {@code X-EIP-Token} (comparado por hash em tempo constante); corpo limitado a 64 KB. Respostas genericas para
 * nao revelar quais regras existem.
 */
@RestController
@RequestMapping("/webhooks/automacao")
public class AutomacaoWebhookController {

    private static final int MAX_CORPO = 64 * 1024;

    private final AutomacaoService service;

    public AutomacaoWebhookController(AutomacaoService service) {
        this.service = service;
    }

    @PostMapping("/{regraId}")
    public ResponseEntity<Map<String, Object>> receber(@PathVariable UUID regraId,
            @RequestHeader(value = "X-EIP-Token", required = false) String token,
            @RequestBody(required = false) String corpo) {
        if (token == null || token.isBlank()) {
            return ResponseEntity.status(401).body(Map.of("status", "UNAUTHORIZED"));
        }
        if (corpo != null && corpo.length() > MAX_CORPO) {
            return ResponseEntity.status(413).body(Map.of("status", "PAYLOAD_TOO_LARGE"));
        }
        UUID org = service.organizacaoDoWebhook(regraId).orElse(null);
        if (org == null) {
            return ResponseEntity.status(401).body(Map.of("status", "UNAUTHORIZED"));
        }
        OrganizationContextHolder.set(OrganizationContext.anonymous(OrganizationId.of(org)));
        try {
            AutomacaoExecutor.Resultado r = service.receberWebhook(org, regraId, token, corpo);
            return ResponseEntity.accepted().body(Map.of("status", r.status(), "entidades", r.entidades()));
        } catch (BusinessRuleException e) {
            return ResponseEntity.status("RULE_INACTIVE".equals(e.getCode()) ? 409 : 401)
                    .body(Map.of("status", "RULE_INACTIVE".equals(e.getCode()) ? "RULE_INACTIVE" : "UNAUTHORIZED"));
        } finally {
            OrganizationContextHolder.clear();
        }
    }
}
