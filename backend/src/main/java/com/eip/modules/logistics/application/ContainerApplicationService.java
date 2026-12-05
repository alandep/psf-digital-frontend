package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.logistics.ai.LogisticsAiService;
import com.eip.modules.logistics.ai.LogisticsAiService.Insight;
import com.eip.modules.logistics.ai.LogisticsInsightKind;
import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.api.MotorIndicadoresService.CustosContainer;
import com.eip.modules.logistics.api.MotorIndicadoresService.DiasDemurrage;
import com.eip.modules.logistics.api.MotorIndicadoresService.KpisContainers;
import com.eip.modules.logistics.api.MotorIndicadoresService.MovimentoContainer;
import com.eip.modules.logistics.domain.model.ContainerSize;
import com.eip.modules.logistics.domain.model.ContainerStatus;
import com.eip.modules.logistics.domain.model.ContainerVocabularioMapa;
import com.eip.modules.logistics.domain.model.EquipmentType;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerGravacao;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.Opcao;
import com.eip.modules.logistics.domain.port.out.ContainerGestaoPort.TipoOpcao;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.Cadastro;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Tela Containers (docs/containers-contract.md): lista, resumo (KPIs e chips), detalhe, cadastro, edicao e mudanca
 * de status. Todos os indicadores vem do {@link MotorIndicadoresService} (Formulas F4 e F5) sobre os dados do
 * Tenant; sem dado o indicador fica Sem_Dados com motivo. O container da tela e o da aba Containers do embarque
 * (mesma tabela), de modo que o {@code containerCount} do embarque e sempre a contagem por {@code embarque_id}.
 * Chamadas de IA ficam fora das transacoes de banco.
 */
@Service
@RequiredArgsConstructor
public class ContainerApplicationService {

    private static final Logger LOG = LoggerFactory.getLogger(ContainerApplicationService.class);

    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 100;
    static final String MSG_ISO = "N\u00famero de container inv\u00e1lido";
    static final String MSG_ATIVO = "Container j\u00e1 ativo";
    static final String MSG_VERSAO = "O container foi alterado por outro usu\u00e1rio. Recarregue e tente novamente.";
    static final String MSG_OBRIGATORIO = "Campo obrigat\u00f3rio";
    static final String SEM_FONTE = "Sem fonte do armador ou terminal";
    static final String MOTIVO_SEM_LOCAL = "Localiza\u00e7\u00e3o n\u00e3o informada";
    static final String AI_NOTICE = "Resumo com IA indispon\u00edvel no momento ou franquia de IA esgotada. "
            + "Os indicadores foram calculados normalmente.";
    static final String MOEDA = "USD";

    private final ContainerGestaoPort containers;
    private final EmbarqueEscritaPort escrita;
    private final MotorIndicadoresService motor;
    private final HistoricoAlteracoesService historico;
    private final LogisticsAiService ai;
    private final TransactionOperations tx;

    // ------------------------------------------------------------------ tipos

    /** Filtros combinados com E logico; nulo ou vazio significa "sem filtro". */
    public record Filtro(String q, ContainerSize tamanho, EquipmentType tipo, UUID navioId, ContainerStatus status) {
        public Filtro semStatus() {
            return new Filtro(q, tamanho, tipo, navioId, null);
        }
    }

    /** Container com os indicadores derivados do Motor_Indicadores. */
    public record Avaliado(ContainerLinha linha, DiasDemurrage dias, boolean risco, Indicador<String> localizacao) {
    }

    public record Pagina(List<Avaliado> itens, long total, int page, int size) {
    }

    /** KPIs e chips do conjunto filtrado sem o filtro de status. */
    public record Resumo(KpisContainers kpis, long todos, Map<ContainerStatus, Long> porStatus) {
    }

    /** Aba Demurrage (Formula F4). {@code semDados}: campo -> motivo. */
    public record Demurrage(DiasDemurrage dias, CustosContainer custos, BigDecimal taxaDemurrage,
            Indicador<BigDecimal> projecao, Map<String, String> semDados) {
    }

