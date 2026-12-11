package com.eip.modules.admin.application;

import com.eip.modules.document.api.StoragePort;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.security.AccessPolicyService;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Meu Perfil: dados do proprio usuario (nome, telefone, cargo, departamento na empresa atual), tema, foto no Cloud
 * Storage e troca de senha com confirmacao da senha atual. E-mail e empresa sao somente leitura.
 */
@Service
public class ContaService {

    static final long MAX_AVATAR = 2L * 1024 * 1024;

    public record Perfil(String nome, String email, String telefone, String cargo, String departamento, String empresa, String perfilAcesso,
            String tema, boolean mfaAtivo, OffsetDateTime ultimoLogin, OffsetDateTime criadoEm, boolean temFoto) {
    }

    public record DadosPerfil(String nome, String telefone, String cargo, String departamento, String tema) {
    }

    private final JdbcTemplate jdbc;
    private final StoragePort storage;
    private final PasswordEncoder encoder;
    private final AccessPolicyService acesso;

    public ContaService(JdbcTemplate jdbc, StoragePort storage, PasswordEncoder encoder, AccessPolicyService acesso) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.encoder = encoder;
        this.acesso = acesso;
    }

    private static OrganizationContext ctx() {
        OrganizationContext c = OrganizationContextHolder.currentOrNull();
        if (c == null || c.userId() == null) {
            throw new BusinessRuleException("Sess\u00e3o inv\u00e1lida.");
        }
        return c;
    }

    @Transactional(readOnly = true)
    public Perfil perfil() {
        OrganizationContext c = ctx();
        UUID u = c.userId();
        UUID org = c.organizationId().value();
        var rows = jdbc.queryForList("""
                SELECT u.name, u.email, u.phone, u.job_title, u.theme, u.last_login_at, u.created_at, u.avatar_key,
                       m.department, m.role,
                       COALESCE((SELECT COALESCE(NULLIF(l.nome_fantasia, ''), l.razao_social) FROM legal_entity l
                                  WHERE l.organization_id = ? ORDER BY l.created_at LIMIT 1), o.name) AS empresa,
                       EXISTS (SELECT 1 FROM mfa_method f WHERE f.user_id = u.id AND f.status = 'ACTIVE') AS mfa
                  FROM app_user u
                  LEFT JOIN organization_membership m ON m.user_id = u.id AND m.organization_id = ?
                  LEFT JOIN organization o ON o.id = ?
                 WHERE u.id = ?""", org, org, org, u);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Usu\u00e1rio n\u00e3o encontrado.");
        }
        Map<String, Object> r = rows.get(0);
        var snap = acesso.resolve(u, org);
        String perfil = snap.profileName() != null ? snap.profileName() : nomePapel(snap.role());
        return new Perfil((String) r.get("name"), (String) r.get("email"), (String) r.get("phone"), (String) r.get("job_title"),
                (String) r.get("department"), (String) r.get("empresa"), perfil, (String) r.get("theme"), Boolean.TRUE.equals(r.get("mfa")),
                odt(r.get("last_login_at")), odt(r.get("created_at")), r.get("avatar_key") != null);
    }

    @Transactional
    public Perfil salvar(DadosPerfil d) {
        OrganizationContext c = ctx();
        Map<String, String> e = new LinkedHashMap<>();
        String nome = Campos.texto(d.nome(), 160);
        if (nome == null || nome.length() < 3) {
            e.put("nome", "Informe seu nome completo");
        }
        String tel = d.telefone() == null ? "" : d.telefone().replaceAll("\\D", "");
        if (!tel.isEmpty() && (tel.length() < 10 || tel.length() > 13)) {
            e.put("telefone", "Telefone inv\u00e1lido");
        }
        String tema = d.tema() == null ? "LIGHT" : d.tema().trim().toUpperCase(Locale.ROOT);
        if (!tema.equals("LIGHT") && !tema.equals("DARK")) {
            e.put("tema", "Tema inv\u00e1lido");
        }
        if (!e.isEmpty()) {
            throw new CamposInvalidosException(e);
        }
        jdbc.update("UPDATE app_user SET name = ?, phone = ?, job_title = ?, theme = ? WHERE id = ?", nome, tel.isEmpty() ? null : tel,
                Campos.texto(d.cargo(), 120), tema, c.userId());
        jdbc.update("UPDATE organization_membership SET department = ? WHERE user_id = ? AND organization_id = ?",
                Campos.texto(d.departamento(), 120), c.userId(), c.organizationId().value());
        acesso.evict(c.organizationId().value());
        return perfil();
    }

    @Transactional
    public void salvarFoto(byte[] bytes) {
        OrganizationContext c = ctx();
        if (bytes == null || bytes.length == 0) {
            throw new CamposInvalidosException(Map.of("file", "Selecione uma imagem"));
        }
        if (bytes.length > MAX_AVATAR) {
            throw new CamposInvalidosException(Map.of("file", "A imagem deve ter at\u00e9 2 MB"));
        }
        String mime = mimeImagem(bytes);
        if (mime == null) {
            throw new CamposInvalidosException(Map.of("file", "Envie PNG, JPEG ou WEBP"));
        }
        String ext = mime.equals("image/png") ? ".png" : mime.equals("image/webp") ? ".webp" : ".jpg";
        String key = storage.buildKey(c.organizationId().value(), c.userId(), "avatar-" + UUID.randomUUID() + ext);
        storage.upload(key, bytes, mime);
        jdbc.update("UPDATE app_user SET avatar_key = ? WHERE id = ?", key, c.userId());
    }

    @Transactional
    public void removerFoto() {
        jdbc.update("UPDATE app_user SET avatar_key = NULL WHERE id = ?", ctx().userId());
    }

    /** URL assinada e temporaria da foto (o cliente e redirecionado a ela). */
    @Transactional(readOnly = true)
    public Optional<String> urlFoto() {
        var l = jdbc.queryForList("SELECT avatar_key FROM app_user WHERE id = ?", String.class, ctx().userId());
        return l.isEmpty() || l.get(0) == null ? Optional.empty() : Optional.of(storage.signedDownload(l.get(0)).url());
    }

    @Transactional
    public void trocarSenha(String atual, String nova, String confirmacao) {
        OrganizationContext c = ctx();
        Map<String, String> e = new LinkedHashMap<>();
        if (atual == null || atual.isEmpty()) {
            e.put("atual", "Informe a senha atual");
        }
        if (!senhaForte(nova)) {
            e.put("nova", "Use ao menos 8 caracteres, com letras e n\u00fameros");
        } else if (nova.equals(atual)) {
            e.put("nova", "A nova senha deve ser diferente da atual");
        }
        if (nova != null && !nova.equals(confirmacao)) {
            e.put("confirmacao", "As senhas n\u00e3o conferem");
        }
        if (!e.isEmpty()) {
            throw new CamposInvalidosException(e);
        }
        var hash = jdbc.queryForList("SELECT password_hash FROM user_credential WHERE user_id = ?", String.class, c.userId());
        if (hash.isEmpty() || hash.get(0) == null || !encoder.matches(atual, hash.get(0))) {
            registrar(c, "PASSWORD_CHANGE_FAILED");
            throw new CamposInvalidosException(Map.of("atual", "Senha atual incorreta"));
        }
        jdbc.update("UPDATE user_credential SET password_hash = ?, must_change_password = false, failed_attempts = 0, updated_at = now() "
                + "WHERE user_id = ?", encoder.encode(nova), c.userId());
        registrar(c, "PASSWORD_CHANGED");
    }

    /** Mesma regra do login/redefinicao: 8+ caracteres com letra e numero. */
    static boolean senhaForte(String s) {
        return s != null && s.length() >= 8 && s.length() <= 128 && s.chars().anyMatch(Character::isLetter)
                && s.chars().anyMatch(Character::isDigit);
    }

    /** PNG, JPEG ou WEBP pelos bytes iniciais (nao confia na extensao). */
    static String mimeImagem(byte[] b) {
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B'
                && b[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    static String nomePapel(String role) {
        if (role == null) {
            return null;
        }
        return switch (role) {
            case "ADMINISTRADOR" -> "Administrador";
            case "ANALISTA" -> "Operacional";
            case "VISUALIZADOR" -> "Visualizador";
            default -> role.charAt(0) + role.substring(1).toLowerCase(Locale.ROOT);
        };
    }

    private void registrar(OrganizationContext c, String tipo) {
        try {
            jdbc.update("INSERT INTO security_event (id, user_id, organization_id, type, ip) VALUES (?, ?, ?, ?, ?)", UUID.randomUUID(),
                    c.userId(), c.organizationId().value(), tipo, null);
        } catch (RuntimeException ignored) {
            // Auditoria de seguranca e best-effort.
        }
    }

    private static OffsetDateTime odt(Object o) {
        if (o instanceof OffsetDateTime d) {
            return d;
        }
        if (o instanceof java.sql.Timestamp t) {
            return t.toInstant().atOffset(java.time.ZoneOffset.UTC);
        }
        return null;
    }
}
