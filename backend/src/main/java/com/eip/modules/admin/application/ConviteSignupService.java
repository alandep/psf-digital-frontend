package com.eip.modules.admin.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.admin.TenantSignupApi.CreatedTenant;
import com.eip.modules.admin.TenantSignupApi.InvitedTenant;
import com.eip.modules.admin.domain.port.out.TenantIdentityPort;
import com.eip.modules.admin.domain.port.out.TenantIdentityPort.IdentidadeCriada;
import com.eip.modules.admin.domain.port.out.TenantIdentityPort.NovaIdentidade;
import com.eip.modules.admin.domain.port.out.TenantSubscriptionPort;
import com.eip.modules.admin.domain.port.out.TenantSubscriptionPort.InitialSubscription;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.tenant.TenantScope;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Cria o Tenant de um Convite de Experimentação. O convidado informa CPF (brasileiro) ou documento estrangeiro,
 * define a própria senha e aceita os termos. Empresa brasileira exige CNPJ válido e ainda não cadastrado;
 * estrangeira pode informar o documento fiscal local. Assinatura TRIALING sem gateway (nenhuma cobrança no Asaas),
 * com os módulos e limites do convite. O cadastro público (SignupService) não é alterado.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ConviteSignupService {

    static final Set<String> DOC_TIPOS = Set.of("PASSAPORTE", "NIF", "DOC_NACIONAL", "OUTRO");
    static final Set<String> TAX_ID_TIPOS = Set.of("VAT", "NIF", "EIN", "OUTRO");
    static final Set<Integer> DIAS = Set.of(7, 14, 30, 60, 90);
    private static final String PLANO = "BUSINESS";
    private static final String PLANO_NOME = "EIP Business";
    private static final BigDecimal VALOR = new BigDecimal("2490.00");

    private final TenantIdentityPort identidades;
    private final TenantSubscriptionPort assinaturas;
    private final PasswordEncoder passwordEncoder;
    private final TenantScope tenantScope;

    @Transactional
    public CreatedTenant criar(InvitedTenant c) {
        Map<String, String> erros = validar(c);
        String email = c.email() == null ? "" : c.email().trim().toLowerCase();
        boolean temCpf = !digitos(c.cpf()).isEmpty();
        boolean brasileira = "BR".equalsIgnoreCase(c.paisEmpresa());
        if (erros.isEmpty()) {
            if (identidades.emailEmUso(email)) {
                erros.put("email", "Já existe uma conta com este e-mail. Entre no EIP com ela.");
            } else if (temCpf && identidades.cpfEmUso(cpfHash(c.cpf()))) {
                erros.put("cpf", "Este CPF já possui uma conta no EIP. Entre no EIP com ela.");
            } else if (brasileira && identidades.cnpjEmUso(digitos(c.cnpj()))) {
                erros.put("cnpj", "Esta empresa (CNPJ) já possui uma organização no EIP. Fale com o administrador dela.");
            } else if (!brasileira && identidades.taxIdEmUso(upper(c.paisEmpresa()), c.taxId())) {
                erros.put("taxId", "Esta empresa já possui uma organização no EIP. Fale com o administrador dela.");
            }
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        IdentidadeCriada id = identidades.criar(new NovaIdentidade(c.nome().trim(), email, telefone(c.telefone()),
                temCpf ? cpfHash(c.cpf()) : null, temCpf ? null : c.docTipo(), temCpf ? null : texto(c.docNumero()),
                temCpf ? null : upper(c.docPais()), passwordEncoder.encode(c.senha()), c.razaoSocial().trim(),
                texto(c.nomeFantasia()), texto(c.segmento()), brasileira ? "Brasil" : upper(c.paisEmpresa()),
                brasileira ? formatarCnpj(c.cnpj()) : null, brasileira ? null : texto(c.taxIdType()),
                brasileira ? null : texto(c.taxId())));
        OffsetDateTime agora = OffsetDateTime.now();
        OffsetDateTime fim = agora.plusDays(c.diasTeste());
        tenantScope.runAs(id.organizationId(), id.userId(), () -> {
            assinaturas.createSubscription(new InitialSubscription(id.organizationId(), PLANO, PLANO_NOME, "MONTHLY",
                    VALOR, "TRIALING", agora, fim, fim));
            assinaturas.applyPlanEntitlements(id.organizationId(), PLANO, agora);
            assinaturas.restrictToInvite(id.organizationId(), c.modulos(), c.limiteIa(), c.limiteOcr(), agora);
        });
        log.info("Tenant de convite criado: org={} user={} dias={}", id.organizationId(), id.userId(), c.diasTeste());
        return new CreatedTenant(id.organizationId(), id.userId(), fim);
    }

    /** Validações (campo -> mensagem), sem acesso a banco. */
    static Map<String, String> validar(InvitedTenant c) {
        Map<String, String> e = new LinkedHashMap<>();
        if (vazio(c.nome())) {
            e.put("nome", "Informe seu nome completo.");
        }
        if (vazio(c.email()) || !c.email().trim().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            e.put("email", "E-mail inválido.");
        }
        if (vazio(c.senha()) || c.senha().length() < 8) {
            e.put("senha", "A senha deve ter ao menos 8 caracteres.");
        }
        if (!digitos(c.cpf()).isEmpty()) {
            if (!SignupService.isValidCpf(c.cpf())) {
                e.put("cpf", "CPF inválido.");
            }
        } else {
            if (vazio(c.docTipo()) || !DOC_TIPOS.contains(c.docTipo())) {
                e.put("docTipo", "Informe o CPF ou o tipo do documento estrangeiro.");
            }
            if (vazio(c.docNumero()) || c.docNumero().trim().length() < 4) {
                e.put("docNumero", "Informe o número do documento.");
            }
            if (vazio(c.docPais()) || !c.docPais().trim().matches("[A-Za-z]{2}")) {
                e.put("docPais", "Informe o país do documento.");
            }
        }
        if (vazio(c.razaoSocial())) {
            e.put("razaoSocial", "Informe a razão social da empresa.");
        }
        if (vazio(c.paisEmpresa()) || !c.paisEmpresa().trim().matches("[A-Za-z]{2}")) {
            e.put("paisEmpresa", "Informe o país da empresa.");
        } else if ("BR".equalsIgnoreCase(c.paisEmpresa().trim())) {
            if (!SignupService.isValidCnpj(c.cnpj())) {
                e.put("cnpj", "Informe um CNPJ válido para empresa brasileira.");
            }
        } else if (!vazio(c.taxId()) && (vazio(c.taxIdType()) || !TAX_ID_TIPOS.contains(c.taxIdType()))) {
            e.put("taxIdType", "Informe o tipo do documento fiscal da empresa.");
        }
        if (!DIAS.contains(c.diasTeste())) {
            e.put("diasTeste", "Período de experimentação inválido.");
        }
        if (c.modulos() == null || c.modulos().isEmpty()) {
            e.put("modulos", "O convite não libera nenhum módulo.");
        }
        return e;
    }

    static String formatarCnpj(String raw) {
        String d = digitos(raw);
        return d.length() != 14 ? d
                : d.substring(0, 2) + "." + d.substring(2, 5) + "." + d.substring(5, 8) + "/" + d.substring(8, 12) + "-"
                        + d.substring(12);
    }

    /** Telefone internacional: "+" e dígitos (DDI incluído); vazio vira null. */
    static String telefone(String s) {
        String d = digitos(s);
        return d.isEmpty() ? null : "+" + d;
    }

    /** Mesmo hash de busca do CPF usado no login e no cadastro público (SHA-256 dos dígitos). */
    static String cpfHash(String cpf) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(digitos(cpf).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String digitos(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    private static String texto(String s) {
        return vazio(s) ? null : s.trim();
    }

    private static String upper(String s) {
        return vazio(s) ? null : s.trim().toUpperCase();
    }
}
