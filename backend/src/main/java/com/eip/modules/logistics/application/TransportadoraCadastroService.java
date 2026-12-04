package com.eip.modules.logistics.application;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.TransportadoraCadastroPort;
import com.eip.modules.logistics.domain.port.out.TransportadoraCadastroPort.Dados;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Cadastro e edicao de transportadora (docs/transportadoras-contract.md, secoes 2 e 4). Valida no
 * servidor (422 com a lista de campos), grava CNPJ e telefone so com digitos, responde 409 para CNPJ
 * duplicado e para {@code version} divergente, e registra cada alteracao no Historico_Alteracoes (que
 * publica o AuditEvent) com o usuario da identidade autenticada.
 */
@Service
@RequiredArgsConstructor
public class TransportadoraCadastroService {

    public static final Set<String> MODAIS = Set.of(
            "RODOVIÁRIO", "FERROVIÁRIO", "MARÍTIMO", "FLUVIAL", "AÉREO", "MULTIMODAL");
    public static final Set<String> STATUS = Set.of("ATIVA", "INATIVA", "SUSPENSA", "HOMOLOGAÇÃO");

    static final String MSG_OBRIGATORIO = "Campo obrigatório";
    static final String MSG_CNPJ_DUPLICADO = "CNPJ já cadastrado";
    static final String MSG_VERSAO = "O cadastro foi alterado por outro usuário. Recarregue e tente novamente";

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@.]+(\\.[^\\s@.]+)+$");

    private final TransportadoraCadastroPort port;
    private final HistoricoAlteracoesService historico;

    /** Request already read from the wire; same fields as the BFF request record. */
    public record Comando(
            String razaoSocial, String nomeFantasia, String cnpj, String modalPrincipal, String country,
            String state, String city, String address, String commercialContact, String phone,
            String email, String website, String status, Long version) {
    }

    @Transactional
    public CadastroLinha criar(Comando c) {
        Dados dados = validar(c);
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        if (port.cnpjExiste(org, dados.cnpj(), null)) {
            throw cnpjDuplicado();
        }
        CadastroLinha criada = port.criar(org, ctx.userId(), dados);
        historico.registrar(Tipo.TRANSPORTADORA, criada.id(), "CREATE", campos(dados));
        return criada;
    }

    @Transactional
    public CadastroLinha editar(UUID id, Comando c) {
        Dados dados = validar(c);
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        CadastroLinha atual = port.buscar(org, id).orElseThrow(() -> LogisticsException.notFound(
                "TRANSPORTADORA_NOT_FOUND", "Transportadora não encontrada"));
        if (c.version() == null) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "version", MSG_OBRIGATORIO);
        }
        if (c.version() != atual.version()) {
            throw LogisticsException.conflict("CONCURRENT_MODIFICATION", MSG_VERSAO);
        }
        if (port.cnpjExiste(org, dados.cnpj(), id)) {
            throw cnpjDuplicado();
        }
        CadastroLinha salva = port.atualizar(org, id, ctx.userId(), c.version(), dados);
        historico.registrar(Tipo.TRANSPORTADORA, id, "UPDATE", diff(atual, dados));
        return salva;
    }

    /** Validates and normalizes; throws 422 listing every invalid field. */
    static Dados validar(Comando c) {
        List<FieldIssue> erros = new ArrayList<>();
        String razao = trim(c.razaoSocial());
        if (razao == null) {
            erros.add(new FieldIssue("razaoSocial", MSG_OBRIGATORIO));
        }
        String cnpj = digitos(c.cnpj());
        if (trim(c.cnpj()) == null) {
            erros.add(new FieldIssue("cnpj", MSG_OBRIGATORIO));
        } else if (!isValidCnpj(cnpj)) {
            erros.add(new FieldIssue("cnpj", "CNPJ inválido"));
        }
        String modal = trim(c.modalPrincipal());
        if (modal == null) {
            erros.add(new FieldIssue("modalPrincipal", MSG_OBRIGATORIO));
        } else if (!MODAIS.contains(modal)) {
            erros.add(new FieldIssue("modalPrincipal", "Modal principal inválido"));
        }
        String country = trim(c.country());
        if (country == null) {
            erros.add(new FieldIssue("country", MSG_OBRIGATORIO));
        }
        String status = trim(c.status());
        if (status == null) {
            erros.add(new FieldIssue("status", MSG_OBRIGATORIO));
        } else if (!STATUS.contains(status)) {
            erros.add(new FieldIssue("status", "Status inválido"));
        }
        String phone = null;
        if (trim(c.phone()) != null) {
            phone = digitos(c.phone());
            if (phone.length() != 10 && phone.length() != 11) {
                erros.add(new FieldIssue("phone", "Telefone deve ter 10 ou 11 dígitos"));
            }
        }
        String email = trim(c.email());
        if (email != null && !EMAIL.matcher(email).matches()) {
            erros.add(new FieldIssue("email", "E-mail inválido"));
        }
        String website = trim(c.website());
        if (website != null && !isHttpUrl(website)) {
            erros.add(new FieldIssue("website", "Website deve ser uma URL http ou https"));
        }
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inválidos.", erros);
        }
        return new Dados(razao, trim(c.nomeFantasia()), cnpj, modal, country, trim(c.state()),
                trim(c.city()), trim(c.address()), trim(c.commercialContact()), phone, email, website, status);
    }

    /** CNPJ check digits (14 digits, not all equal). Accepts a masked value. */
    public static boolean isValidCnpj(String raw) {
        if (raw == null) {
            return false;
        }
        String c = digitos(raw);
        if (c.length() != 14 || c.chars().distinct().count() == 1) {
            return false;
        }
        int[] w1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] w2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        return dv(c, w1) == c.charAt(12) - '0' && dv(c, w2) == c.charAt(13) - '0';
    }

    private static int dv(String c, int[] w) {
        int s = 0;
        for (int i = 0; i < w.length; i++) {
            s += (c.charAt(i) - '0') * w[i];
        }
        int r = s % 11;
        return r < 2 ? 0 : 11 - r;
    }

    private static boolean isHttpUrl(String v) {
        try {
            URI u = URI.create(v);
            return u.getScheme() != null
                    && ("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme()))
                    && u.getHost() != null && !u.getHost().isBlank();
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static LogisticsException cnpjDuplicado() {
        return new LogisticsException("DUPLICATE_CNPJ", MSG_CNPJ_DUPLICADO, 409,
                List.of(new FieldIssue("cnpj", MSG_CNPJ_DUPLICADO)));
    }

    private static String digitos(String s) {
        return s == null ? "" : s.replaceAll("\\D", "");
    }

    private static String trim(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static Map<String, Object> campos(Dados d) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("razaoSocial", d.razaoSocial());
        m.put("nomeFantasia", d.nomeFantasia());
        m.put("cnpj", d.cnpj());
        m.put("modalPrincipal", d.modalPrincipal());
        m.put("country", d.country());
        m.put("state", d.state());
        m.put("city", d.city());
        m.put("address", d.address());
        m.put("commercialContact", d.commercialContact());
        m.put("phone", d.phone());
        m.put("email", d.email());
        m.put("website", d.website());
        m.put("status", d.status());
        return m;
    }

    private static Map<String, Object> diff(CadastroLinha a, Dados d) {
        Map<String, Object> antes = campos(new Dados(a.razaoSocial(), a.nomeFantasia(), a.cnpj(),
                a.modalPrincipal(), a.country(), a.state(), a.city(), a.address(), a.contactName(),
                a.phone(), a.email(), a.website(), a.status()));
        Map<String, Object> depois = campos(d);
        Map<String, Object> out = new LinkedHashMap<>();
        depois.forEach((k, v) -> {
            if (!Objects.equals(antes.get(k), v)) {
                Map<String, Object> par = new LinkedHashMap<>();
                par.put("from", antes.get(k));
                par.put("to", v);
                out.put(k, par);
            }
        });
        return out;
    }
}