    public record Detalhe(Avaliado avaliado, Demurrage demurrage) {
    }

    /** Entrada do cadastro e da edicao; ids em texto (validados aqui, 422 com o campo). */
    public record Comando(String containerNumber, String size, String equipmentType, String shipmentId,
            String vesselId, String bookingNumber, String billOfLadingId, String commodityId, String shipperId,
            String consigneeId, BigDecimal grossWeight, String sealNumber, String originPortId,
            String destinationPortId, Integer freeDays, BigDecimal demurrageDailyRate,
            BigDecimal detentionDailyRate, Integer detentionFreeDays, Long version) {
    }

    // ------------------------------------------------------------------ lista e resumo

    public Pagina listar(Filtro filtro, String sort, Integer page, Integer size) {
        return listar(filtro, sort, page, size, LocalDate.now());
    }

    Pagina listar(Filtro filtro, String sort, Integer page, Integer size, LocalDate hoje) {
        int pagina = page == null ? 0 : Math.max(0, page);
        int tamanho = size == null || size < 1 ? TAMANHO_PADRAO : Math.min(size, TAMANHO_MAXIMO);
        List<Avaliado> todos = new ArrayList<>(filtrar(avaliarTodos(hoje), filtro));
        todos.sort(comparador(sort));
        long total = todos.size();
        int de = (int) Math.min((long) pagina * tamanho, total);
        int ate = (int) Math.min((long) pagina * tamanho + tamanho, total);
        return new Pagina(List.copyOf(todos.subList(de, ate)), total, pagina, tamanho);
    }

    /** Todas as paginas do conjunto filtrado, na ordem padrao (exportacao). */
    public List<Avaliado> listarTodos(Filtro filtro) {
        return filtrar(avaliarTodos(LocalDate.now()), filtro);
    }

    public Resumo resumo(Filtro filtro) {
        return resumo(filtro, LocalDate.now());
    }

    Resumo resumo(Filtro filtro, LocalDate hoje) {
        return resumoDe(filtrar(avaliarTodos(hoje), filtro.semStatus()), motor, hoje);
    }

    private List<Avaliado> avaliarTodos(LocalDate hoje) {
        UUID org = org();
        List<ContainerLinha> linhas = tx.execute(s -> containers.listar(org));
        return avaliar(linhas, motor, hoje);
    }

    // ------------------------------------------------------------------ funcoes puras

    static MovimentoContainer movimento(ContainerLinha l) {
        return new MovimentoContainer(l.status(), l.gateIn(), l.descarga(), l.gateOut(), l.devolucao(),
                l.freeDays(), l.freeDaysDetention(), l.taxaDemurrage(), l.taxaDetention());
    }

    static List<Avaliado> avaliar(List<ContainerLinha> linhas, MotorIndicadoresService motor, LocalDate hoje) {
        List<Avaliado> out = new ArrayList<>();
        for (ContainerLinha l : linhas) {
            out.add(avaliar(l, motor, hoje));
        }
        return out;
    }

    static Avaliado avaliar(ContainerLinha l, MotorIndicadoresService motor, LocalDate hoje) {
        MovimentoContainer m = movimento(l);
        DiasDemurrage dias = motor.calcularDiasDemurrage(l.descarga(), l.gateOut(), l.freeDays(), hoje);
        String ultimo = l.descarga() != null ? l.portoDestinoNome()
                : (l.embarque() != null || l.gateIn() != null ? l.portoOrigemNome() : null);
        return new Avaliado(l, dias, motor.classificarRiscoDemurrage(m, hoje),
                motor.derivarLocalizacaoContainer(l.status(), l.portoOrigemNome(), l.portoDestinoNome(), ultimo));
    }

