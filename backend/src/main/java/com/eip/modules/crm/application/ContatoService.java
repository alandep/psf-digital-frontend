package com.eip.modules.crm.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase;
import com.eip.modules.ai.domain.port.in.OcrExtractionUseCase.OcrCommand;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Campo;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Tipo;
import com.eip.modules.crm.domain.port.out.ContatoPort;
import com.eip.modules.crm.domain.port.out.ContatoPort.ClienteRef;
import com.eip.modules.crm.domain.port.out.ContatoPort.Gravacao;
import com.eip.modules.crm.domain.port.out.ContatoPort.Linha;
import com.eip.modules.document.api.StoragePort;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import com.eip.platform.web.RespostaPreenchimentoIa;
import com.eip.platform.web.RespostaPreenchimentoIa.Sugestao;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Contatos dos clientes (docs/contatos-oportunidades-contract.md). Cliente sempre vem do cadastro canonico
 * ({@code customer}); o contato principal digitado no cliente aparece na lista como origem CLIENTE.
 */
@Service
public class ContatoService {

    private static final List<String> STATUS = List.of("ATIVO", "INATIVO");
    private static final long MAX_BYTES = 15L * 1024 * 1024;

    private final ContatoPort port;
    private final StoragePort storage;
    private final OcrExtractionUseCase ocr;
    private final PreencherFormularioUseCase preencher;
    private final ObjectMapper mapper;

    public ContatoService(ContatoPort port, StoragePort storage, OcrExtractionUseCase ocr,
            PreencherFormularioUseCase preencher, ObjectMapper mapper) {
        this.port = port;
        this.storage = storage;
        this.ocr = ocr;
        this.preencher = preencher;
        this.mapper = mapper;
    }

    public record Filtro(String q, String status, UUID clienteId) {
    }

    public record Entrada(UUID clienteId, String nome, String email, String telefone, String cargo, String departamento,
            Boolean principal, String status, String observacoes, Long version) {
    }

