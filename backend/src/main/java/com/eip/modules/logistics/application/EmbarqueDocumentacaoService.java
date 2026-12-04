package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.customs.api.CriacaoDocumentosEmbarquePort;
import com.eip.modules.customs.api.CriacaoDocumentosEmbarquePort.DadosEmbarque;
import com.eip.modules.customs.api.CriacaoDocumentosEmbarquePort.DocumentoCriado;
import com.eip.modules.customs.api.DocumentosEmbarquePort;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Documento;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Referencia;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Tipo;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueDocumentacaoPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueDocumentacaoPort.Vinculos;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Documentacao do embarque (docs/embarques-contract.md, secao 5.3, tarefa 3.22): consulta e
 * vinculo de DU-E, RE, invoice, packing list, certificado e BL, e "Gerar Documentos".
 *
 * <p>Nada e copiado: o embarque guarda so os ids; numero, status e vigencia sao lidos do Customs
 * pela porta {@link DocumentosEmbarquePort}. "Gerar Documentos" cria somente rascunhos pela porta
 * {@link CriacaoDocumentosEmbarquePort}, reaproveita o que ja esta vinculado (idempotente) e nunca
 * envia nada a orgao regulador.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueDocumentacaoService {

    static final String MSG_NAO_ENCONTRADO = "Documento n\u00e3o encontrado";

    /** Campos de vinculo, na ordem em que aparecem no contrato. */
    static final String DUE_ID = "dueId";
    static final String RE_ID = "reId";
    static final String INVOICE_ID = "invoiceId";
    static final String PACKING_LIST_ID = "packingListId";
    static final String CERTIFICATE_ID = "certificateId";
    static final String BILL_OF_LADING_ID = "billOfLadingId";

    private final EmbarqueConsultaPort consulta;
    private final EmbarqueDocumentacaoPort vinculos;
    private final DocumentosEmbarquePort leitura;
    private final CriacaoDocumentosEmbarquePort criacao;
    private final HistoricoAlteracoesService historico;

    /** Documento vinculado, com numero, status e vigencia lidos do Customs. */
    public record DocumentoVinculado(Tipo tipo, UUID id, String numero, String status, LocalDate vigencia) {
    }

    /** Visao da aba Documentacao. */
    public record Visao(Vinculos vinculos, int documentosObrigatorios, int documentosPresentes,
            List<DocumentoVinculado> documentos) {
    }

    /** Documento criado ou reutilizado por "Gerar Documentos". */
    public record DocumentoGerado(Tipo tipo, UUID id, String numero, String status) {
    }

    /** Documento nao gerado por faltar dado no embarque. */
    public record Omitido(Tipo documento, List<String> camposFaltantes) {
    }

    /** Resultado de "Gerar Documentos". */
    public record Resultado(List<DocumentoGerado> criados, List<DocumentoGerado> reutilizados,
            List<Omitido> omitidos) {
    }

    // ---- consulta ----

    @Transactional(readOnly = true)
    public Visao obter(UUID id) {
        UUID org = currentOrg();
        EmbarqueLinha linha = linha(org, id);
        return visao(org, id, vinculosDe(linha));
    }

    // ---- vinculo ----

    /** Substitui os vinculos do embarque; nulo remove. Todo documento precisa ser do Tenant. */
    @Transactional
    public Visao vincular(UUID id, Vinculos novos) {
        UUID org = currentOrg();
        EmbarqueLinha linha = linha(org, id);
        Vinculos antes = vinculosDe(linha);
        validarDoTenant(org, id, novos);
        if (!antes.equals(novos)) {
            vinculos.bloquear(org, id);
            vinculos.gravar(org, userId(), id, novos);
            Map<String, Object> alterados = diff(antes, novos);
            historico.registrar(HistoricoAlteracao.Tipo.EMBARQUE, id, "VINCULO_DOCUMENTOS", alterados);
        }
        return visao(org, id, novos);
    }

    private void validarDoTenant(UUID org, UUID id, Vinculos v) {
        List<Referencia> refs = referencias(id, v);
        List<Documento> achados = refs.isEmpty() ? List.of() : leitura.consultar(org, refs);
        List<FieldIssue> erros = new ArrayList<>();
        for (Referencia r : refs) {
            boolean existe = achados.stream()
                    .anyMatch(d -> d.tipo() == r.tipo() && Objects.equals(d.chave(), r.chave()));
            if (!existe) {
                erros.add(new FieldIssue(campo(r.tipo()), MSG_NAO_ENCONTRADO));
            }
        }
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
    }

    // ---- gerar documentos ----

    /**
     * Cria rascunhos de DU-E, Invoice, Packing List e BL com os dados do embarque. Documentos ja
     * vinculados (ou ligados ao embarque pelo lado do documento) sao reutilizados; os que dependem
     * de dado ausente voltam em {@code omitidos}. Executar de novo nao cria nada novo.
     */
    @Transactional
    public Resultado gerar(UUID id) {
        UUID org = currentOrg();
        UUID userId = userId();
        EmbarqueLinha linha = linha(org, id);
        vinculos.bloquear(org, id);
        Vinculos atual = vinculosDe(linha);

        UUID dueId = atual.dueId();
        UUID invoiceId = atual.invoiceId();
        UUID packingListId = atual.packingListId();
        UUID blId = atual.billOfLadingId();
        // Documentos que ja apontam para o embarque pelo lado do documento contam como vinculados.
        if (packingListId == null) {
            packingListId = vinculos.packingListDoEmbarque(org, id).orElse(null);
        }
        if (blId == null) {
            blId = vinculos.billOfLadingDoEmbarque(org, id).orElse(null);
        }
        if (packingListId == null && invoiceId != null) {
            packingListId = vinculos.packingListDaInvoice(org, invoiceId).orElse(null);
        }

        Map<Tipo, DocumentoGerado> reutilizados = new EnumMap<>(Tipo.class);
        Map<Tipo, DocumentoGerado> criados = new EnumMap<>(Tipo.class);
        List<Omitido> omitidos = new ArrayList<>();
        Map<Tipo, UUID> existentes = new EnumMap<>(Tipo.class);
        putSe(existentes, Tipo.DUE, dueId);
        putSe(existentes, Tipo.INVOICE, invoiceId);
        putSe(existentes, Tipo.PACKING_LIST, packingListId);
        putSe(existentes, Tipo.BL, blId);
        Map<Tipo, Documento> lidos = ler(org, id, existentes);
        for (Map.Entry<Tipo, UUID> e : existentes.entrySet()) {
            Documento d = lidos.get(e.getKey());
            reutilizados.put(e.getKey(), new DocumentoGerado(e.getKey(), e.getValue(),
                    d == null ? null : d.numero(), d == null ? null : d.status()));
        }

        DadosEmbarque dados = null;

        // DU-E
        if (dueId == null) {
            List<String> faltam = faltantes(linha, "exporterId", "importerId", "portDestinationId", "incoterm");
            if (faltam.isEmpty()) {
                dados = dados(org, linha);
                DocumentoCriado c = criacao.criarDue(org, userId, dados);
                dueId = c.id();
                criados.put(Tipo.DUE, gerado(Tipo.DUE, c));
            } else {
                omitidos.add(new Omitido(Tipo.DUE, faltam));
            }
        }
        // Invoice
        if (invoiceId == null) {
            List<String> faltam = faltantes(linha, "importerId", "incoterm", "portOriginId", "portDestinationId");
            if (faltam.isEmpty()) {
                dados = dados == null ? dados(org, linha) : dados;
                DocumentoCriado c = criacao.criarInvoice(org, userId, dados, dueId);
                invoiceId = c.id();
                criados.put(Tipo.INVOICE, gerado(Tipo.INVOICE, c));
            } else {
                omitidos.add(new Omitido(Tipo.INVOICE, faltam));
            }
        }
        // Packing List (nasce da invoice)
        if (packingListId == null) {
            if (invoiceId == null) {
                omitidos.add(new Omitido(Tipo.PACKING_LIST, List.of(INVOICE_ID)));
            } else {
                DocumentoCriado c = criacao.criarPackingList(org, userId, invoiceId);
                packingListId = c.id();
                criados.put(Tipo.PACKING_LIST, gerado(Tipo.PACKING_LIST, c));
            }
        }
        // BL
        if (blId == null) {
            List<String> faltam = faltantes(linha, "importerId", "portOriginId", "portDestinationId");
            if (faltam.isEmpty()) {
                dados = dados == null ? dados(org, linha) : dados;
                DocumentoCriado c = criacao.criarBillOfLading(org, userId, dados, invoiceId, dueId);
                blId = c.id();
                criados.put(Tipo.BL, gerado(Tipo.BL, c));
            } else {
                omitidos.add(new Omitido(Tipo.BL, faltam));
            }
        }

        Vinculos novos = new Vinculos(dueId, atual.reId(), invoiceId, packingListId, atual.certificateId(), blId);
        if (!novos.equals(atual)) {
            vinculos.gravar(org, userId, id, novos);
        }
        if (!criados.isEmpty() || !novos.equals(atual)) {
            historico.registrar(HistoricoAlteracao.Tipo.EMBARQUE, id, "GERACAO_DOCUMENTOS",
                    campos(criados, reutilizados, omitidos, atual, novos));
        }
        return new Resultado(new ArrayList<>(criados.values()),
                new ArrayList<>(reutilizados.values()), omitidos);
    }

    /** Dados do embarque para o pre-preenchimento (nomes resolvidos; nada e gravado no embarque). */
    private DadosEmbarque dados(UUID org, EmbarqueLinha l) {
        List<ContainerLinha> cs = consulta.containersDe(org, List.of(l.id())).getOrDefault(l.id(), List.of());
        List<String> numeros = new ArrayList<>();
        BigDecimal peso = null;
        for (ContainerLinha c : cs) {
            if (c.numero() != null && !c.numero().isBlank()) {
                numeros.add(c.numero());
            }
            if (c.grossWeight() != null) {
                peso = peso == null ? c.grossWeight() : peso.add(c.grossWeight());
            }
        }
        return new DadosEmbarque(l.id(), l.exportId(), l.exporterName(), l.importerId(), l.importerName(),
                l.incoterm(), l.modal(), l.portoOrigemNome(), l.portoDestinoNome(), l.navioId(),
                l.transportadoraId(), numeros, peso);
    }

    /** Campos do embarque (nomes do contrato) ausentes entre os necessarios ao documento. */
    private static List<String> faltantes(EmbarqueLinha l, String... necessarios) {
        List<String> faltam = new ArrayList<>();
        for (String campo : necessarios) {
            boolean presente = switch (campo) {
                case "exporterId" -> l.exporterId() != null;
                case "importerId" -> l.importerId() != null;
                case "portOriginId" -> l.portoOrigemId() != null;
                case "portDestinationId" -> l.portoDestinoId() != null;
                case "incoterm" -> l.incoterm() != null && !l.incoterm().isBlank();
                default -> true;
            };
            if (!presente) {
                faltam.add(campo);
            }
        }
        return faltam;
    }

    private static DocumentoGerado gerado(Tipo tipo, DocumentoCriado c) {
        return new DocumentoGerado(tipo, c.id(), c.numero(), c.status());
    }

    private static void putSe(Map<Tipo, UUID> m, Tipo tipo, UUID id) {
        if (id != null) {
            m.put(tipo, id);
        }
    }

    // ---- leitura do Customs ----

    private Visao visao(UUID org, UUID embarqueId, Vinculos v) {
        List<Referencia> refs = referencias(embarqueId, v);
        List<Documento> lidos = refs.isEmpty() ? List.of() : leitura.consultar(org, refs);
        List<DocumentoVinculado> docs = new ArrayList<>();
        for (Referencia r : refs) {
            Documento d = lidos.stream()
                    .filter(x -> x.tipo() == r.tipo() && Objects.equals(x.chave(), r.chave())).findFirst()
                    .orElse(null);
            docs.add(new DocumentoVinculado(r.tipo(), r.documentoId(), d == null ? null : d.numero(),
                    d == null ? null : d.status(), d == null ? null : d.vigencia()));
        }
        int presentes = 0;
        for (UUID doc : new UUID[] {v.dueId(), v.reId(), v.invoiceId(), v.packingListId(), v.billOfLadingId()}) {
            if (doc != null) {
                presentes++;
            }
        }
        return new Visao(v, IndicadoresListaEmbarquesService.DOCUMENTOS_OBRIGATORIOS, presentes, docs);
    }

    private Map<Tipo, Documento> ler(UUID org, UUID embarqueId, Map<Tipo, UUID> docs) {
        Map<Tipo, Documento> out = new EnumMap<>(Tipo.class);
        if (docs.isEmpty()) {
            return out;
        }
        List<Referencia> refs = new ArrayList<>();
        docs.forEach((tipo, doc) -> refs.add(new Referencia(embarqueId, tipo, doc)));
        for (Documento d : leitura.consultar(org, refs)) {
            out.put(d.tipo(), d);
        }
        return out;
    }

    private static List<Referencia> referencias(UUID embarqueId, Vinculos v) {
        List<Referencia> refs = new ArrayList<>();
        add(refs, embarqueId, Tipo.DUE, v.dueId());
        add(refs, embarqueId, Tipo.RE, v.reId());
        add(refs, embarqueId, Tipo.INVOICE, v.invoiceId());
        add(refs, embarqueId, Tipo.PACKING_LIST, v.packingListId());
        add(refs, embarqueId, Tipo.CERTIFICADO, v.certificateId());
        add(refs, embarqueId, Tipo.BL, v.billOfLadingId());
        return refs;
    }

    private static void add(List<Referencia> refs, UUID chave, Tipo tipo, UUID doc) {
        if (doc != null) {
            refs.add(new Referencia(chave, tipo, doc));
        }
    }

    private static Vinculos vinculosDe(EmbarqueLinha l) {
        return new Vinculos(l.dueId(), l.reId(), l.invoiceId(), l.packingListId(), l.certificateId(),
                l.billOfLadingId());
    }

    private static String campo(Tipo tipo) {
        return switch (tipo) {
            case DUE -> DUE_ID;
            case RE -> RE_ID;
            case INVOICE -> INVOICE_ID;
            case PACKING_LIST -> PACKING_LIST_ID;
            case CERTIFICADO -> CERTIFICATE_ID;
            case BL -> BILL_OF_LADING_ID;
        };
    }

    // ---- historico ----

    private static Map<String, Object> diff(Vinculos antes, Vinculos depois) {
        Map<String, Object> m = new LinkedHashMap<>();
        mudanca(m, DUE_ID, antes.dueId(), depois.dueId());
        mudanca(m, RE_ID, antes.reId(), depois.reId());
        mudanca(m, INVOICE_ID, antes.invoiceId(), depois.invoiceId());
        mudanca(m, PACKING_LIST_ID, antes.packingListId(), depois.packingListId());
        mudanca(m, CERTIFICATE_ID, antes.certificateId(), depois.certificateId());
        mudanca(m, BILL_OF_LADING_ID, antes.billOfLadingId(), depois.billOfLadingId());
        return m;
    }

    private static void mudanca(Map<String, Object> m, String campo, UUID de, UUID para) {
        if (!Objects.equals(de, para)) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("de", de == null ? null : de.toString());
            c.put("para", para == null ? null : para.toString());
            m.put(campo, c);
        }
    }

    private static Map<String, Object> campos(Map<Tipo, DocumentoGerado> criados,
            Map<Tipo, DocumentoGerado> reutilizados, List<Omitido> omitidos, Vinculos antes, Vinculos depois) {
        Map<String, Object> m = new LinkedHashMap<>(diff(antes, depois));
        m.put("criados", resumo(criados));
        m.put("reutilizados", resumo(reutilizados));
        List<String> om = new ArrayList<>();
        for (Omitido o : omitidos) {
            om.add(o.documento() + ": " + String.join(",", o.camposFaltantes()));
        }
        m.put("omitidos", om);
        return m;
    }

    private static List<String> resumo(Map<Tipo, DocumentoGerado> docs) {
        List<String> out = new ArrayList<>();
        for (DocumentoGerado d : docs.values()) {
            out.add(d.tipo() + ":" + (d.numero() == null ? d.id() : d.numero()));
        }
        return out;
    }

    // ---- contexto ----

    private EmbarqueLinha linha(UUID org, UUID id) {
        return consulta.porId(org, id)
                .orElseThrow(() -> LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + id));
    }

    private static UUID currentOrg() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID userId() {
        OrganizationContext ctx = OrganizationContextHolder.current();
        return ctx.userId();
    }
}
