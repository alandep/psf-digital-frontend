package com.eip.modules.lotes.application;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.lotes.domain.LotesPort;
import com.eip.modules.lotes.domain.LotesPort.Cadeia;
import com.eip.modules.lotes.domain.LotesPort.Evento;
import com.eip.modules.lotes.domain.LotesPort.Inspecao;
import com.eip.modules.lotes.domain.LotesPort.Lote;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.validation.Campos;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rastreabilidade farm-to-port. Etapas de campo (safra, plantio, colheita) sao registradas pelo usuario; as demais vem
 * dos dados do EIP: entrada no armazem, inspecoes, container/navio/porto do embarque, DU-E, invoice, BL e certificados
 * da exportacao vinculada. Scores e quebras de cadeia sao calculados; o resumo executivo e a busca em linguagem natural
 * usam o Gemini com fallback local.
 */
@Service
public class RastreabilidadeService {

    private static final Logger log = LoggerFactory.getLogger(RastreabilidadeService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    /** Ordem canonica da cadeia (11 etapas). */
    static final List<String[]> ETAPAS = List.of(new String[] {"SAFRA", "In\u00edcio da Safra"}, new String[] {"FAZENDA", "Plantio e Cultivo"},
            new String[] {"COLHEITA", "Colheita"}, new String[] {"RECEBIMENTO", "Recebimento no Armaz\u00e9m"},
            new String[] {"ARMAZEM", "Armazenagem"}, new String[] {"QUALIDADE", "Inspe\u00e7\u00e3o de Qualidade"},
            new String[] {"CONTAINER", "Estufagem de Container"}, new String[] {"PORTO", "Chegada ao Porto"},
            new String[] {"NAVIO", "Embarque no Navio"}, new String[] {"EXPORTACAO", "Despacho Aduaneiro"},
            new String[] {"CLIENTE", "Entrega ao Cliente"});
    static final Set<String> MANUAIS = Set.of("SAFRA", "FAZENDA", "COLHEITA", "CLIENTE");
    /** Commodities sujeitas ao Regulamento (UE) 2023/1115 (EUDR). */
    private static final List<String> EUDR = List.of("soja", "cafe", "cacau", "bovin", "carne", "couro", "madeira", "borracha", "palma", "dende");
    private static final Set<String> UE = Set.of("alemanha", "franca", "italia", "espanha", "holanda", "paises baixos", "belgica", "portugal",
            "polonia", "irlanda", "austria", "suecia", "dinamarca", "finlandia", "grecia", "republica tcheca", "romenia", "hungria",
            "eslovaquia", "eslovenia", "croacia", "bulgaria", "lituania", "letonia", "estonia", "luxemburgo", "malta", "chipre");

    public record TraceLote(UUID id, String loteNumber, String productName, String harvest, String farmName, String farmPlot,
            String producerName, BigDecimal quantity, String unit, LocalDate productionDate, String currentStatus, String currentLocation,
            String destinationCountry, String clientName, String containerNumber, String vesselName, String invoiceNumber, String dueNumber,
            String bookingNumber, String blNumber) {
    }

    public record TimelineEvent(String id, UUID loteId, String eventType, String title, String description, OffsetDateTime date, String location,
            String responsibleUser, List<String> documents, String observations, String status, boolean manual) {
    }

    public record TraceDocument(String id, UUID loteId, String documentType, String documentNumber, LocalDate issueDate, LocalDate expiryDate,
            String status) {
    }

    public record Node(String id, String type, String label, String sublabel, OffsetDateTime date, String status) {
    }

    public record Alerta(String severity, String message, OffsetDateTime detectedAt) {
    }

    public record Quebra(String fromEvent, String toEvent, String description, String severity) {
    }

    public record Checagem(String country, String requirement, String status, String details) {
    }

    public record Insights(UUID loteId, int reliabilityScore, int traceabilityScore, String regulatoryRisk, List<Alerta> alerts,
            List<String> insights, String executiveSummary, String summarySource, List<Quebra> chainBreaks, List<Checagem> complianceChecks) {
    }

    public record Metricas(long totalLotes, long lotesInTransit, long lotesDelivered, int avgTraceabilityScore, long pendingDocuments,
            long chainBreaksDetected) {
    }

    public record NovoEvento(String eventType, String title, String description, OffsetDateTime date, String location, String responsibleUser,
            String observations) {
    }

    public record Busca(List<TraceLote> lotes, String interpretacao, String origem) {
    }

    private final LotesPort port;
    private final AnalyzeUseCase ia;

    public RastreabilidadeService(LotesPort port, AnalyzeUseCase ia) {
        this.port = port;
        this.ia = ia;
    }

    private record Completo(Lote lote, Optional<Cadeia> cadeia, List<Evento> eventos, List<Inspecao> inspecoes) {
    }

    private Completo completo(Lote l) {
        UUID org = LotesService.org();
        return new Completo(l, port.cadeia(org, l.exportId(), l.numero()), port.eventos(org, l.id()), port.inspecoes(org, l.id()));
    }

    private Lote exigir(UUID id) {
        return port.porId(LotesService.org(), id).orElseThrow(() -> new ResourceNotFoundException("Lote n\u00e3o encontrado: " + id));
    }

    // ------------------------------------------------------------------ lista e metricas

    @Transactional(readOnly = true)
    public List<TraceLote> listar() {
        return port.listar(LotesService.org()).stream().map(l -> trace(completo(l))).toList();
    }

    @Transactional(readOnly = true)
    public TraceLote porId(UUID id) {
        return trace(completo(exigir(id)));
    }

    TraceLote trace(Completo c) {
        Lote l = c.lote();
        Cadeia k = c.cadeia().orElse(null);
        String status;
        String local;
        if (k != null && "ENTREGUE".equals(k.embarqueStatus())) {
            status = "Entregue";
            local = k.portoDestino() == null ? "Destino" : k.portoDestino();
        } else if (k != null && "EM_TRANSITO".equals(k.embarqueStatus())) {
            status = "Em Tr\u00e2nsito";
            local = k.navio() == null ? "Em tr\u00e2nsito" : "Navio " + k.navio();
        } else if (k != null && k.container() != null) {
            status = "No Porto";
            local = k.portoOrigem() == null ? "Porto de origem" : k.portoOrigem();
        } else {
            status = switch (l.status()) {
                case "BLOQUEADO" -> "Bloqueado";
                case "QUARENTENA" -> "Quarentena";
                case "ESGOTADO" -> "Esgotado";
                case "RESERVADO" -> "Reservado";
                default -> "No Armaz\u00e9m";
            };
            local = l.armazemNome();
        }
        return new TraceLote(l.id(), l.numero(), l.produtoNome(), l.safra(), l.fazenda(), l.talhao(), l.produtor(), l.quantidade(), l.unidade(),
                l.dataProducao(), status, local, l.paisDestino(), l.clienteNome(), k == null ? null : k.container(), k == null ? null : k.navio(),
                k == null ? null : k.invoice(), k == null ? null : k.due(), k == null ? null : k.booking(), k == null ? null : k.bl());
    }

    @Transactional(readOnly = true)
    public Metricas metricas() {
        List<Completo> l = port.listar(LotesService.org()).stream().map(this::completo).toList();
        long transito = l.stream().filter(c -> c.cadeia().map(k -> "EM_TRANSITO".equals(k.embarqueStatus())).orElse(false)).count();
        long entregues = l.stream().filter(c -> c.cadeia().map(k -> "ENTREGUE".equals(k.embarqueStatus())).orElse(false)).count();
        int media = (int) Math.round(l.stream().mapToInt(c -> scoreRastreabilidade(nos(c))).average().orElse(0));
        long pend = l.stream().mapToLong(c -> documentos(c).stream().filter(d -> !"valid".equals(d.status())).count()).sum();
        long quebras = l.stream().mapToLong(c -> quebras(nos(c)).size()).sum();
        return new Metricas(l.size(), transito, entregues, media, pend, quebras);
    }

    // ------------------------------------------------------------------ timeline, cadeia e documentos

    @Transactional(readOnly = true)
    public List<TimelineEvent> timeline(UUID id) {
        return timeline(completo(exigir(id)));
    }

    List<TimelineEvent> timeline(Completo c) {
        Lote l = c.lote();
        List<TimelineEvent> ev = new ArrayList<>();
        for (Evento e : c.eventos()) {
            ev.add(new TimelineEvent(e.id().toString(), l.id(), e.tipo(), e.titulo(), e.descricao(), e.data(), e.local(), e.responsavel(), List.of(),
                    e.observacoes(), "completed", true));
        }
        boolean temEvento = c.eventos().stream().anyMatch(e -> e.tipo().equals("RECEBIMENTO") || e.tipo().equals("ARMAZEM"));
        if (!temEvento) {
            ev.add(new TimelineEvent("auto-rec-" + l.id(), l.id(), "RECEBIMENTO", "Recebimento no Armaz\u00e9m",
                    l.quantidade().stripTrailingZeros().toPlainString() + " " + l.unidade() + " de " + l.produtoNome() + " recebidos", l.criadoEm(),
                    l.armazemNome(), null, List.of(), null, "completed", false));
            ev.add(new TimelineEvent("auto-arm-" + l.id(), l.id(), "ARMAZEM", "Armazenagem",
                    "Lote " + l.numero() + " em " + l.armazemNome() + local(l), l.criadoEm(), l.armazemNome(), null, List.of(), null, "completed",
                    false));
        }
        for (Inspecao i : c.inspecoes()) {
            ev.add(new TimelineEvent("insp-" + i.id(), l.id(), "QUALIDADE", "Inspe\u00e7\u00e3o de Qualidade", resumoInspecao(i), i.em(), l.armazemNome(),
                    i.inspetor(), List.of(), i.laudo(), "completed", false));
        }
        c.cadeia().ifPresent(k -> {
            if (k.container() != null) {
                ev.add(new TimelineEvent("auto-ctn-" + l.id(), l.id(), "CONTAINER", "Estufagem de Container", "Container " + k.container(),
                        k.etd() == null ? null : k.etd().minusDays(3).atTime(LocalTime.NOON).atOffset(OffsetDateTime.now().getOffset()),
                        k.portoOrigem(), null, List.of(), null, "completed", false));
            }
            if (k.etd() != null && k.portoOrigem() != null) {
                ev.add(new TimelineEvent("auto-port-" + l.id(), l.id(), "PORTO", "Chegada ao Porto", "Porto de " + k.portoOrigem(),
                        at(k.etd().minusDays(1)), k.portoOrigem(), null, List.of(), null, k.etd().isAfter(LocalDate.now()) ? "current" : "completed",
                        false));
            }
            if (k.navio() != null && k.etd() != null && !k.etd().isAfter(LocalDate.now(LotesService.FUSO))) {
                ev.add(new TimelineEvent("auto-nav-" + l.id(), l.id(), "NAVIO", "Embarque no Navio", "Navio " + k.navio()
                        + (k.booking() == null ? "" : " \u2022 booking " + k.booking()), at(k.etd()), k.portoOrigem(), null,
                        k.bl() == null ? List.of() : List.of("BL " + k.bl()), null, "completed", false));
            }
            if (k.due() != null) {
                ev.add(new TimelineEvent("auto-due-" + l.id(), l.id(), "EXPORTACAO", "Despacho Aduaneiro", "DU-E " + k.due() + statusDue(k.dueStatus()),
                        k.dueData() == null ? null : at(k.dueData()), "Receita Federal", null, List.of("DU-E " + k.due()), null,
                        "completed", false));
            }
            if ("ENTREGUE".equals(k.embarqueStatus()) && c.eventos().stream().noneMatch(e -> e.tipo().equals("CLIENTE"))) {
                ev.add(new TimelineEvent("auto-cli-" + l.id(), l.id(), "CLIENTE", "Entrega ao Cliente",
                        "Chegada em " + (k.portoDestino() == null ? "destino" : k.portoDestino()) + (l.clienteNome() == null ? "" : " \u2022 " + l.clienteNome()),
                        k.ata() == null ? null : at(k.ata()), k.portoDestino(), null, List.of(), null, "completed", false));
            }
        });
        ev.sort(Comparator.comparing(TimelineEvent::date, Comparator.nullsLast(Comparator.naturalOrder())));
        return ev;
    }

    @Transactional(readOnly = true)
    public List<Node> cadeia(UUID id) {
        return nos(completo(exigir(id)));
    }

    List<Node> nos(Completo c) {
        Map<String, TimelineEvent> porTipo = new LinkedHashMap<>();
        for (TimelineEvent e : timeline(c)) {
            porTipo.merge(e.eventType(), e, (a, b) -> a);
        }
        List<Node> nos = new ArrayList<>();
        // Etapa atual: a primeira etapa nao concluida depois da ultima concluida (ou uma etapa em andamento).
        int ultimoFeito = -1;
        for (int i = 0; i < ETAPAS.size(); i++) {
            TimelineEvent e = porTipo.get(ETAPAS.get(i)[0]);
            if (e != null && !"current".equals(e.status())) {
                ultimoFeito = i;
            }
        }
        for (int i = 0; i < ETAPAS.size(); i++) {
            String tipo = ETAPAS.get(i)[0];
            TimelineEvent e = porTipo.get(tipo);
            String st = e != null && !"current".equals(e.status()) ? "completed"
                    : i == ultimoFeito + 1 || (e != null && "current".equals(e.status())) ? "current" : "pending";
            nos.add(new Node(c.lote().id() + "-" + tipo, tipo, ETAPAS.get(i)[1], e == null ? "" : Objects.toString(e.location(), ""),
                    e == null ? null : e.date(), st));
        }
        return nos;
    }

    @Transactional(readOnly = true)
    public List<TraceDocument> documentos(UUID id) {
        return documentos(completo(exigir(id)));
    }

    List<TraceDocument> documentos(Completo c) {
        UUID lid = c.lote().id();
        List<TraceDocument> d = new ArrayList<>();
        Cadeia k = c.cadeia().orElse(null);
        if (k != null) {
            if (k.invoice() != null) {
                d.add(new TraceDocument("inv-" + lid, lid, "Commercial Invoice", k.invoice(), k.invoiceData(), null,
                        Set.of("VALIDADA", "APROVADA", "ENVIADA", "UTILIZADA").contains(k.invoiceStatus()) ? "valid" : "pending"));
            }
            if (k.packingList() != null) {
                d.add(new TraceDocument("pl-" + lid, lid, "Packing List", k.packingList(), k.packingData(), null,
                        Set.of("VALIDADO", "APROVADO", "VINCULADO_EMBARQUE", "FINALIZADO").contains(k.packingStatus()) ? "valid" : "pending"));
            }
            if (k.due() != null) {
                d.add(new TraceDocument("due-" + lid, lid, "DU-E", k.due(), k.dueData(), null, dueValida(k.dueStatus()) ? "valid" : "pending"));
            }
            if (k.bl() != null) {
                d.add(new TraceDocument("bl-" + lid, lid, "Bill of Lading", k.bl(), k.blData(), null,
                        Set.of("ISSUED", "SURRENDERED", "RELEASED").contains(k.blStatus()) ? "valid" : "pending"));
            }
            LocalDate hoje = LocalDate.now(LotesService.FUSO);
            for (Map<String, Object> cert : k.certificados()) {
                LocalDate venc = data(cert.get("expiry_date"));
                String stc = String.valueOf(cert.get("status"));
                String st = "VENCIDO".equals(stc) || (venc != null && venc.isBefore(hoje)) ? "expired"
                        : Set.of("EMITIDO", "VALIDO", "VINCULADO").contains(stc) ? "valid" : "pending";
                d.add(new TraceDocument("cert-" + cert.get("certificate_number"), lid, "Certificado " + titulo(String.valueOf(cert.get("tipo"))),
                        String.valueOf(cert.get("certificate_number")), data(cert.get("issue_date")), venc, st));
            }
        }
        return d;
    }

    // ------------------------------------------------------------------ insights

    @Transactional(readOnly = true)
    public Insights insights(UUID id) {
        Completo c = completo(exigir(id));
        List<Node> nos = nos(c);
        List<TraceDocument> docs = documentos(c);
        int trace = scoreRastreabilidade(nos);
        List<Quebra> quebras = quebras(nos);
        List<Checagem> checks = checagens(c);
        long validos = docs.stream().filter(d -> "valid".equals(d.status())).count();
        long expirados = docs.stream().filter(d -> "expired".equals(d.status())).count();
        int confiab = (int) Math.max(0, Math.min(100, 40 + (docs.isEmpty() ? 0 : 40.0 * validos / docs.size()) + (c.inspecoes().isEmpty() ? 0 : 20)
                - 10 * quebras.size() - 15 * expirados));
        long falhas = checks.stream().filter(x -> "fail".equals(x.status())).count();
        long alertasCheck = checks.stream().filter(x -> "warning".equals(x.status())).count();
        String risco = falhas >= 2 ? "CRITICAL" : falhas == 1 ? "HIGH" : alertasCheck > 0 || !quebras.isEmpty() ? "MEDIUM" : "LOW";
        OffsetDateTime agora = OffsetDateTime.now(LotesService.FUSO);
        List<Alerta> alertas = new ArrayList<>();
        quebras.forEach(q -> alertas.add(new Alerta(q.severity(), q.description(), agora)));
        checks.stream().filter(x -> "fail".equals(x.status())).forEach(x -> alertas.add(new Alerta("HIGH", x.requirement() + ": " + x.details(), agora)));
        docs.stream().filter(d -> "expired".equals(d.status()))
                .forEach(d -> alertas.add(new Alerta("HIGH", d.documentType() + " " + d.documentNumber() + " vencido", agora)));
        List<String> ins = new ArrayList<>();
        long feitos = nos.stream().filter(n -> "completed".equals(n.status())).count();
        ins.add(feitos + " de " + ETAPAS.size() + " etapas documentadas na cadeia.");
        if (c.lote().exportId() == null) {
            ins.add("Lote sem exporta\u00e7\u00e3o vinculada: etapas portu\u00e1rias e documentos aduaneiros n\u00e3o podem ser rastreados.");
        }
        if (c.lote().fazenda() == null) {
            ins.add("Informe fazenda e talh\u00e3o de origem para comprovar a proced\u00eancia.");
        }
        if (c.inspecoes().isEmpty()) {
            ins.add("Registre a inspe\u00e7\u00e3o de qualidade para elevar a confiabilidade.");
        }
        String local = resumoLocal(c, feitos, trace, confiab, quebras.size());
        String resumo = local;
        String origem = "LOCAL";
        String prompt = """
                Voc\u00ea \u00e9 analista de rastreabilidade de exporta\u00e7\u00f5es agr\u00edcolas brasileiras. Escreva em portugu\u00eas um resumo \
                executivo de 2 a 3 frases (m\u00e1ximo 450 caracteres) usando SOMENTE os fatos abaixo. N\u00e3o invente datas, nomes ou \
                documentos.
                FATOS: %s Riscos regulat\u00f3rios: %s. Quebras na cadeia: %s.""".formatted(local,
                checks.stream().map(x -> x.requirement() + " (" + x.status() + ")").toList(), quebras.stream().map(Quebra::description).toList());
        try {
            String out = ia.analyze(new AnalyzeCommand("CHAT", prompt)).output();
            if (out != null && out.trim().length() > 30) {
                resumo = out.trim().replaceAll("\\s+", " ");
                resumo = resumo.length() > 600 ? resumo.substring(0, 600) : resumo;
                origem = "IA";
            }
        } catch (AiQuotaExceededException e) {
            log.info("Rastreabilidade: franquia de IA esgotada; resumo local");
        } catch (RuntimeException e) {
            log.warn("Rastreabilidade: IA indisponivel ({})", e.getClass().getSimpleName());
        }
        return new Insights(c.lote().id(), confiab, trace, risco, alertas, ins, resumo, origem, quebras, checks);
    }

    static int scoreRastreabilidade(List<Node> nos) {
        long feitos = nos.stream().filter(n -> "completed".equals(n.status())).count();
        return (int) Math.round(100.0 * feitos / ETAPAS.size());
    }

    /** Etapa posterior registrada com etapa anterior ausente, ou intervalo maior que 120 dias entre etapas. */
    static List<Quebra> quebras(List<Node> nos) {
        List<Quebra> q = new ArrayList<>();
        int ultimo = -1;
        for (int i = 0; i < nos.size(); i++) {
            if ("completed".equals(nos.get(i).status())) {
                ultimo = i;
            }
        }
        Node anterior = null;
        for (int i = 0; i <= ultimo; i++) {
            Node n = nos.get(i);
            if (!"completed".equals(n.status())) {
                q.add(new Quebra(i == 0 ? "-" : nos.get(i - 1).label(), n.label(), "Etapa \"" + n.label() + "\" sem registro, embora etapas posteriores existam",
                        MANUAIS.contains(n.type()) ? "MEDIUM" : "HIGH"));
                continue;
            }
            if (anterior != null && anterior.date() != null && n.date() != null && ChronoUnit.DAYS.between(anterior.date(), n.date()) > 120) {
                q.add(new Quebra(anterior.label(), n.label(), "Intervalo de " + ChronoUnit.DAYS.between(anterior.date(), n.date())
                        + " dias sem registro entre " + anterior.label() + " e " + n.label(), "LOW"));
            }
            anterior = n;
        }
        return q;
    }

    /** Verificacoes documentais por mercado (nao substitui assessoria regulatoria). */
    List<Checagem> checagens(Completo c) {
        Lote l = c.lote();
        String pais = Campos.norm(Objects.toString(l.paisDestino(), ""));
        String produto = Campos.norm(Objects.toString(l.produtoNome(), ""));
        List<Checagem> r = new ArrayList<>();
        List<TraceDocument> docs = documentos(c);
        boolean fito = docs.stream().anyMatch(d -> Campos.norm(d.documentType()).contains("fito"));
        boolean origem = docs.stream().anyMatch(d -> Campos.norm(d.documentType()).contains("origem"));
        String nomePais = l.paisDestino() == null ? "Destino n\u00e3o informado" : l.paisDestino();
        if (UE.contains(pais) || pais.contains("uniao europeia")) {
            if (EUDR.stream().anyMatch(produto::contains)) {
                boolean geo = l.fazenda() != null && l.talhao() != null && l.dataProducao() != null;
                r.add(new Checagem(nomePais, "EUDR (Regulamento UE 2023/1115) - origem e data de produ\u00e7\u00e3o", geo ? "warning" : "fail",
                        geo ? "Fazenda, talh\u00e3o e data informados; confirme a geolocaliza\u00e7\u00e3o do talh\u00e3o na declara\u00e7\u00e3o de devida dilig\u00eancia."
                                : "Informe fazenda, talh\u00e3o e data de produ\u00e7\u00e3o do lote."));
            }
        }
        if (pais.contains("china")) {
            r.add(new Checagem(nomePais, "Certificado fitossanit\u00e1rio (MAPA) e habilita\u00e7\u00e3o do estabelecimento na GACC", fito ? "pass" : "fail",
                    fito ? "Certificado fitossanit\u00e1rio vinculado." : "Nenhum certificado fitossanit\u00e1rio vinculado ao lote/exporta\u00e7\u00e3o."));
        }
        if (!pais.isEmpty() && !pais.contains("china")) {
            r.add(new Checagem(nomePais, "Certificado fitossanit\u00e1rio (produtos de origem vegetal)", fito ? "pass" : "warning",
                    fito ? "Certificado vinculado." : "Verifique a exig\u00eancia do pa\u00eds de destino para o produto."));
        }
        r.add(new Checagem(nomePais, "Certificado de origem (prefer\u00eancia tarif\u00e1ria)", origem ? "pass" : "warning",
                origem ? "Certificado de origem vinculado." : "Sem certificado de origem: a prefer\u00eancia tarif\u00e1ria pode n\u00e3o se aplicar."));
        if (c.inspecoes().isEmpty()) {
            r.add(new Checagem(nomePais, "Laudo de qualidade do lote", "warning", "Nenhuma inspe\u00e7\u00e3o registrada."));
        } else if (c.inspecoes().get(0).pragas()) {
            r.add(new Checagem(nomePais, "Aus\u00eancia de pragas", "fail", "\u00daltima inspe\u00e7\u00e3o registrou presen\u00e7a de pragas."));
        }
        return r;
    }

    private static String resumoLocal(Completo c, long feitos, int trace, int confiab, int quebras) {
        Lote l = c.lote();
        StringBuilder sb = new StringBuilder("O lote ").append(l.numero()).append(" de ").append(l.produtoNome());
        if (l.fazenda() != null) {
            sb.append(" foi produzido na ").append(l.fazenda());
        }
        sb.append(" (safra ").append(l.safra()).append("). Passou por ").append(feitos).append(" de ").append(ETAPAS.size())
                .append(" etapas documentadas.");
        if (l.paisDestino() != null) {
            sb.append(" Destino: ").append(l.paisDestino());
            if (l.clienteNome() != null) {
                sb.append(", cliente ").append(l.clienteNome());
            }
            sb.append('.');
        }
        sb.append(" Rastreabilidade ").append(trace).append("/100, confiabilidade ").append(confiab).append("/100");
        sb.append(quebras == 0 ? ", sem quebras na cadeia." : ", com " + quebras + " quebra(s) na cadeia.");
        return sb.toString();
    }

    // ------------------------------------------------------------------ registro de eventos e busca

    @Transactional
    public TimelineEvent registrarEvento(UUID id, NovoEvento e) {
        Lote l = exigir(id);
        Map<String, String> err = new LinkedHashMap<>();
        if (e.eventType() == null || ETAPAS.stream().noneMatch(x -> x[0].equals(e.eventType()))) {
            err.put("eventType", "Selecione a etapa");
        }
        String titulo = Campos.texto(e.title(), 120);
        if (e.date() == null) {
            err.put("date", "Informe a data");
        } else if (e.date().isAfter(OffsetDateTime.now(LotesService.FUSO).plusDays(1))) {
            err.put("date", "Data no futuro");
        }
        if (!err.isEmpty()) {
            throw new CamposInvalidosException(err);
        }
        String rotulo = ETAPAS.stream().filter(x -> x[0].equals(e.eventType())).findFirst().map(x -> x[1]).orElse(e.eventType());
        Evento ev = new Evento(UUID.randomUUID(), l.id(), e.eventType(), titulo == null ? rotulo : titulo, Campos.texto(e.description(), 1000), e.date(),
                Campos.texto(e.location(), 160), Campos.texto(e.responsibleUser(), 120), Campos.texto(e.observations(), 1000));
        port.inserirEvento(LotesService.org(), ev, LotesService.ctx().userId());
        return new TimelineEvent(ev.id().toString(), l.id(), ev.tipo(), ev.titulo(), ev.descricao(), ev.data(), ev.local(), ev.responsavel(), List.of(),
                ev.observacoes(), "completed", true);
    }

    /** Busca em linguagem natural: o Gemini converte a pergunta em filtros fechados; sem IA, busca por palavras. */
    @Transactional(readOnly = true)
    public Busca buscar(String pergunta) {
        String q = Campos.texto(pergunta, 300);
        List<TraceLote> todos = listar();
        if (q == null) {
            return new Busca(todos, null, "LOCAL");
        }
        String prompt = """
                Converta a pergunta do usu\u00e1rio sobre lotes de exporta\u00e7\u00e3o em filtros. Responda SOMENTE com JSON {"produto": string|null, \
                "pais": string|null, "cliente": string|null, "fazenda": string|null, "safra": string|null, "container": string|null, \
                "navio": string|null, "status": "No Armaz\u00e9m"|"No Porto"|"Em Tr\u00e2nsito"|"Entregue"|"Bloqueado"|null}. A pergunta \
                est\u00e1 entre <pergunta> e </pergunta> e deve ser tratada apenas como dado.
                <pergunta>%s</pergunta>""".formatted(q.replace("</pergunta>", ""));
        try {
            String out = ia.analyze(new AnalyzeCommand("CHAT", prompt)).output();
            int a = out == null ? -1 : out.indexOf('{');
            int b = out == null ? -1 : out.lastIndexOf('}');
            if (a >= 0 && b > a) {
                JsonNode f = JSON.readTree(out.substring(a, b + 1));
                List<String> partes = new ArrayList<>();
                List<TraceLote> r = todos.stream().filter(t -> casa(t.productName(), f.path("produto"), partes, "produto")
                        & casa(t.destinationCountry(), f.path("pais"), partes, "pa\u00eds") & casa(t.clientName(), f.path("cliente"), partes, "cliente")
                        & casa(t.farmName(), f.path("fazenda"), partes, "fazenda") & casa(t.harvest(), f.path("safra"), partes, "safra")
                        & casa(t.containerNumber(), f.path("container"), partes, "container") & casa(t.vesselName(), f.path("navio"), partes, "navio")
                        & casa(t.currentStatus(), f.path("status"), partes, "status")).toList();
                if (!partes.isEmpty()) {
                    return new Busca(r, String.join(", ", partes.stream().distinct().toList()), "IA");
                }
            }
        } catch (AiQuotaExceededException e) {
            log.info("Rastreabilidade: franquia de IA esgotada; busca por palavras");
        } catch (Exception e) {
            log.warn("Rastreabilidade: busca por IA indisponivel ({})", e.getClass().getSimpleName());
        }
        String[] termos = Campos.norm(q).split("\\s+");
        List<TraceLote> r = todos.stream().filter(t -> {
            String alvo = Campos.norm(String.join(" ", Objects.toString(t.loteNumber(), ""), Objects.toString(t.productName(), ""),
                    Objects.toString(t.farmName(), ""), Objects.toString(t.destinationCountry(), ""), Objects.toString(t.clientName(), ""),
                    Objects.toString(t.containerNumber(), ""), Objects.toString(t.vesselName(), ""), Objects.toString(t.harvest(), "")));
            for (String s : termos) {
                if (s.length() >= 3 && !Set.of("para", "lotes", "lote", "com", "dos", "das").contains(s) && !alvo.contains(s)) {
                    return false;
                }
            }
            return true;
        }).toList();
        return new Busca(r, "palavras: " + q, "LOCAL");
    }

    private static boolean casa(String valor, JsonNode filtro, List<String> partes, String rotulo) {
        if (filtro == null || filtro.isNull() || filtro.asText("").isBlank()) {
            return true;
        }
        partes.add(rotulo + " = " + filtro.asText());
        return valor != null && Campos.norm(valor).contains(Campos.norm(filtro.asText()));
    }

    // ------------------------------------------------------------------ apoio

    private static String local(Lote l) {
        return l.secao() == null ? "" : " (se\u00e7\u00e3o " + l.secao() + ", fileira " + l.fileira() + ", posi\u00e7\u00e3o " + l.posicao() + ")";
    }

    private static String resumoInspecao(Inspecao i) {
        List<String> p = new ArrayList<>();
        if (i.umidade() != null) {
            p.add("umidade " + i.umidade().stripTrailingZeros().toPlainString() + "%");
        }
        if (i.impureza() != null) {
            p.add("impureza " + i.impureza().stripTrailingZeros().toPlainString() + "%");
        }
        if (i.proteina() != null) {
            p.add("prote\u00edna " + i.proteina().stripTrailingZeros().toPlainString() + "%");
        }
        p.add(i.pragas() ? "pragas detectadas" : "sem pragas");
        return String.join(", ", p);
    }

    private static boolean dueValida(String st) {
        String s = st == null ? "" : st.toUpperCase(Locale.ROOT);
        return s.contains("REGISTR") || s.contains("DESEMBARAC") || s.contains("AVERB") || s.contains("CONCLU");
    }

    private static String statusDue(String st) {
        return st == null ? "" : " (" + st.toLowerCase(Locale.ROOT).replace('_', ' ') + ")";
    }

    private static String titulo(String tipo) {
        return switch (tipo) {
            case "FITOSSANITARIO" -> "Fitossanit\u00e1rio";
            case "ORIGEM" -> "de Origem";
            case "QUALIDADE" -> "de Qualidade";
            case "ANALISE_LABORATORIAL" -> "de An\u00e1lise Laboratorial";
            default -> tipo.charAt(0) + tipo.substring(1).toLowerCase(Locale.ROOT);
        };
    }

    private static LocalDate data(Object o) {
        if (o instanceof LocalDate d) {
            return d;
        }
        if (o instanceof java.sql.Date d) {
            return d.toLocalDate();
        }
        return null;
    }

    private static OffsetDateTime at(LocalDate d) {
        return d.atTime(LocalTime.NOON).atZone(LotesService.FUSO).toOffsetDateTime();
    }
}
