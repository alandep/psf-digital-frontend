package com.eip.modules.superadmin.application;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.admin.TenantSignupApi;
import com.eip.modules.admin.TenantSignupApi.CreatedTenant;
import com.eip.modules.admin.TenantSignupApi.InvitedTenant;
import com.eip.modules.subscription.api.AssinaturaAdminPort;
import com.eip.modules.superadmin.domain.port.out.ConvitesPort;
import com.eip.modules.superadmin.domain.port.out.ConvitesPort.Convite;
import com.eip.modules.superadmin.domain.port.out.ConvitesPort.Evento;
import com.eip.modules.superadmin.domain.port.out.ConvitesPort.Uso;
import com.eip.modules.superadmin.domain.port.out.DadosDemonstrativosPort;
import com.eip.modules.superadmin.domain.port.out.SaasLeadsPort;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.mail.EmailSender;
import com.eip.platform.mail.EmailTemplates;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Convites de Experimentação (Super Admin): acesso de degustação para potenciais clientes, sem CPF prévio e sem
 * senha definida por terceiros. O convidado recebe um link de uso único (só o hash é guardado), completa os
 * dados (CPF ou documento estrangeiro), aceita os termos e define a senha. O trial começa na ativação, com os
 * módulos e limites do convite e sem cobrança automática. O cadastro público de 14 dias não muda.
 */
@Service
public class ConvitesExperimentacaoService {

