package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.customs.api.DocumentosEmbarquePort;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Documento;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Referencia;
import com.eip.modules.customs.api.DocumentosEmbarquePort.Tipo;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Entrada;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.domain.model.LogisticsContract.CongestionLevel;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarqueDoPortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoCadastro;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.EmbarquePortoLinha;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoLinha;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Lista e KPIs da tela de Portos & Terminais (docs/portos-contract.md, secoes 3 e 4). Os
 * indicadores (ocupacao, congestionamento, score logistico, embarques ativos) sao calculados
 * pelo {@link MotorIndicadoresService} sobre os dados persistidos do Tenant; sem capacidade no
 * cadastro ou sem historico o indicador fica em Sem_Dados, nunca estimado. Os filtros sao
 * combinados em E logico e valem igualmente para a lista e para os KPIs.
 */
@Service
@RequiredArgsConstructor
public class PortoApplicationService {

    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 100;
    static final String STATUS_OPERACIONAL = "OPERACIONAL";
    static final String MOTIVO_SEM_SCORE = "Nenhum porto com score logístico";
    /** Campos de cadastro avaliados na completude (secao 4 do contrato). */
    static final int CAMPOS_CADASTRO = 16;

    static final int ENTREGUES_RECENTES = 20;
    static final int JANELA_MOVIMENTO_DIAS = 30;
    static final String MOTIVO_SEM_ESPERA = "Sem embarques entregues com ETA e ATA no porto";
    static final String MOTIVO_SEM_EMBARQUES = "Sem embarques no porto";
    static final String MOTIVO_SEM_ATRACACAO = "Sem registro de atracação";
    static final String MOTIVO_SEM_LIBERACAO = "Sem registro de liberação";
    static final String MOTIVO_SEM_TEMPO_ROTA = "Sem embarques entregues com ETD e ATA na rota";
    static final String MOTIVO_SEM_CUSTO_ROTA = "Sem custo em BRL nos embarques entregues da rota";

    private final PortoConsultaPort consulta;
    private final MotorIndicadoresService motor;
    private final IndicadoresListaEmbarquesService listaMotor;
    private final EmbarqueConsultaPort embarques;
    private final DocumentosEmbarquePort documentos;

    /** Filtros comuns da lista e dos KPIs; nulo ou vazio significa "sem filtro". */
    public record Filtro(
            String q,
            String country,
            String portType,
            String operationalStatus,
            CongestionLevel congestionLevel) {
    }

    /**
     * Porto com os indicadores derivados pelo Motor_Indicadores.
     *
     * @param embarquesAtivos status dos Embarque_Ativo ligados ao porto, por id do embarque
     */
    public record PortoAvaliado(
            PortoLinha linha,
            Indicador<Integer> logisticsScore,
            Indicador<CongestionLevel> congestionLevel,
            Map<UUID, ShipmentStatus> embarquesAtivos) {
    }

    /** Pagina da lista ordenada por nome e id. */
    public record Pagina(List<PortoAvaliado> itens, long total, int page, int size) {
    }

    /** KPIs do conjunto filtrado. */
    public record Kpis(
            int totalPortos,
            int portosOperacionais,
            int portosCongestionados,
            Indicador<Integer> scoreLogisticoMedio,
            long embarquesAtivos) {
    }

    @Transactional(readOnly = true)
    public Pagina listar(Filtro filtro, Integer page, Integer size) {
        int pagina = page == null ? 0 : Math.max(0, page);
        int tamanho = size == null || size < 1 ? TAMANHO_PADRAO : Math.min(size, TAMANHO_MAXIMO);
        List<PortoAvaliado> todos = filtrados(filtro);
        long total = todos.size();
        int de = (int) Math.min((long) pagina * tamanho, total);
        int ate = (int) Math.min((long) pagina * tamanho + tamanho, total);
        return new Pagina(List.copyOf(todos.subList(de, ate)), total, pagina, tamanho);
    }

    @Transactional(readOnly = true)
    public Kpis kpis(Filtro filtro) {
        return kpis(filtrados(filtro), motor);
    }