    /** Busca por numero, booking ou BL sem diferenciar caixa e acentos; demais filtros por igualdade. */
    static List<Avaliado> filtrar(List<Avaliado> todos, Filtro f) {
        String q = f == null || f.q() == null ? "" : normalizar(f.q());
        List<Avaliado> out = new ArrayList<>();
        for (Avaliado a : todos) {
            ContainerLinha l = a.linha();
            if (f != null) {
                if (!q.isEmpty() && !(contem(l.numero(), q) || contem(l.bookingNumber(), q)
                        || contem(l.billOfLadingNumero(), q))) {
                    continue;
                }
                if (f.tamanho() != null && !f.tamanho().code().equals(l.tamanho())) {
                    continue;
                }
                if (f.tipo() != null && !f.tipo().name().equals(l.tipoEquipamento())) {
                    continue;
                }
                if (f.navioId() != null && !f.navioId().equals(l.navioId())) {
                    continue;
                }
                if (f.status() != null && !f.status().name().equals(l.status())) {
                    continue;
                }
            }
            out.add(a);
        }
        return out;
    }

    /** KPIs (F5) e chips (todos + um por status, zero quando vazio) do conjunto recebido. */
    static Resumo resumoDe(List<Avaliado> conjunto, MotorIndicadoresService motor, LocalDate hoje) {
        List<MovimentoContainer> movs = conjunto.stream().map(a -> movimento(a.linha())).toList();
        KpisContainers kpis = motor.calcularKpisContainers(movs, hoje);
        Map<String, Long> contagem = motor.contarChipsStatus(conjunto.stream().map(a -> a.linha().status()).toList());
        Map<ContainerStatus, Long> porStatus = new EnumMap<>(ContainerStatus.class);
        for (ContainerStatus s : ContainerStatus.values()) {
            porStatus.put(s, contagem.getOrDefault(s.name(), 0L));
        }
        return new Resumo(kpis, contagem.getOrDefault("TODOS", 0L), porStatus);
    }