    private static final Logger log = LoggerFactory.getLogger(ConvitesExperimentacaoService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final List<Integer> DIAS = List.of(7, 14, 30, 60, 90);
    public static final Map<String, String> MODULOS;
    public static final List<String> STATUS = List.of("RASCUNHO", "PENDENTE", "ATIVADO", "EXPIRADO", "REVOGADO",
            "CONVERTIDO");
    static final Set<String> TAX_ID_TIPOS = Set.of("VAT", "NIF", "EIN", "OUTRO");
    static final Set<String> EDITAVEIS = Set.of("RASCUNHO", "PENDENTE", "EXPIRADO");

    static {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("mod.export", "Exportações, Contratos e Lotes");
        m.put("mod.documents", "Documentos (DU-E, Invoice, Packing List, BL, Certificados)");
        m.put("mod.logistics", "Logística (Embarques, Portos, Navios, Containers)");
        m.put("mod.finance", "Financeiro e Rentabilidade");
        m.put("mod.compliance", "Compliance (Licenças, Regulamentações, Due Diligence, Sanções)");
        m.put("mod.crm", "Clientes/CRM");
        m.put("mod.intelligence", "EIP Intelligence");
        m.put("mod.ncm", "Classificação NCM");
        m.put("mod.api", "API de integração");
        MODULOS = java.util.Collections.unmodifiableMap(m);
    }

    private final ConvitesPort port;
    private final DadosDemonstrativosPort demo;
    private final SaasLeadsPort leads;
    private final TenantSignupApi tenants;
    private final AssinaturaAdminPort assinaturas;
    private final EmailSender email;
    private final String appBaseUrl;
    private final int validadeLinkDias;

    public ConvitesExperimentacaoService(ConvitesPort port, DadosDemonstrativosPort demo, SaasLeadsPort leads,
            TenantSignupApi tenants, AssinaturaAdminPort assinaturas, EmailSender email,
            @Value("${eip.app.base-url:http://localhost:4200}") String appBaseUrl,
            @Value("${eip.convites.validade-link-dias:7}") int validadeLinkDias) {
        this.port = port;
        this.demo = demo;
        this.leads = leads;
        this.tenants = tenants;
        this.assinaturas = assinaturas;
        this.email = email;
        this.appBaseUrl = appBaseUrl.endsWith("/") ? appBaseUrl.substring(0, appBaseUrl.length() - 1) : appBaseUrl;
        this.validadeLinkDias = validadeLinkDias;
    }

    public record Entrada(String nome, String email, String telefone, String empresa, String pais, String cnpj,
            String taxIdType, String taxId, String segmento, Integer diasTeste, List<String> modulos,
            BigDecimal limiteIa, BigDecimal limiteOcr, Boolean dadosDemo, String observacoes) {
    }

    public record Kpis(long total, long rascunhos, long pendentes, long ativados, long expirados, long revogados,
            long convertidos, double taxaAtivacaoPct, double taxaConversaoPct) {
    }

    public record Detalhe(Convite convite, List<Evento> eventos, Uso uso, int registrosDemo, String linkValidoAte) {
    }

    /** Dados que o convidado vê na página de ativação (nunca expõe observações internas). */
    public record ConvitePublico(String nome, String email, String telefone, String empresa, String pais,
            String cnpj, String taxIdType, String taxId, String segmento, int diasTeste, List<String> modulos,
            OffsetDateTime validoAte) {
    }

    public record Ativacao(String nome, String telefone, String senha, String cpf, String docTipo, String docNumero,
            String docPais, String razaoSocial, String nomeFantasia, String segmento, String paisEmpresa, String cnpj,
            String taxIdType, String taxId, boolean aceiteTermos, boolean aceitePrivacidade) {

        @Override
        public String toString() {
            return "Ativacao[pais=" + paisEmpresa + "]";
        }
    }

    public record Ativado(UUID organizationId, String email, OffsetDateTime trialFim, boolean dadosDemo) {
    }

    // ------------------------------------------------------------------ consulta

    @Transactional
    public List<Convite> listar(String q, String status) {
        String termo = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<Convite> out = new ArrayList<>();
        for (Convite c : port.listar()) {
            Convite atual = atualizarStatus(c);
            if (!termo.isEmpty() && !(contem(atual.nome(), termo) || contem(atual.email(), termo)
                    || contem(atual.empresa(), termo))) {
                continue;
            }
            if (status != null && !status.isBlank() && !status.equalsIgnoreCase(atual.status())) {
                continue;
            }
            out.add(atual);
        }
        return out;
    }

    @Transactional
    public Kpis kpis() {
        List<Convite> l = listar(null, null);
        long[] n = new long[STATUS.size()];
        for (Convite c : l) {
            n[STATUS.indexOf(c.status())]++;
        }
        long enviados = n[1] + n[2] + n[3] + n[5];
        long ativados = n[2] + n[5];
        return new Kpis(l.size(), n[0], n[1], n[2], n[3], n[4], n[5], pct(ativados, enviados), pct(n[5], ativados));
    }

    @Transactional
    public Detalhe detalhe(UUID id) {
        Convite c = atualizarStatus(exigir(id));
        Uso uso = c.organizationId() == null ? null : port.uso(c.organizationId(), c.userId()).orElse(null);
        int nDemo = c.organizationId() == null ? 0 : demo.contar(c.organizationId());
        return new Detalhe(c, port.eventos(id), uso, nDemo,
                "PENDENTE".equals(c.status()) && c.tokenExpiraEm() != null ? c.tokenExpiraEm().toString() : null);
    }

    // ------------------------------------------------------------------ gestão (Super Admin)

    @Transactional
    public Convite criar(Entrada e, boolean enviar) {
        Normalizado n = validar(e, null);
        UUID usuario = usuarioAtual();
        UUID leadId = leadPara(n, usuario);
        OffsetDateTime agora = OffsetDateTime.now();
        Convite c = new Convite(UUID.randomUUID(), n.nome, n.email, n.telefone, n.empresa, n.pais, n.cnpj,
                n.taxIdType, n.taxId, n.segmento, n.dias, n.modulos, n.limiteIa, n.limiteOcr, n.dadosDemo,
                n.observacoes, "RASCUNHO", null, null, null, 0, null, null, null, null, leadId, null, null, null,
                null, agora, agora, 0);
        port.inserir(c, usuario);
        port.evento(c.id(), "CRIADO", "Convite criado para " + n.email + " (" + n.dias + " dias)", usuario);
        return enviar ? enviar(c.id()) : exigir(c.id());
    }

    @Transactional
    public Convite atualizar(UUID id, Entrada e, long versao) {
        Convite atual = atualizarStatus(exigir(id));
        if (!EDITAVEIS.contains(atual.status())) {
            throw new BusinessRuleException("Só é possível editar convites em rascunho, pendentes ou expirados.");
        }
        Normalizado n = validar(e, id);
        Convite novo = new Convite(id, n.nome, n.email, n.telefone, n.empresa, n.pais, n.cnpj, n.taxIdType, n.taxId,
                n.segmento, n.dias, n.modulos, n.limiteIa, n.limiteOcr, n.dadosDemo, n.observacoes, atual.status(),
                atual.tokenHash(), atual.tokenExpiraEm(), atual.enviadoEm(), atual.envios(), null, null, null, null,
                atual.leadId(), null, null, null, atual.pendencia(), atual.criadoEm(), OffsetDateTime.now(),
                atual.version());
        salvar(novo, versao);
        port.evento(id, "EDITADO", "Dados do convite atualizados", usuarioAtual());
        return exigir(id);
    }

    /** Envia (ou reenvia) o convite: gera um novo link de uso único e invalida o anterior. */
    @Transactional
    public Convite enviar(UUID id) {
        Convite c = atualizarStatus(exigir(id));
        if (!EDITAVEIS.contains(c.status())) {
            throw new BusinessRuleException("Este convite não pode ser enviado (status " + c.status() + ").");
        }
        if (port.emailComConta(c.email())) {
            throw new BusinessRuleException("Este e-mail já tem conta no EIP. Use Usuários da Equipe da empresa ou "
                    + "fale com o administrador dela.");
        }
        String token = novoToken();
        OffsetDateTime agora = OffsetDateTime.now();
        boolean reenvio = c.envios() > 0;
        Convite novo = new Convite(c.id(), c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(),
                c.taxIdType(), c.taxId(), c.segmento(), c.diasTeste(), c.modulos(), c.limiteIa(), c.limiteOcr(),
                c.dadosDemo(), c.observacoes(), "PENDENTE", hash(token), agora.plusDays(validadeLinkDias), agora,
                c.envios() + 1, null, null, null, null, c.leadId(), null, null, null, null, c.criadoEm(), agora,
                c.version());
        salvar(novo, c.version());
        String link = appBaseUrl + "/ativar-convite?token=" + token;
        EmailTemplates.Rendered m = EmailTemplates.trialInvite(c.nome(), c.empresa(), link, c.diasTeste(),
                validadeLinkDias, null);
        email.send(c.email(), m.subject(), m.text(), m.html());
        port.evento(id, reenvio ? "REENVIADO" : "ENVIADO",
                "Link enviado para " + c.email() + ", válido até " + novo.tokenExpiraEm().toLocalDate(),
                usuarioAtual());
        log.info("Convite de experimentacao {} enviado (envio {})", id, novo.envios());
        return exigir(id);
    }

    /** Revoga: antes da ativação invalida o link; depois, suspende o acesso da empresa. */
    @Transactional
    public Convite revogar(UUID id, String motivo) {
        String m = motivo == null ? "" : motivo.trim();
        if (m.length() < 5) {
            throw new CamposInvalidosException(Map.of("motivo", "Informe o motivo (mínimo 5 caracteres)"));
        }
        Convite c = atualizarStatus(exigir(id));
        if ("REVOGADO".equals(c.status()) || "CONVERTIDO".equals(c.status())) {
            throw new BusinessRuleException("Convite já " + c.status().toLowerCase(Locale.ROOT) + ".");
        }
        if ("ATIVADO".equals(c.status())) {
            assinaturas.suspender(c.organizationId(), "Convite de experimentação revogado: " + m);
        }
        OffsetDateTime agora = OffsetDateTime.now();
        Convite novo = new Convite(c.id(), c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(),
                c.taxIdType(), c.taxId(), c.segmento(), c.diasTeste(), c.modulos(), c.limiteIa(), c.limiteOcr(),
                c.dadosDemo(), c.observacoes(), "REVOGADO", null, null, c.enviadoEm(), c.envios(), c.ativadoEm(),
                c.trialFim(), c.organizationId(), c.userId(), c.leadId(), agora, m.length() > 500 ? m.substring(0, 500) : m,
                null, c.pendencia(), c.criadoEm(), agora, c.version());
        salvar(novo, c.version());
        port.evento(id, "REVOGADO", m, usuarioAtual());
        return exigir(id);
    }

    @Transactional
    public Convite prorrogar(UUID id, int dias) {
        Convite c = atualizarStatus(exigir(id));
        if (!"ATIVADO".equals(c.status())) {
            throw new BusinessRuleException("Só é possível prorrogar convites ativados (em experimentação).");
        }
        OffsetDateTime fim = assinaturas.prorrogarTrial(c.organizationId(), dias);
        Convite novo = new Convite(c.id(), c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(),
                c.taxIdType(), c.taxId(), c.segmento(), c.diasTeste(), c.modulos(), c.limiteIa(), c.limiteOcr(),
                c.dadosDemo(), c.observacoes(), c.status(), null, null, c.enviadoEm(), c.envios(), c.ativadoEm(), fim,
                c.organizationId(), c.userId(), c.leadId(), null, null, null, c.pendencia(), c.criadoEm(),
                OffsetDateTime.now(), c.version());
        salvar(novo, c.version());
        port.evento(id, "PRORROGADO", "Experimentação prorrogada em " + dias + " dia(s), até " + fim.toLocalDate(),
                usuarioAtual());
        return exigir(id);
    }

    @Transactional
    public int gerarDemo(UUID id) {
        Convite c = exigirAtivo(id);
        int n = demo.gerar(c.organizationId(), c.userId());
        port.evento(id, "DEMO_GERADO", n + " registro(s) demonstrativo(s) criados", usuarioAtual());
        return n;
    }

    @Transactional
    public int removerDemo(UUID id) {
        Convite c = exigirAtivo(id);
        int n = demo.remover(c.organizationId(), c.userId());
        port.evento(id, "DEMO_REMOVIDO", n + " registro(s) demonstrativo(s) removidos", usuarioAtual());
        return n;
    }

    // ------------------------------------------------------------------ fluxo público (link do convite)

    @Transactional
    public ConvitePublico consultarPorToken(String token) {
        Convite c = conviteValido(token);
        List<String> mods = c.modulos().stream().map(k -> MODULOS.getOrDefault(k, k)).toList();
        return new ConvitePublico(c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(), c.taxIdType(),
                c.taxId(), c.segmento(), c.diasTeste(), mods, c.tokenExpiraEm());
    }

    /** Ativa o convite (uso único). O e-mail é sempre o do convite. */
    @Transactional
    public Ativado ativar(String token, Ativacao a, String ip) {
        Convite c = conviteValido(token);
        if (!a.aceiteTermos() || !a.aceitePrivacidade()) {
            throw new CamposInvalidosException(Map.of("aceite", "Aceite os Termos de Uso e a Política de Privacidade"));
        }
        CreatedTenant t = tenants.createInvitedTenant(new InvitedTenant(a.nome(), c.email(),
                vazio(a.telefone()) ? c.telefone() : a.telefone(), a.senha(), a.cpf(), a.docTipo(), a.docNumero(),
                a.docPais(), a.razaoSocial(), a.nomeFantasia(), vazio(a.segmento()) ? c.segmento() : a.segmento(),
                a.paisEmpresa(), a.cnpj(), a.taxIdType(), a.taxId(), c.diasTeste(), c.modulos(), c.limiteIa(),
                c.limiteOcr()));
        OffsetDateTime agora = OffsetDateTime.now();
        Convite novo = new Convite(c.id(), c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(),
                c.taxIdType(), c.taxId(), c.segmento(), c.diasTeste(), c.modulos(), c.limiteIa(), c.limiteOcr(),
                c.dadosDemo(), c.observacoes(), "ATIVADO", null, null, c.enviadoEm(), c.envios(), agora, t.trialEnd(),
                t.organizationId(), t.userId(), c.leadId(), null, null, null, null, c.criadoEm(), agora, c.version());
        if (!port.atualizar(novo, c.version())) {
            throw new ConcurrentModificationConflictException("Este convite acabou de ser usado. Entre no EIP.");
        }
        port.evento(c.id(), "ATIVADO", "Ativado por " + c.email() + (ip == null ? "" : " (IP " + ip + ")")
                + ". Aceitou os Termos de Uso e a Política de Privacidade. Experimentação até "
                + t.trialEnd().toLocalDate(), null);
        return new Ativado(t.organizationId(), c.email(), t.trialEnd(), c.dadosDemo());
    }

    /** Dados demonstrativos após a ativação (transação própria: uma falha não desfaz a ativação). */
    @Transactional
    public void gerarDemoAposAtivacao(UUID organizationId) {
        for (Convite c : port.listar()) {
            if (organizationId.equals(c.organizationId()) && c.dadosDemo()) {
                try {
                    int n = demo.gerar(organizationId, c.userId());
                    port.evento(c.id(), "DEMO_GERADO", n + " registro(s) demonstrativo(s) criados na ativação", null);
                } catch (RuntimeException ex) {
                    log.warn("Falha ao gerar dados demonstrativos para org {}: {}", organizationId,
                            ex.getClass().getSimpleName());
                    throw ex;
                }
                return;
            }
        }
    }

    /** Registra a falha dos dados demonstrativos (chamado fora da transação que falhou). */
    @Transactional
    public void registrarFalhaDemo(UUID organizationId) {
        for (Convite c : port.listar()) {
            if (organizationId.equals(c.organizationId())) {
                port.evento(c.id(), "DEMO_FALHOU", "Não foi possível criar os dados demonstrativos na ativação. "
                        + "Use \"Gerar dados demonstrativos\" no convite.", null);
                return;
            }
        }
    }

    // ------------------------------------------------------------------ regras

    /** Deriva EXPIRADO (link vencido) e CONVERTIDO (assinatura paga) e grava a mudança. */
    Convite atualizarStatus(Convite c) {
        String novo = statusDerivado(c, OffsetDateTime.now(),
                c.organizationId() == null ? null : port.uso(c.organizationId(), c.userId()).orElse(null));
        if (novo.equals(c.status())) {
            return c;
        }
        Convite alterado = "CONVERTIDO".equals(novo)
                ? new Convite(c.id(), c.nome(), c.email(), c.telefone(), c.empresa(), c.pais(), c.cnpj(), c.taxIdType(),
                        c.taxId(), c.segmento(), c.diasTeste(), c.modulos(), c.limiteIa(), c.limiteOcr(), c.dadosDemo(),
                        c.observacoes(), novo, null, null, c.enviadoEm(), c.envios(), c.ativadoEm(), c.trialFim(),
                        c.organizationId(), c.userId(), c.leadId(), c.revogadoEm(), c.motivoRevogacao(),
                        OffsetDateTime.now(), c.pendencia(), c.criadoEm(), OffsetDateTime.now(), c.version())
                : c.comStatus(novo);
        if (port.atualizar(alterado, c.version())) {
            port.evento(c.id(), novo, "EXPIRADO".equals(novo) ? "Link de ativação venceu sem uso"
                    : "Empresa contratou uma assinatura", null);
            return port.porId(c.id()).orElse(alterado);
        }
        return port.porId(c.id()).orElse(c);
    }

    /** Regra pura de status derivado. */
    static String statusDerivado(Convite c, OffsetDateTime agora, Uso uso) {
        if ("PENDENTE".equals(c.status()) && c.tokenExpiraEm() != null && c.tokenExpiraEm().isBefore(agora)) {
            return "EXPIRADO";
        }
        if ("ATIVADO".equals(c.status()) && uso != null && uso.pagante()) {
            return "CONVERTIDO";
        }
        return c.status();
    }

    private Convite conviteValido(String token) {
        if (token == null || token.length() < 32) {
            throw new BusinessRuleException("Link de convite inválido.");
        }
        Convite c = port.porTokenHash(hash(token))
                .orElseThrow(() -> new BusinessRuleException("Link de convite inválido ou já utilizado."));
        c = atualizarStatus(c);
        if (!"PENDENTE".equals(c.status())) {
            throw new BusinessRuleException("EXPIRADO".equals(c.status())
                    ? "Este link de convite expirou. Peça um novo link ao time do EIP."
                    : "Este link de convite não está mais disponível.");
        }
        return c;
    }

    record Normalizado(String nome, String email, String telefone, String empresa, String pais, String cnpj,
            String taxIdType, String taxId, String segmento, int dias, Set<String> modulos, BigDecimal limiteIa,
            BigDecimal limiteOcr, boolean dadosDemo, String observacoes) {
    }

    private Normalizado validar(Entrada e, UUID exceto) {
        Normalizado n = normalizar(e);
        Map<String, String> erros = erros(n, e);
        if (erros.isEmpty() && port.existeAbertoPorEmail(n.email(), exceto)) {
            erros.put("email", "Já existe um convite em aberto para este e-mail.");
        }
        if (erros.isEmpty() && port.emailComConta(n.email())) {
            erros.put("email", "Este e-mail já tem conta no EIP.");
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        return n;
    }

    static Normalizado normalizar(Entrada e) {
        Set<String> mods = new LinkedHashSet<>();
        if (e.modulos() != null) {
            for (String m : e.modulos()) {
                if (m != null) {
                    mods.add(m.trim());
                }
            }
        }
        String pais = vazio(e.pais()) ? "BR" : e.pais().trim().toUpperCase(Locale.ROOT);
        String digitosTel = e.telefone() == null ? "" : e.telefone().replaceAll("\\D", "");
        return new Normalizado(texto(e.nome(), 160), e.email() == null ? null : e.email().trim().toLowerCase(Locale.ROOT),
                digitosTel.isEmpty() ? null : "+" + digitosTel, texto(e.empresa(), 200), pais,
                "BR".equals(pais) && !vazio(e.cnpj()) ? e.cnpj().replaceAll("\\D", "") : null,
                "BR".equals(pais) ? null : texto(e.taxIdType(), 20), "BR".equals(pais) ? null : texto(e.taxId(), 40),
                texto(e.segmento(), 120), e.diasTeste() == null ? 30 : e.diasTeste(), mods, e.limiteIa(), e.limiteOcr(),
                Boolean.TRUE.equals(e.dadosDemo()), texto(e.observacoes(), 4000));
    }

    static Map<String, String> erros(Normalizado n, Entrada e) {
        Map<String, String> erros = new LinkedHashMap<>();
        if (n.nome() == null || n.nome().length() < 3) {
            erros.put("nome", "Informe o nome completo");
        }
        if (n.email() == null || !n.email().matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            erros.put("email", "Informe um e-mail válido");
        }
        if (n.telefone() != null && (n.telefone().length() < 9 || n.telefone().length() > 16)) {
            erros.put("telefone", "Telefone internacional inválido (inclua o DDI)");
        }
        if (n.empresa() == null) {
            erros.put("empresa", "Informe a empresa");
        }
        if (!n.pais().matches("[A-Z]{2}")) {
            erros.put("pais", "Selecione o país da empresa");
        }
        if (n.cnpj() != null && !cnpjValido(n.cnpj())) {
            erros.put("cnpj", "CNPJ inválido");
        }
        if (n.taxId() != null && (n.taxIdType() == null || !TAX_ID_TIPOS.contains(n.taxIdType()))) {
            erros.put("taxIdType", "Informe o tipo do documento fiscal");
        }
        if (!DIAS.contains(n.dias())) {
            erros.put("diasTeste", "Escolha 7, 14, 30, 60 ou 90 dias");
        }
        if (n.modulos().isEmpty()) {
            erros.put("modulos", "Selecione ao menos um módulo");
        } else if (!MODULOS.keySet().containsAll(n.modulos())) {
            erros.put("modulos", "Módulo inválido");
        }
        if (negativo(n.limiteIa()) || negativo(n.limiteOcr())) {
            erros.put("limites", "Os limites não podem ser negativos");
        }
        return erros;
    }

    static boolean cnpjValido(String raw) {
        String c = raw == null ? "" : raw.replaceAll("\\D", "");
        if (c.length() != 14 || c.chars().distinct().count() == 1) {
            return false;
        }
        int[] d = c.chars().map(ch -> ch - '0').toArray();
        int[] w1 = {5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int[] w2 = {6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2};
        int s1 = 0;
        for (int i = 0; i < 12; i++) {
            s1 += d[i] * w1[i];
        }
        int c1 = s1 % 11 < 2 ? 0 : 11 - (s1 % 11);
        int s2 = 0;
        for (int i = 0; i < 13; i++) {
            s2 += d[i] * w2[i];
        }
        int c2 = s2 % 11 < 2 ? 0 : 11 - (s2 % 11);
        return c1 == d[12] && c2 == d[13];
    }

    /** Cria ou reaproveita o lead do SaaS pelo e-mail (sem duplicar o CRM). */
    private UUID leadPara(Normalizado n, UUID usuario) {
        return leads.porEmail(n.email()).map(SaasLeadsPort.Lead::id).orElseGet(() -> leads.inserir(
                new SaasLeadsPort.Novo(n.nome(), n.empresa(), n.email(), n.telefone(), n.cnpj(), "DEMO", "DIRECT",
                        "convite-experimentacao", "Convite de experimentação (" + n.dias() + " dias)", "QUALIFIED",
                        null, null, null, OffsetDateTime.now()), usuario));
    }

    private void salvar(Convite c, long versao) {
        if (!port.atualizar(c, versao)) {
            throw new ConcurrentModificationConflictException(
                    "O convite foi alterado por outro usuário. Recarregue e tente novamente.");
        }
    }

    private Convite exigir(UUID id) {
        return port.porId(id).orElseThrow(() -> new ResourceNotFoundException("Convite não encontrado"));
    }

    private Convite exigirAtivo(UUID id) {
        Convite c = atualizarStatus(exigir(id));
        if (c.organizationId() == null || !Set.of("ATIVADO", "CONVERTIDO").contains(c.status())) {
            throw new BusinessRuleException("O convite ainda não foi ativado.");
        }
        return c;
    }

    static String novoToken() {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static UUID usuarioAtual() {
        OrganizationContext ctx = OrganizationContextHolder.currentOrNull();
        return ctx == null ? null : ctx.userId();
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    private static String texto(String s, int max) {
        if (vazio(s)) {
            return null;
        }
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static boolean contem(String v, String termo) {
        return v != null && v.toLowerCase(Locale.ROOT).contains(termo);
    }

    private static boolean negativo(BigDecimal v) {
        return v != null && v.signum() < 0;
    }

    private static double pct(long a, long b) {
        return b == 0 ? 0 : Math.round(a * 1000.0 / b) / 10.0;
    }
}