    // ------------------------------------------------------------------ detalhe

    /** Indicadores operacionais do porto (secao 4 do contrato). */
    public record Indicadores(
            UUID portId,
            Indicador<BigDecimal> avgWaitTime,
            Indicador<BigDecimal> avgBerthingTime,
            Indicador<BigDecimal> avgClearanceTime,
            Indicador<Double> currentOccupancy,
            Indicador<CongestionLevel> congestionLevel,
            Indicador<BigDecimal> dailyMovement,
            int sampleSize,
            Instant lastUpdated) {
    }

    /** Rota (origem x destino) dos embarques do porto. */
    public record Rota(
            UUID id,
            UUID portId,
            String origin,
            String destination,
            int shipmentCount,
            Indicador<BigDecimal> avgTime,
            Indicador<BigDecimal> avgCost) {
    }

    /** Documento aduaneiro de um embarque (lido do Modulo_Customs). */
    public record DocumentoEmbarque(String kind, String number, String status) {
    }

    /** Embarque do porto com tracking derivado e documentos. */
    public record EmbarqueDoPorto(
            EmbarqueDoPortoLinha linha,
            TrackingStatus tracking,
            List<DocumentoEmbarque> documentos) {
    }

    /** Embarques ativos e entregues recentes do porto. */
    public record EmbarquesPorto(List<EmbarqueDoPorto> ativos, List<EmbarqueDoPorto> entreguesRecentes) {
    }

    @Transactional(readOnly = true)
    public PortoCadastro detalhe(UUID id) {
        return cadastro(org(), id);
    }

    @Transactional(readOnly = true)
    public Indicadores indicadores(UUID id) {
        UUID org = org();
        PortoCadastro c = cadastro(org, id);
        return calcularIndicadores(c, consulta.embarquesDoPorto(org, id), motor, LocalDate.now(), Instant.now());
    }

    @Transactional(readOnly = true)
    public List<Rota> rotas(UUID id) {
        UUID org = org();
        PortoCadastro c = cadastro(org, id);
        return calcularRotas(c.linha().id(), consulta.embarquesDoPorto(org, id));
    }

    @Transactional(readOnly = true)
    public EmbarquesPorto embarques(UUID id) {
        UUID org = org();
        PortoCadastro c = cadastro(org, id);
        LocalDate hoje = LocalDate.now();
        List<EmbarqueDoPortoLinha> todos = consulta.embarquesDoPorto(org, c.linha().id());
        List<EmbarqueDoPortoLinha> ativos = selecionarAtivos(todos, motor);
        List<EmbarqueDoPortoLinha> recentes = selecionarEntreguesRecentes(todos);

        Map<UUID, Double> taxaTransp = embarques.taxaAtrasoPorTransportadora(org);
        Map<UUID, Double> taxaPorto = embarques.taxaAtrasoPorPortoDestino(org);
        List<Referencia> refs = new ArrayList<>();
        for (EmbarqueDoPortoLinha e : concat(ativos, recentes)) {
            refs.addAll(referencias(e));
        }
        Map<UUID, List<Documento>> docs = new HashMap<>();
        for (Documento d : documentos.consultar(org, refs)) {
            docs.computeIfAbsent(d.chave(), k -> new ArrayList<>()).add(d);
        }
        return new EmbarquesPorto(
                montar(ativos, docs, taxaTransp, taxaPorto, hoje),
                montar(recentes, docs, taxaTransp, taxaPorto, hoje));
    }