    private static Comparator<Avaliado> comparador(String sort) {
        String campo = "updatedAt";
        boolean asc = false;
        if (sort != null && !sort.isBlank()) {
            String[] partes = sort.trim().split("[,:]");
            campo = partes[0].trim();
            asc = !(partes.length > 1 && "desc".equalsIgnoreCase(partes[1].trim()));
            if ("updatedAt".equals(campo) && partes.length == 1) {
                asc = false;
            }
        }
        Comparator<Avaliado> c = switch (campo) {
            case "numero", "containerNumber" -> Comparator.comparing((Avaliado a) -> a.linha().numero(),
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));
            case "status" -> Comparator.comparing((Avaliado a) -> a.linha().status(),
                    Comparator.nullsLast(Comparator.<String>naturalOrder()));
            case "freeDays", "freeDaysRemaining" -> Comparator.comparingInt((Avaliado a) -> a.dias().freeRestantes());
            default -> Comparator.comparing((Avaliado a) -> a.linha().updatedAt(),
                    Comparator.nullsLast(Comparator.<java.time.OffsetDateTime>naturalOrder()));
        };
        if (!asc) {
            c = c.reversed();
        }
        return c.thenComparing(a -> a.linha().id());
    }

    static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }

    private static boolean contem(String valor, String q) {
        return valor != null && normalizar(valor).contains(q);
    }

    // ------------------------------------------------------------------ detalhe

    public Detalhe detalhe(UUID id) {
        return detalhe(id, LocalDate.now());
    }

    Detalhe detalhe(UUID id, LocalDate hoje) {
        UUID org = org();
        ContainerLinha l = tx.execute(s -> containers.buscar(org, id)).orElseThrow(() -> naoEncontrado(id));
        return montarDetalhe(l, motor, hoje);
    }

    static Detalhe montarDetalhe(ContainerLinha l, MotorIndicadoresService motor, LocalDate hoje) {
        Avaliado a = avaliar(l, motor, hoje);
        MovimentoContainer m = movimento(l);
        CustosContainer custos = motor.calcularCustos(m, hoje);
        Indicador<BigDecimal> projecao = motor.calcularProjecao(m, hoje);
        Map<String, String> sem = new LinkedHashMap<>();
        sem.put("cobrancaArmadorTerminal", SEM_FONTE);
        if (projecao.semDados()) {
            sem.put("projectedCost", projecao.motivo());
        }
        if (a.localizacao().semDados()) {
            sem.put("location", a.localizacao().motivo());
        }
        return new Detalhe(a, new Demurrage(a.dias(), custos, l.taxaDemurrage(), projecao, sem));
    }

    /** Resumo de IA: gerado so a partir dos indicadores calculados; falha da IA vira aviso (indicadores intactos). */
    public IaResultado ia(UUID id) {
        UUID org = org();
        Detalhe d = detalhe(id);
        try {
            Insight in = ai.generate(org, LogisticsInsightKind.CONTAINER, id, contextoIa(d));
            return new IaResultado(in.summary(), in.model(), in.generatedAt() == null ? null
                    : in.generatedAt().toInstant(), in.cached(), null);
        } catch (RuntimeException ex) {
            LOG.warn("CONTAINER_INSIGHT_AI_FAILED org={} container={} cause={}", org, id,
                    ex.getClass().getSimpleName());
            return new IaResultado(null, null, null, null, AI_NOTICE);
        }
    }

    /** Ultimo resumo de IA ja gravado (sem chamar a IA), para o detalhe. */
    public Optional<IaResultado> iaEmCache(UUID id) {
        try {
            return ai.latest(org(), LogisticsInsightKind.CONTAINER, id).map(in -> new IaResultado(in.summary(),
                    in.model(), in.generatedAt() == null ? null : in.generatedAt().toInstant(), true, null));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    public record IaResultado(String text, String model, Instant generatedAt, Boolean cached, String aiNotice) {
    }

    static Map<String, Object> contextoIa(Detalhe d) {
        ContainerLinha l = d.avaliado().linha();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", l.status());
        m.put("tamanho", l.tamanho() == null ? "Sem dados" : l.tamanho());
        m.put("tipoEquipamento", l.tipoEquipamento() == null ? "Sem dados" : l.tipoEquipamento());
        m.put("localizacao", d.avaliado().localizacao().semDados() ? "Sem dados" : d.avaliado().localizacao().valor());
        m.put("freeDays", l.freeDays());
        m.put("diasUsados", d.demurrage().dias().diasUsados());
        m.put("freeDaysRestantes", d.demurrage().dias().freeRestantes());
        m.put("diasExcedentes", d.demurrage().dias().excedentes());
        m.put("riscoDemurrage", d.avaliado().risco());
        m.put("custoDemurrageUsd", d.demurrage().custos().custoDemurrage());
        m.put("custoDetentionUsd", d.demurrage().custos().custoDetention());
        m.put("custoAcumuladoUsd", d.demurrage().custos().custoAcumulado());
        m.put("projecaoUsd", d.demurrage().projecao().semDados() ? "Sem dados" : d.demurrage().projecao().valor());
        return m;
    }

    // ------------------------------------------------------------------ cadastro e edicao

    public Detalhe criar(Comando c) {
        UUID org = org();
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID id = UUID.randomUUID();
        try {
            tx.executeWithoutResult(s -> {
                ContainerGravacao g = validar(org, c, null, id);
                if (containers.numeroAtivoExiste(org, g.numero(), null)) {
                    throw conflitoAtivo();
                }
                containers.inserir(org, ctx.userId(), g);
                historico.registrar(Tipo.CONTAINER, id, "CRIADO", camposDe(g));
            });
        } catch (DuplicateKeyException ex) {
            throw duplicado(ex);
        }
        return detalhe(id);
    }

    public Detalhe atualizar(UUID id, Comando c) {
        UUID org = org();
        try {
            tx.executeWithoutResult(s -> {
                ContainerLinha atual = containers.buscar(org, id).orElseThrow(() -> naoEncontrado(id));
                if (c.version() == null) {
                    throw LogisticsException.unprocessable("VALIDATION_ERROR", "version", MSG_OBRIGATORIO);
                }
                if (c.version() != atual.version()) {
                    throw conflitoVersao();
                }
                ContainerGravacao g = validar(org, c, atual, id);
                if (!ContainerStatus.DEVOLVIDO.name().equals(atual.status())
                        && containers.numeroAtivoExiste(org, g.numero(), id)) {
                    throw conflitoAtivo();
                }
                if (!containers.atualizar(org, g, c.version())) {
                    throw conflitoVersao();
                }
                Map<String, Object> dif = diff(camposDe(atual), camposDe(g));
                if (!dif.isEmpty()) {
                    historico.registrar(Tipo.CONTAINER, id, "EDITADO", dif);
                }
            });
        } catch (DuplicateKeyException ex) {
            throw duplicado(ex);
        }
        return detalhe(id);
    }

    /** Muda o status exigindo a data correspondente (422 com o campo) e a ordem das datas (422 "Datas fora de ordem"). */
    public Detalhe mudarStatus(UUID id, String statusTexto, LocalDate data, Long version) {
        UUID org = org();
        ContainerStatus novo = parseStatus(statusTexto);
        try {
            tx.executeWithoutResult(s -> {
                ContainerLinha atual = containers.buscar(org, id).orElseThrow(() -> naoEncontrado(id));
                if (version == null) {
                    throw LogisticsException.unprocessable("VALIDATION_ERROR", "version", MSG_OBRIGATORIO);
                }
                if (version != atual.version()) {
                    throw conflitoVersao();
                }
                List<FieldIssue> faltando = ContainerMovimentoValidator.exigirData(novo, data);
                if (!faltando.isEmpty()) {
                    throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", faltando);
                }
                LocalDate[] d = {atual.gateIn(), atual.embarque(), atual.descarga(), atual.gateOut(),
                    atual.devolucao()};
                int campo = ContainerMovimentoValidator.campoExigido(novo);
                if (campo >= 0) {
                    d[campo] = data;
                }
                int fora = ContainerMovimentoValidator.primeiraForaDeOrdem(d[0], d[1], d[2], d[3], d[4]);
                if (fora >= 0) {
                    throw LogisticsException.unprocessable("VALIDATION_ERROR",
                            ContainerMovimentoValidator.CAMPOS[fora], ContainerMovimentoValidator.MSG_DATAS_FORA_DE_ORDEM);
                }
                if (ContainerStatus.DEVOLVIDO.name().equals(atual.status()) && novo != ContainerStatus.DEVOLVIDO
                        && containers.numeroAtivoExiste(org, atual.numero(), id)) {
                    throw conflitoAtivo();
                }
                ContainerGravacao g = gravacaoDe(atual, novo.name(), d);
                if (!containers.atualizar(org, g, version)) {
                    throw conflitoVersao();
                }
                Map<String, Object> campos = new LinkedHashMap<>();
                campos.put("status", Map.of("de", atual.status(), "para", novo.name()));
                if (campo >= 0) {
                    campos.put(ContainerMovimentoValidator.CAMPOS[campo], data.toString());
                }
                historico.registrar(Tipo.CONTAINER, id, "STATUS_ALTERADO", campos);
            });
        } catch (DuplicateKeyException ex) {
            throw duplicado(ex);
        }
        return detalhe(id);
    }

    public List<Opcao> opcoes(TipoOpcao tipo) {
        UUID org = org();
        return tx.execute(s -> containers.opcoes(org, tipo));
    }

    // ------------------------------------------------------------------ validacao

    /**
     * Valida e monta a gravacao. Com embarque, os campos coincidentes sao conferidos (422 no campo divergente) e os
     * ausentes preenchidos pelo embarque. Datas e status vem do container atual (a edicao nao os altera).
     */
    ContainerGravacao validar(UUID org, Comando c, ContainerLinha atual, UUID id) {
        List<FieldIssue> erros = new ArrayList<>();
        String numero = c.containerNumber() == null ? "" : c.containerNumber().replaceAll("\\s+", "")
                .toUpperCase(Locale.ROOT);
        if (numero.isEmpty()) {
            erros.add(new FieldIssue("containerNumber", MSG_OBRIGATORIO));
        } else if (!com.eip.modules.logistics.domain.model.Iso6346.isValid(numero)) {
            erros.add(new FieldIssue("containerNumber", MSG_ISO));
        }
        ContainerSize tamanho = enumOuErro(erros, "size", c.size(), ContainerSize::fromCode, true);
        EquipmentType equip = enumOuErro(erros, "equipmentType", c.equipmentType(),
                v -> parseEnum(EquipmentType.class, v), true);

        UUID embarqueId = uuidOuErro(erros, "shipmentId", c.shipmentId());
        UUID navio = uuidOuErro(erros, "vesselId", c.vesselId());
        UUID bl = uuidOuErro(erros, "billOfLadingId", c.billOfLadingId());
        UUID commodity = uuidOuErro(erros, "commodityId", c.commodityId());
        UUID shipper = uuidOuErro(erros, "shipperId", c.shipperId());
        UUID consignee = uuidOuErro(erros, "consigneeId", c.consigneeId());
        UUID origem = uuidOuErro(erros, "originPortId", c.originPortId());
        UUID destino = uuidOuErro(erros, "destinationPortId", c.destinationPortId());
        String booking = c.bookingNumber() == null || c.bookingNumber().isBlank() ? null : c.bookingNumber().trim();

        if (embarqueId != null && erros.stream().noneMatch(e -> e.field().equals("shipmentId"))) {
            Optional<EmbarqueDados> emb = escrita.buscar(org, embarqueId);
            if (emb.isEmpty()) {
                erros.add(new FieldIssue("shipmentId", "Embarque n\u00e3o encontrado"));
            } else {
                EmbarqueDados e = emb.get();
                navio = coincidir(erros, "vesselId", navio, e.vesselId());
                commodity = coincidir(erros, "commodityId", commodity, e.commodityId());
                shipper = coincidir(erros, "shipperId", shipper, e.exporterId());
                consignee = coincidir(erros, "consigneeId", consignee, e.importerId());
                booking = coincidir(erros, "bookingNumber", booking, blankToNull(e.bookingNumber()));
                bl = bl != null ? bl : e.billOfLadingId();
                origem = origem != null ? origem : e.portOriginId();
                destino = destino != null ? destino : e.portDestinationId();
            }
        }
        obrigatorio(erros, "vesselId", navio);
        obrigatorio(erros, "bookingNumber", booking);
        obrigatorio(erros, "commodityId", commodity);
        obrigatorio(erros, "shipperId", shipper);
        obrigatorio(erros, "consigneeId", consignee);
        if (c.freeDays() == null) {
            erros.add(new FieldIssue("freeDays", MSG_OBRIGATORIO));
        } else if (c.freeDays() < 0) {
            erros.add(new FieldIssue("freeDays", "Free Days n\u00e3o pode ser negativo"));
        }
        if (c.demurrageDailyRate() == null) {
            erros.add(new FieldIssue("demurrageDailyRate", MSG_OBRIGATORIO));
        } else if (c.demurrageDailyRate().signum() < 0) {
            erros.add(new FieldIssue("demurrageDailyRate", "Taxa de demurrage n\u00e3o pode ser negativa"));
        }
        if (c.detentionDailyRate() != null && c.detentionDailyRate().signum() < 0) {
            erros.add(new FieldIssue("detentionDailyRate", "Taxa de detention n\u00e3o pode ser negativa"));
        }
        if (c.detentionFreeDays() != null && c.detentionFreeDays() < 0) {
            erros.add(new FieldIssue("detentionFreeDays", "Free Days de detention n\u00e3o pode ser negativo"));
        }
        BigDecimal tara = atual == null ? null : atual.tara();
        BigDecimal liquido = atual == null ? null : atual.netWeight();
        if (!ContainerMovimentoValidator.pesosValidos(tara, liquido, c.grossWeight())) {
            erros.add(new FieldIssue("grossWeight", ContainerPesosValidator.MSG_PESOS));
        }
        // Existencia dos cadastros referenciados (somente os que passaram na validacao de formato).
        if (erros.isEmpty()) {
            existe(org, erros, "vesselId", Cadastro.NAVIO, navio);
            existe(org, erros, "billOfLadingId", Cadastro.BILL_OF_LADING, bl);
            existe(org, erros, "commodityId", Cadastro.PRODUTO, commodity);
            existe(org, erros, "shipperId", Cadastro.CLIENTE, shipper);
            existe(org, erros, "consigneeId", Cadastro.CLIENTE, consignee);
            existe(org, erros, "originPortId", Cadastro.PORTO, origem);
            existe(org, erros, "destinationPortId", Cadastro.PORTO, destino);
        }
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        String legado = ContainerVocabularioMapa.paraLegado(tamanho).code();
        return new ContainerGravacao(id, numero, tamanho.code(), equip.name(), legado,
                atual == null ? ContainerStatus.RESERVADO.name() : atual.status(), embarqueId, navio, booking, bl,
                commodity, shipper, consignee, origem, destino, c.grossWeight(), blankToNull(c.sealNumber()),
                c.freeDays() == null ? 0 : c.freeDays(), c.demurrageDailyRate(), c.detentionFreeDays(),
                c.detentionDailyRate(), atual == null ? null : atual.gateIn(), atual == null ? null : atual.embarque(),
                atual == null ? null : atual.descarga(), atual == null ? null : atual.gateOut(),
                atual == null ? null : atual.devolucao());
    }

    static ContainerGravacao gravacaoDe(ContainerLinha l, String status, LocalDate[] d) {
        ContainerSize tam = ContainerSize.fromCode(l.tamanho()).orElse(null);
        return new ContainerGravacao(l.id(), l.numero(), l.tamanho(), l.tipoEquipamento(),
                tam == null ? null : ContainerVocabularioMapa.paraLegado(tam).code(), status, l.embarqueId(),
                l.navioId(), l.bookingNumber(), l.billOfLadingId(), l.commodityId(), l.shipperId(), l.consigneeId(),
                l.portoOrigemId(), l.portoDestinoId(), l.grossWeight(), l.sealNumber(), l.freeDays(),
                l.taxaDemurrage(), l.freeDaysDetention(), l.taxaDetention(), d[0], d[1], d[2], d[3], d[4]);
    }

    private static <T> T coincidir(List<FieldIssue> erros, String campo, T enviado, T doEmbarque) {
        if (doEmbarque == null) {
            return enviado;
        }
        if (enviado != null && !enviado.equals(doEmbarque)) {
            erros.add(new FieldIssue(campo, "Diverge do embarque selecionado"));
        }
        return doEmbarque;
    }

    private static void obrigatorio(List<FieldIssue> erros, String campo, Object valor) {
        if (valor == null && erros.stream().noneMatch(e -> e.field().equals(campo))) {
            erros.add(new FieldIssue(campo, MSG_OBRIGATORIO));
        }
    }

    private void existe(UUID org, List<FieldIssue> erros, String campo, Cadastro cad, UUID id) {
        if (id != null && !escrita.existe(org, cad, id)) {
            erros.add(new FieldIssue(campo, "Registro n\u00e3o encontrado"));
        }
    }

    private static UUID uuidOuErro(List<FieldIssue> erros, String campo, String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(valor.trim());
        } catch (IllegalArgumentException ex) {
            erros.add(new FieldIssue(campo, "Identificador inv\u00e1lido"));
            return null;
        }
    }

    private static <T> T enumOuErro(List<FieldIssue> erros, String campo, String valor,
            java.util.function.Function<String, Optional<T>> parser, boolean obrigatorio) {
        if (valor == null || valor.isBlank()) {
            if (obrigatorio) {
                erros.add(new FieldIssue(campo, MSG_OBRIGATORIO));
            }
            return null;
        }
        Optional<T> r = parser.apply(valor.trim());
        if (r.isEmpty()) {
            erros.add(new FieldIssue(campo, "Valor inv\u00e1lido: " + valor));
        }
        return r.orElse(null);
    }

    private static <E extends Enum<E>> Optional<E> parseEnum(Class<E> tipo, String v) {
        try {
            return Optional.of(Enum.valueOf(tipo, v));
        } catch (IllegalArgumentException ex) {
            return Optional.empty();
        }
    }

    static ContainerStatus parseStatus(String v) {
        if (v == null || v.isBlank()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "status", MSG_OBRIGATORIO);
        }
        return parseEnum(ContainerStatus.class, v.trim())
                .orElseThrow(() -> LogisticsException.unprocessable("VALIDATION_ERROR", "status",
                        "Status inv\u00e1lido: " + v));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    // ------------------------------------------------------------------ historico

    static Map<String, Object> camposDe(ContainerGravacao g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("containerNumber", g.numero());
        m.put("size", g.tamanho());
        m.put("equipmentType", g.tipoEquipamento());
        m.put("status", g.status());
        put(m, "shipmentId", g.embarqueId());
        put(m, "vesselId", g.navioId());
        put(m, "bookingNumber", g.bookingNumber());
        put(m, "billOfLadingId", g.billOfLadingId());
        put(m, "commodityId", g.commodityId());
        put(m, "shipperId", g.shipperId());
        put(m, "consigneeId", g.consigneeId());
        put(m, "originPortId", g.portoOrigemId());
        put(m, "destinationPortId", g.portoDestinoId());
        put(m, "grossWeight", g.grossWeight());
        put(m, "sealNumber", g.sealNumber());
        m.put("freeDays", g.freeDays());
        put(m, "demurrageDailyRate", g.taxaDemurrage());
        put(m, "detentionFreeDays", g.freeDaysDetention());
        put(m, "detentionDailyRate", g.taxaDetention());
        return m;
    }

    private static Map<String, Object> camposDe(ContainerLinha l) {
        return camposDe(new ContainerGravacao(l.id(), l.numero(), l.tamanho(), l.tipoEquipamento(), null,
                l.status(), l.embarqueId(), l.navioId(), l.bookingNumber(), l.billOfLadingId(), l.commodityId(),
                l.shipperId(), l.consigneeId(), l.portoOrigemId(), l.portoDestinoId(), l.grossWeight(),
                l.sealNumber(), l.freeDays(), l.taxaDemurrage(), l.freeDaysDetention(), l.taxaDetention(),
                l.gateIn(), l.embarque(), l.descarga(), l.gateOut(), l.devolucao()));
    }

    private static void put(Map<String, Object> m, String k, Object v) {
        if (v != null) {
            m.put(k, v instanceof BigDecimal b ? b.toPlainString() : v.toString());
        }
    }

    /** Campos alterados: chave -> {de, para} (valores ausentes viram null). */
    static Map<String, Object> diff(Map<String, Object> antes, Map<String, Object> depois) {
        Map<String, Object> out = new LinkedHashMap<>();
        java.util.Set<String> chaves = new java.util.LinkedHashSet<>(antes.keySet());
        chaves.addAll(depois.keySet());
        for (String k : chaves) {
            Object a = antes.get(k);
            Object d = depois.get(k);
            if (!java.util.Objects.equals(a == null ? null : a.toString(), d == null ? null : d.toString())) {
                Map<String, Object> par = new LinkedHashMap<>();
                par.put("de", a);
                par.put("para", d);
                out.put(k, par);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------ erros

    private static LogisticsException naoEncontrado(UUID id) {
        return LogisticsException.notFound("NOT_FOUND", "Container n\u00e3o encontrado: " + id);
    }

    private static LogisticsException conflitoAtivo() {
        return new LogisticsException("CONTAINER_ALREADY_ACTIVE", MSG_ATIVO, 409,
                List.of(new FieldIssue("containerNumber", MSG_ATIVO)));
    }

    private static LogisticsException conflitoVersao() {
        return new LogisticsException("CONCURRENT_MODIFICATION", MSG_VERSAO, 409,
                List.of(new FieldIssue("version", MSG_VERSAO)));
    }

    private static LogisticsException duplicado(DuplicateKeyException ex) {
        String causa = ex.getMostSpecificCause().getMessage();
        if (causa != null && causa.contains("ux_container_org_numero_ativo")) {
            return conflitoAtivo();
        }
        String msg = "Container j\u00e1 informado neste embarque";
        LOG.debug("container duplicado: {}", causa);
        return new LogisticsException("DUPLICATE_CONTAINER", msg, 409,
                List.of(new FieldIssue("containerNumber", msg)));
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