    @Transactional(readOnly = true)
    public List<Linha> listar(Filtro f) {
        String q = Campos.norm(f == null ? null : f.q());
        return port.listar(org()).stream()
                .filter(l -> f == null || Campos.vazio(f.status()) || f.status().equals(l.status()))
                .filter(l -> f == null || f.clienteId() == null || f.clienteId().equals(l.clienteId()))
                .filter(l -> q.isEmpty() || Campos.norm(l.nome()).contains(q) || Campos.norm(l.email()).contains(q)
                        || Campos.norm(l.cargo()).contains(q) || Campos.norm(l.clienteNome()).contains(q)
                        || Campos.norm(l.departamento()).contains(q)
                        || (l.telefone() != null && !q.replaceAll("\\D", "").isEmpty()
                                && l.telefone().replaceAll("\\D", "").contains(q.replaceAll("\\D", ""))))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ClienteRef> clientes() {
        return port.clientes(org());
    }

    @Transactional
    public Linha criar(Entrada in) {
        UUID id = UUID.randomUUID();
        Gravacao g = validar(in, null);
        port.inserir(org(), id, g, usuario());
        if (g.principal()) {
            port.limparPrincipal(org(), g.clienteId(), id);
        }
        return exigir(id);
    }

    @Transactional
    public Linha atualizar(UUID id, Entrada in) {
        exigir(id);
        if (in == null || in.version() == null) {
            throw new CamposInvalidosException(Map.of("version", "Campo obrigat\u00f3rio"));
        }
        Gravacao g = validar(in, id);
        if (!port.atualizar(org(), id, g, in.version())) {
            throw new ConcurrentModificationConflictException("Contato alterado por outro usu\u00e1rio. Recarregue a lista.");
        }
        if (g.principal()) {
            port.limparPrincipal(org(), g.clienteId(), id);
        }
        return exigir(id);
    }

    @Transactional
    public void remover(UUID id) {
        if (!port.remover(org(), id)) {
            throw new ResourceNotFoundException("CONTACT_NOT_FOUND", "Contato n\u00e3o encontrado");
        }
    }

    private Gravacao validar(Entrada in, UUID excetoId) {
        if (in == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "Corpo ausente");
        }
        Map<String, String> erros = new LinkedHashMap<>();
        Optional<ClienteRef> cli = in.clienteId() == null ? Optional.empty() : port.cliente(org(), in.clienteId());
        if (cli.isEmpty()) {
            erros.put("clienteId", "Selecione o cliente");
        }
        String nome = Campos.texto(in.nome(), 120);
        if (nome == null || nome.length() < 2) {
            erros.put("nome", "Informe o nome do contato");
        }
        String email = Campos.texto(in.email(), 200);
        if (email != null) {
            email = email.toLowerCase(java.util.Locale.ROOT);
            if (!Campos.emailValido(email)) {
                erros.put("email", "E-mail inv\u00e1lido");
            } else if (cli.isPresent() && port.emailExiste(org(), in.clienteId(), email, excetoId)) {
                erros.put("email", "J\u00e1 existe contato com este e-mail neste cliente");
            }
        }
        String tel = Campos.texto(in.telefone(), 30);
        if (tel != null && !Campos.telefoneValido(tel)) {
            erros.put("telefone", "Telefone inv\u00e1lido");
        }
        if (email == null && tel == null) {
            erros.putIfAbsent("email", "Informe e-mail ou telefone");
        }
        String status = Campos.vazio(in.status()) ? "ATIVO" : in.status();
        if (!STATUS.contains(status)) {
            erros.put("status", "Status inv\u00e1lido");
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        return new Gravacao(in.clienteId(), nome, email, tel, Campos.texto(in.cargo(), 120),
                Campos.texto(in.departamento(), 120), Boolean.TRUE.equals(in.principal()), status,
                Campos.texto(in.observacoes(), 2000));
    }

    // ------------------------------------------------------------ Preencher com IA

    /** Cartao de visita, assinatura de e-mail ou cadastro (OCR Gemini, docKind CADASTRO_EMPRESA). */
    public RespostaPreenchimentoIa preencherPorDocumento(String nomeArquivo, byte[] bytes) {
        UUID org = org();
        if (bytes == null || bytes.length == 0) {
            throw new CamposInvalidosException(Map.of("file", "Arquivo ausente ou vazio"));
        }
        if (bytes.length > MAX_BYTES) {
            throw new CamposInvalidosException(Map.of("file", "O arquivo excede 15 MB"));
        }
        String mime = Campos.mimeDocumento(bytes);
        if (mime == null) {
            throw new CamposInvalidosException(Map.of("file", "Envie PDF, PNG ou JPEG"));
        }
        String nome = nomeArquivo == null ? "contato" : nomeArquivo.replaceAll("[\\\\/\\p{Cntrl}]", "_");
        String key = storage.buildKey(org, UUID.randomUUID(), nome.length() > 120 ? nome.substring(0, 120) : nome);
        String uri = storage.upload(key, bytes, mime);
        OcrExtractionUseCase.OcrExtractionView r;
        try {
            r = ocr.extract(new OcrCommand(uri != null ? uri : key, mime, "CADASTRO_EMPRESA"));
        } catch (AiQuotaExceededException e) {
            return RespostaPreenchimentoIa.falha("SEM_FRANQUIA", "Franquia de OCR esgotada. Preencha manualmente.");
        } catch (RuntimeException e) {
            return RespostaPreenchimentoIa.falha("FALHA", "N\u00e3o foi poss\u00edvel ler o documento. Preencha manualmente.");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> ex = r.extraction() == null ? Map.of() : mapper.convertValue(r.extraction(), Map.class);
        List<Sugestao> s = new ArrayList<>();
        sug(s, "nome", ex.get("contatoNome"));
        sug(s, "email", ex.get("email"));
        sug(s, "telefone", ex.get("telefone"));
        Object empresa = ex.get("razaoSocial");
        Object taxId = ex.get("taxId");
        if (empresa != null || taxId != null) {
            String lido = String.valueOf(empresa != null ? empresa : taxId);
            UUID cli = casarCliente(org, str(empresa), str(taxId));
            s.add(new Sugestao("clienteId", lido, cli == null ? null : cli.toString(),
                    cli == null ? "Empresa n\u00e3o encontrada no cadastro de clientes; selecione manualmente." : null));
        }
        return new RespostaPreenchimentoIa("CONCLUIDO", r.completenessScore(), true,
                r.discrepancies() == null ? List.of() : r.discrepancies(), List.copyOf(s));
    }

    /** Console de IA: "Ana Costa, VP Comercial da Bunge, ana.costa@bunge.com, +55 11 98543-2109". */
    @Transactional(readOnly = true)
    public RespostaPreenchimentoIa preencherPorTexto(String texto) {
        UUID org = org();
        List<ClienteRef> clientes = port.clientes(org);
        var r = preencher.preencher(new PreencherFormularioUseCase.Pedido("Novo Contato de cliente", List.of(
                Campo.de("nome", "Nome completo da pessoa", Tipo.TEXTO), Campo.de("email", "E-mail", Tipo.EMAIL),
                Campo.de("telefone", "Telefone", Tipo.TELEFONE), Campo.de("cargo", "Cargo", Tipo.TEXTO),
                Campo.de("departamento", "Departamento", Tipo.TEXTO),
                new Campo("cliente", "Empresa (cliente) onde a pessoa trabalha", Tipo.OPCAO,
                        clientes.stream().map(ClienteRef::nome).distinct().toList()),
                Campo.de("observacoes", "Observa\u00e7\u00f5es", Tipo.TEXTO)), texto));
        List<Sugestao> s = new ArrayList<>();
        r.valores().forEach((k, v) -> {
            if (k.equals("cliente")) {
                UUID cli = clientes.stream().filter(c -> c.nome().equals(v)).map(ClienteRef::id).findFirst().orElse(null);
                s.add(new Sugestao("clienteId", v, cli == null ? null : cli.toString(), null));
            } else {
                s.add(new Sugestao(k, v, v, null));
            }
        });
        return new RespostaPreenchimentoIa("CONCLUIDO", Math.min(100, s.size() * 100 / 6), true, r.avisos(), s);
    }

    private UUID casarCliente(UUID org, String nome, String taxId) {
        String chave = Campos.chaveDocumento(taxId);
        String n = Campos.norm(nome);
        for (ClienteRef c : port.clientes(org)) {
            if (!chave.isEmpty() && chave.equals(Campos.chaveDocumento(c.documento()))) {
                return c.id();
            }
        }
        for (ClienteRef c : port.clientes(org)) {
            String cn = Campos.norm(c.nome());
            if (!n.isEmpty() && cn.length() >= 3 && (cn.equals(n) || n.contains(cn) || cn.contains(n))) {
                return c.id();
            }
        }
        return null;
    }

    private static void sug(List<Sugestao> s, String campo, Object v) {
        String t = str(v);
        if (t != null) {
            s.add(new Sugestao(campo, t, t.length() > 300 ? t.substring(0, 300) : t, null));
        }
    }

    private static String str(Object v) {
        return v == null || String.valueOf(v).isBlank() || "null".equals(String.valueOf(v)) ? null : String.valueOf(v).trim();
    }

    private Linha exigir(UUID id) {
        return port.porId(org(), id).orElseThrow(() -> new ResourceNotFoundException("CONTACT_NOT_FOUND",
                "Contato n\u00e3o encontrado"));
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