    private List<EmbarqueDoPorto> montar(
            List<EmbarqueDoPortoLinha> linhas, Map<UUID, List<Documento>> docs,
            Map<UUID, Double> taxaTransp, Map<UUID, Double> taxaPorto, LocalDate hoje) {
        List<EmbarqueDoPorto> out = new ArrayList<>();
        for (EmbarqueDoPortoLinha e : linhas) {
            int presentes = (int) referencias(e).stream().filter(r -> r.tipo() != Tipo.CERTIFICADO).count();
            Avaliado a = listaMotor.avaliar(new Entrada(
                    e.id(), e.shipmentNumber(), e.status(), e.eta(), e.ata(), null, null, presentes, null,
                    e.transportadoraId() == null ? null : taxaTransp.get(e.transportadoraId()),
                    e.portoDestinoId() == null ? null : taxaPorto.get(e.portoDestinoId())), hoje);
            List<DocumentoEmbarque> ds = docs.getOrDefault(e.id(), List.of()).stream()
                    .sorted(Comparator.comparing(Documento::tipo))
                    .map(d -> new DocumentoEmbarque(d.tipo().name(), d.numero(), d.status()))
                    .toList();
            out.add(new EmbarqueDoPorto(e, a.tracking(), ds));
        }
        return out;
    }

    private PortoCadastro cadastro(UUID org, UUID id) {
        return consulta.cadastro(org, id).orElseThrow(
                () -> LogisticsException.notFound("PORTO_NOT_FOUND", "Porto não encontrado"));
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static <T> List<T> concat(List<T> a, List<T> b) {
        List<T> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    static List<Referencia> referencias(EmbarqueDoPortoLinha e) {
        List<Referencia> out = new ArrayList<>();
        adicionar(out, e.id(), Tipo.DUE, e.dueId());
        adicionar(out, e.id(), Tipo.RE, e.reId());
        adicionar(out, e.id(), Tipo.INVOICE, e.invoiceId());
        adicionar(out, e.id(), Tipo.PACKING_LIST, e.packingListId());
        adicionar(out, e.id(), Tipo.BL, e.billOfLadingId());
        adicionar(out, e.id(), Tipo.CERTIFICADO, e.certificateId());
        return out;
    }

    private static void adicionar(List<Referencia> out, UUID chave, Tipo tipo, UUID doc) {
        if (doc != null) {
            out.add(new Referencia(chave, tipo, doc));
        }
    }

    /** Embarque_Ativo do porto, por ETA crescente (sem ETA por ultimo), numero e id. */
    static List<EmbarqueDoPortoLinha> selecionarAtivos(List<EmbarqueDoPortoLinha> todos, MotorIndicadoresService motor) {
        return todos.stream()
                .filter(e -> motor.contarEmbarquesAtivos(List.of(e.status())) > 0)
                .sorted(Comparator
                        .comparing(EmbarqueDoPortoLinha::eta, Comparator.nullsLast(Comparator.<LocalDate>naturalOrder()))
                        .thenComparing(EmbarqueDoPortoLinha::shipmentNumber,
                                Comparator.nullsLast(Comparator.<String>naturalOrder()))
                        .thenComparing(e -> e.id().toString()))
                .toList();
    }

    /** Ultimos {@value #ENTREGUES_RECENTES} ENTREGUE por ATA decrescente (sem ATA por ultimo). */
    static List<EmbarqueDoPortoLinha> selecionarEntreguesRecentes(List<EmbarqueDoPortoLinha> todos) {
        return todos.stream()
                .filter(e -> e.status() == ShipmentStatus.ENTREGUE)
                .sorted(Comparator
                        .comparing(EmbarqueDoPortoLinha::ata, Comparator.nullsLast(Comparator.<LocalDate>reverseOrder()))
                        .thenComparing(e -> e.id().toString()))
                .limit(ENTREGUES_RECENTES)
                .toList();
    }

    /** Indicadores operacionais a partir dos embarques do porto; funcao pura. */
    static Indicadores calcularIndicadores(
            PortoCadastro c, List<EmbarqueDoPortoLinha> embs, MotorIndicadoresService motor,
            LocalDate hoje, Instant agora) {
        PortoLinha p = c.linha();
        double somaEspera = 0;
        int nEspera = 0;
        int entregues = 0;
        int ativos = 0;
        int movimento = 0;
        LocalDate inicio = hoje.minusDays(JANELA_MOVIMENTO_DIAS);
        for (EmbarqueDoPortoLinha e : embs) {
            if (motor.contarEmbarquesAtivos(List.of(e.status())) > 0) {
                ativos++;
            }
            if (e.status() == ShipmentStatus.ENTREGUE) {
                entregues++;
                if (p.id().equals(e.portoDestinoId()) && e.eta() != null && e.ata() != null) {
                    somaEspera += motor.calcularDiasAtraso(e.eta(), e.ata(), hoje);
                    nEspera++;
                }
            }
            if (p.id().equals(e.portoOrigemId()) && naJanela(e.etd(), inicio, hoje)
                    || p.id().equals(e.portoDestinoId()) && naJanela(e.ata(), inicio, hoje)) {
                movimento++;
            }
        }
        Indicador<BigDecimal> espera = nEspera == 0
                ? Indicador.semDados(MOTIVO_SEM_ESPERA)
                : Indicador.de(BigDecimal.valueOf(somaEspera / nEspera).setScale(2, RoundingMode.HALF_UP));
        Indicador<BigDecimal> movDiario = embs.isEmpty()
                ? Indicador.semDados(MOTIVO_SEM_EMBARQUES)
                : Indicador.de(BigDecimal.valueOf(movimento)
                        .divide(BigDecimal.valueOf(JANELA_MOVIMENTO_DIAS), 2, RoundingMode.HALF_UP));
        return new Indicadores(
                p.id(), espera,
                Indicador.semDados(MOTIVO_SEM_ATRACACAO), Indicador.semDados(MOTIVO_SEM_LIBERACAO),
                motor.calcularOcupacao(ativos, p.dailyThroughput()),
                motor.derivarCongestionamento(ativos, p.dailyThroughput()),
                movDiario, entregues, agora);
    }

    private static boolean naJanela(LocalDate d, LocalDate inicio, LocalDate fim) {
        return d != null && !d.isBefore(inicio) && !d.isAfter(fim);
    }

    /** Rotas agrupadas por (origem, destino); embarques sem origem ou sem destino nao formam rota. */
    static List<Rota> calcularRotas(UUID portId, List<EmbarqueDoPortoLinha> embs) {
        Map<List<UUID>, List<EmbarqueDoPortoLinha>> grupos = new LinkedHashMap<>();
        for (EmbarqueDoPortoLinha e : embs) {
            if (e.portoOrigemId() != null && e.portoDestinoId() != null) {
                grupos.computeIfAbsent(List.of(e.portoOrigemId(), e.portoDestinoId()), k -> new ArrayList<>()).add(e);
            }
        }
        List<Rota> out = new ArrayList<>();
        for (Map.Entry<List<UUID>, List<EmbarqueDoPortoLinha>> g : grupos.entrySet()) {
            List<EmbarqueDoPortoLinha> es = g.getValue();
            EmbarqueDoPortoLinha primeiro = es.get(0);
            double soma = 0;
            int n = 0;
            BigDecimal custo = BigDecimal.ZERO;
            int nCusto = 0;
            for (EmbarqueDoPortoLinha e : es) {
                if (e.status() != ShipmentStatus.ENTREGUE) {
                    continue;
                }
                if (e.etd() != null && e.ata() != null) {
                    soma += ChronoUnit.DAYS.between(e.etd(), e.ata());
                    n++;
                }
                BigDecimal total = custoBrl(e);
                if (total != null) {
                    custo = custo.add(total);
                    nCusto++;
                }
            }
            Indicador<BigDecimal> tempo = n == 0 ? Indicador.semDados(MOTIVO_SEM_TEMPO_ROTA)
                    : Indicador.de(BigDecimal.valueOf(soma / n).setScale(2, RoundingMode.HALF_UP));
            Indicador<BigDecimal> custoMedio = nCusto == 0 ? Indicador.semDados(MOTIVO_SEM_CUSTO_ROTA)
                    : Indicador.de(custo.divide(BigDecimal.valueOf(nCusto), 2, RoundingMode.HALF_UP));
            UUID id = UUID.nameUUIDFromBytes(
                    (g.getKey().get(0) + ":" + g.getKey().get(1)).getBytes(StandardCharsets.UTF_8));
            out.add(new Rota(id, portId, primeiro.portoOrigemNome(), primeiro.portoDestinoNome(),
                    es.size(), tempo, custoMedio));
        }
        out.sort(Comparator
                .comparingInt(Rota::shipmentCount).reversed()
                .thenComparing(Rota::origin, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(Rota::destination, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(r -> r.id().toString()));
        return out;
    }

    /**
     * Custo logistico total (frete + seguro + taxas portuarias; parcela ausente conta 0) em BRL;
     * nulo quando nenhuma parcela e conhecida ou a moeda nao e BRL (sem PTAX). Moeda ausente
     * vale BRL, o padrao da tela.
     */
    static BigDecimal custoBrl(EmbarqueDoPortoLinha e) {
        if (e.freightCost() == null && e.insuranceCost() == null && e.portCharges() == null) {
            return null;
        }
        String moeda = e.currency();
        if (moeda != null && !moeda.isBlank() && !"BRL".equalsIgnoreCase(moeda.trim())) {
            return null;
        }
        BigDecimal t = BigDecimal.ZERO;
        for (BigDecimal v : new BigDecimal[] {e.freightCost(), e.insuranceCost(), e.portCharges()}) {
            if (v != null) {
                t = t.add(v);
            }
        }
        return t;
    }

    private List<PortoAvaliado> filtrados(Filtro filtro) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        List<PortoAvaliado> avaliados = avaliar(
                consulta.portos(org), consulta.embarquesComPorto(org), motor, LocalDate.now());
        return filtrarEOrdenar(avaliados, filtro);
    }

    // ------------------------------------------------------------- calculo puro

    /** Deriva os indicadores de cada porto a partir dos embarques ligados a ele. */
    static List<PortoAvaliado> avaliar(
            List<PortoLinha> portos, List<EmbarquePortoLinha> embarques,
            MotorIndicadoresService motor, LocalDate hoje) {
        Map<UUID, List<EmbarquePortoLinha>> porPorto = new HashMap<>();
        for (EmbarquePortoLinha e : embarques) {
            // um embarque conta uma vez por porto, mesmo que o porto apareca em mais de um papel
            java.util.Set<UUID> ids = new java.util.HashSet<>();
            for (UUID p : new UUID[] {e.portoOrigemId(), e.portoDestinoId(), e.transshipmentPortId()}) {
                if (p != null && ids.add(p)) {
                    porPorto.computeIfAbsent(p, k -> new ArrayList<>()).add(e);
                }
            }
        }
        List<PortoAvaliado> out = new ArrayList<>();
        for (PortoLinha p : portos) {
            out.add(avaliarPorto(p, porPorto.getOrDefault(p.id(), List.of()), motor, hoje));
        }
        return out;
    }

    static PortoAvaliado avaliarPorto(
            PortoLinha p, List<EmbarquePortoLinha> vinculados, MotorIndicadoresService motor, LocalDate hoje) {
        Map<UUID, ShipmentStatus> ativos = new LinkedHashMap<>();
        int historicos = 0;
        int atrasados = 0;
        double somaEspera = 0;
        int nEspera = 0;
        for (EmbarquePortoLinha e : vinculados) {
            if (motor.contarEmbarquesAtivos(List.of(e.status())) > 0) {
                ativos.put(e.id(), e.status());
            }
            if (e.status() != ShipmentStatus.ENTREGUE) {
                continue;
            }
            historicos++;
            int atraso = motor.calcularDiasAtraso(e.eta(), e.ata(), hoje);
            if (atraso > 0) {
                atrasados++;
            }
            if (p.id().equals(e.portoDestinoId()) && e.eta() != null && e.ata() != null) {
                somaEspera += atraso;
                nEspera++;
            }
        }
        int qtdAtivos = (int) motor.contarEmbarquesAtivos(ativos.values());
        Indicador<Double> ocupacao = motor.calcularOcupacao(qtdAtivos, p.dailyThroughput());
        Indicador<CongestionLevel> congestionamento = motor.derivarCongestionamento(qtdAtivos, p.dailyThroughput());
        Double espera = nEspera == 0 ? null : somaEspera / nEspera;
        Double taxaAtraso = historicos == 0 ? null : atrasados / (double) historicos;
        Indicador<Integer> score = motor.calcularScoreLogisticoPorto(
                historicos, espera, ocupacao.valor(), taxaAtraso, completude(p));
        return new PortoAvaliado(p, score, congestionamento, ativos);
    }

    /** Campos preenchidos / campos de cadastro avaliados (secao 4 do contrato). */
    static double completude(PortoLinha p) {
        Object[] campos = {
            texto(p.country()), texto(p.city()), p.latitude(), p.longitude(), texto(p.portType()),
            texto(p.operator()), p.annualCapacity(), texto(p.operationalStatus()), texto(p.operatingHours()),
            p.berthCount(), p.maxDraft(), p.storageCapacity(), p.containerYardCapacity(), p.dailyThroughput(),
            p.modalsCount() > 0 ? Boolean.TRUE : null, p.customsServicesCount() > 0 ? Boolean.TRUE : null,
        };
        int preenchidos = 0;
        for (Object c : campos) {
            if (c != null) {
                preenchidos++;
            }
        }
        return preenchidos / (double) CAMPOS_CADASTRO;
    }

    /** Aplica os filtros em E logico e ordena por nome ascendente e depois id. */
    static List<PortoAvaliado> filtrarEOrdenar(List<PortoAvaliado> avaliados, Filtro f) {
        Filtro filtro = f == null ? new Filtro(null, null, null, null, null) : f;
        String q = normalizar(filtro.q());
        String country = normalizar(filtro.country());
        String portType = normalizar(filtro.portType());
        String status = normalizar(filtro.operationalStatus());
        List<PortoAvaliado> out = new ArrayList<>();
        for (PortoAvaliado a : avaliados) {
            PortoLinha p = a.linha();
            if (q != null && !contem(p.name(), q) && !contem(p.unLocode(), q)
                    && !contem(p.portoReferenciaId(), q)) {
                continue;
            }
            if (country != null && !country.equals(normalizar(p.country()))) {
                continue;
            }
            if (portType != null && !portType.equals(normalizar(p.portType()))) {
                continue;
            }
            if (status != null && !status.equals(normalizar(p.operationalStatus()))) {
                continue;
            }
            if (filtro.congestionLevel() != null
                    && filtro.congestionLevel() != a.congestionLevel().valor()) {
                continue;
            }
            out.add(a);
        }
        out.sort(Comparator
                .comparing((PortoAvaliado a) -> a.linha().name(),
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(a -> a.linha().id().toString()));
        return out;
    }

    /** KPIs do conjunto ja filtrado. */
    static Kpis kpis(List<PortoAvaliado> portos, MotorIndicadoresService motor) {
        int operacionais = 0;
        int congestionados = 0;
        long somaScore = 0;
        int nScore = 0;
        Map<UUID, ShipmentStatus> ativos = new HashMap<>();
        for (PortoAvaliado a : portos) {
            if (normalizar(STATUS_OPERACIONAL).equals(normalizar(a.linha().operationalStatus()))) {
                operacionais++;
            }
            CongestionLevel c = a.congestionLevel().valor();
            if (c == CongestionLevel.HIGH || c == CongestionLevel.CRITICAL) {
                congestionados++;
            }
            if (a.logisticsScore().valor() != null) {
                somaScore += a.logisticsScore().valor();
                nScore++;
            }
            ativos.putAll(a.embarquesAtivos());
        }
        Indicador<Integer> media = nScore == 0
                ? Indicador.semDados(MOTIVO_SEM_SCORE)
                : Indicador.de((int) Math.round(somaScore / (double) nScore));
        return new Kpis(portos.size(), operacionais, congestionados, media,
                motor.contarEmbarquesAtivos(ativos.values()));
    }

    private static boolean contem(String valor, String q) {
        String v = normalizar(valor);
        return v != null && v.contains(q);
    }

    private static String texto(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    /** Minusculas, sem acento e sem espacos nas pontas; nulo quando vazio. */
    static String normalizar(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        String semAcento = Normalizer.normalize(s.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return semAcento.toLowerCase(Locale.ROOT);
    }
}
