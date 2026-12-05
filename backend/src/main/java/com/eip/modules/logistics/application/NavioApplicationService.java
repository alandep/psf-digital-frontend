package com.eip.modules.logistics.application;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.api.MotorIndicadoresService.EscalaNavio;
import com.eip.modules.logistics.api.MotorIndicadoresService.KpisNavios;
import com.eip.modules.logistics.api.MotorIndicadoresService.StatusNavio;
import com.eip.modules.logistics.api.MotorIndicadoresService.ViagemNavio;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.NavioStatus;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.FiltroBase;
import com.eip.modules.logistics.domain.port.out.NavioPort;
import com.eip.modules.logistics.domain.port.out.NavioPort.ContainerVinculado;
import com.eip.modules.logistics.domain.port.out.NavioPort.NavioLinha;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Lista, KPIs e detalhe da tela Navios (docs/navios-contract.md). Status, atraso, localizacao e escalas
 * vem do {@link MotorIndicadoresService} sobre os embarques persistidos do Tenant ({@code embarque.navio_id}); o
 * que nao tem fonte real (velocidade, posicao) fica em Sem_Dados, nunca estimado. Os filtros se combinam em E
 * logico e valem igualmente para a lista, os KPIs e as exportacoes.
 */
@Service
@RequiredArgsConstructor
public class NavioApplicationService {

    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 100;
    public static final int ESCALAS_TAMANHO_PADRAO = 50;
    public static final int ESCALAS_TAMANHO_MAXIMO = 200;

    static final String MOTIVO_AIS = "Sem fonte AIS";
    static final String MOTIVO_SEM_ESCALA = "Sem escala registrada";
    static final String MOTIVO_SEM_ETA_ORIGINAL = "Sem ETA original registrado";
    static final String MOTIVO_NAO_PREENCHIDO = "Não preenchido no cadastro";

    private final NavioPort navios;
    private final EmbarqueConsultaPort embarques;
    private final MotorIndicadoresService motor;

    /** Filtros comuns; nulo ou vazio significa "sem filtro". {@code bandeira} e o codigo alpha-2. */
    public record Filtro(String q, NavioTipo tipo, NavioStatus status, String bandeira) {
    }

    /** Navio com os indicadores derivados pelo Motor_Indicadores. */
    public record NavioAvaliado(
            NavioLinha navio,
            StatusNavio status,
            boolean atrasado,
            int diasAtraso,
            LocalDate eta,
            String localizacao,
            int embarquesVinculados,
            ViagemNavio viagemAtual) {
    }

    /** Pagina da lista, ordenada por nome e id. */
    public record Pagina(List<NavioAvaliado> itens, long total, int page, int size) {
    }

    /** Detalhe do navio: avaliacao, ETA original e motivos de Sem_Dados por campo. */
    public record Detalhe(
            NavioAvaliado avaliado,
            LocalDate etaOriginal,
            EmbarqueLinha viagem,
            Map<String, String> semDados) {
    }

    /** Linha do Historico de Escalas com o pais do porto. */
    public record Escala(EscalaNavio escala, String pais) {
    }

    /** Embarque vinculado ao navio, com os mesmos valores da Tela_Embarques. */
    public record EmbarqueVinculado(
            EmbarqueLinha linha, int diasAtraso, int quantidadeContainers, List<ContainerVinculado> containers) {
    }

    @Transactional(readOnly = true)
    public Pagina listar(Filtro filtro, Integer page, Integer size) {
        int pagina = page == null ? 0 : Math.max(0, page);
        int tamanho = size == null || size < 1 ? TAMANHO_PADRAO : Math.min(size, TAMANHO_MAXIMO);
        List<NavioAvaliado> todos = filtrados(filtro, LocalDate.now());
        long total = todos.size();
        int de = (int) Math.min((long) pagina * tamanho, total);
        int ate = (int) Math.min((long) pagina * tamanho + tamanho, total);
        return new Pagina(List.copyOf(todos.subList(de, ate)), total, pagina, tamanho);
    }

    /** Todos os navios do conjunto filtrado, sem paginacao (CSV/PDF). */
    @Transactional(readOnly = true)
    public List<NavioAvaliado> listarTodos(Filtro filtro) {
        return filtrados(filtro, LocalDate.now());
    }

    @Transactional(readOnly = true)
    public KpisNavios kpis(Filtro filtro) {
        return kpis(filtrados(filtro, LocalDate.now()), LocalDate.now());
    }

    /** Formula F1 sobre o conjunto: o invariante da soma vale por construcao (um status por navio). */
    KpisNavios kpis(List<NavioAvaliado> conjunto, LocalDate hoje) {
        List<ViagemNavio> atuais = new ArrayList<>();
        for (NavioAvaliado a : conjunto) {
            atuais.add(a.viagemAtual());
        }
        return motor.calcularKpisNavios(atuais, hoje);
    }

    @Transactional(readOnly = true)
    public Detalhe detalhe(UUID id) {
        UUID org = org();
        LocalDate hoje = LocalDate.now();
        NavioLinha n = navio(org, id);
        List<EmbarqueLinha> emb = embarquesDo(org, id);
        NavioAvaliado a = avaliar(n, emb, Map.of(), hoje);
        EmbarqueLinha viagem = a.viagemAtual() == null ? null : emb.stream()
                .filter(l -> l.id().toString().equals(a.viagemAtual().id())).findFirst().orElse(null);
        LocalDate etaOriginal = viagem == null ? null
                : navios.etaOriginal(org, List.of(viagem.id())).get(viagem.id());
        Map<String, String> sem = new LinkedHashMap<>();
        sem.put("speed", MOTIVO_AIS);
        sem.put("position", MOTIVO_AIS);
        sem.put("realtimeRoute", MOTIVO_AIS);
        if (a.localizacao() == null) {
            sem.put("location", MOTIVO_SEM_ESCALA);
        }
        if (viagem != null && etaOriginal == null) {
            sem.put("etaOriginal", MOTIVO_SEM_ETA_ORIGINAL);
        }
        semSeNulo(sem, "owner", n.proprietario());
        semSeNulo(sem, "operatorName", n.operadorNome());
        semSeNulo(sem, "yearBuilt", n.anoConstrucao());
        semSeNulo(sem, "length", n.comprimento());
        semSeNulo(sem, "beam", n.boca());
        semSeNulo(sem, "draft", n.calado());
        semSeNulo(sem, "grossTonnage", n.arqueacaoBruta());
        semSeNulo(sem, "deadweight", n.porteBruto());
        semSeNulo(sem, "capacity", n.capacidade());
        semSeNulo(sem, "voyageNumber", n.numeroViagem() == null || n.numeroViagem().isBlank() ? null : "x");
        return new Detalhe(a, etaOriginal, viagem, sem);
    }

    /** Historico de Escalas (Formula F2), data decrescente, paginado (padrao 50). */
    @Transactional(readOnly = true)
    public List<Escala> escalas(UUID id, Integer page, Integer size) {
        UUID org = org();
        NavioLinha n = navio(org, id);
        List<EmbarqueLinha> emb = embarquesDo(org, n.id());
        Set<UUID> transbordos = new HashSet<>();
        for (EmbarqueLinha l : emb) {
            if (l.transshipmentPortId() != null) {
                transbordos.add(l.transshipmentPortId());
            }
        }
        Map<UUID, String> nomes = navios.nomesPortos(org, transbordos);
        List<EscalaNavio> linhas = motor.montarEscalas(viagens(emb, nomes));
        Map<String, String> paises = navios.paisPorNomeDePorto(org);
        int pagina = page == null ? 0 : Math.max(0, page);
        int tamanho = size == null || size < 1 ? ESCALAS_TAMANHO_PADRAO : Math.min(size, ESCALAS_TAMANHO_MAXIMO);
        int de = (int) Math.min((long) pagina * tamanho, linhas.size());
        int ate = (int) Math.min((long) pagina * tamanho + tamanho, linhas.size());
        List<Escala> out = new ArrayList<>();
        for (EscalaNavio e : linhas.subList(de, ate)) {
            out.add(new Escala(e, e.porto() == null ? null : paises.get(e.porto().toLowerCase(Locale.ROOT))));
        }
        return out;
    }

    /** Embarques com {@code navio_id} do navio, na ordem da Tela_Embarques (ultima atualizacao primeiro). */
    @Transactional(readOnly = true)
    public List<EmbarqueVinculado> embarquesVinculados(UUID id) {
        UUID org = org();
        NavioLinha n = navio(org, id);
        LocalDate hoje = LocalDate.now();
        List<EmbarqueLinha> emb = embarquesDo(org, n.id());
        List<UUID> ids = emb.stream().map(EmbarqueLinha::id).toList();
        Map<UUID, List<EmbarqueConsultaPort.ContainerLinha>> contagem = embarques.containersDe(org, ids);
        Map<UUID, List<ContainerVinculado>> containers = navios.containersPorEmbarque(org, ids);
        List<EmbarqueVinculado> out = new ArrayList<>();
        for (EmbarqueLinha l : emb) {
            out.add(new EmbarqueVinculado(l, motor.calcularDiasAtraso(l.eta(), l.ata(), hoje),
                    contagem.getOrDefault(l.id(), List.of()).size(), containers.getOrDefault(l.id(), List.of())));
        }
        return out;
    }

    // ------------------------------------------------------------------ nucleo

    List<NavioAvaliado> filtrados(Filtro filtro, LocalDate hoje) {
        UUID org = org();
        Map<UUID, List<EmbarqueLinha>> porNavio = new LinkedHashMap<>();
        for (EmbarqueLinha l : embarques.buscar(org, new FiltroBase(null, null, null, null, null, null, null))) {
            if (l.navioId() != null) {
                porNavio.computeIfAbsent(l.navioId(), k -> new ArrayList<>()).add(l);
            }
        }
        List<NavioAvaliado> todos = new ArrayList<>();
        for (NavioLinha n : navios.listar(org)) {
            todos.add(avaliar(n, porNavio.getOrDefault(n.id(), List.of()), Map.of(), hoje));
        }
        return filtrarEOrdenar(todos, filtro);
    }

    /** Filtros em E logico (busca sem caixa e sem acento) e ordem por nome, depois id. */
    static List<NavioAvaliado> filtrarEOrdenar(List<NavioAvaliado> todos, Filtro filtro) {
        Filtro f = filtro == null ? new Filtro(null, null, null, null) : filtro;
        String busca = normalizar(f.q());
        List<NavioAvaliado> out = new ArrayList<>();
        for (NavioAvaliado a : todos) {
            NavioLinha n = a.navio();
            if (!busca.isEmpty() && !normalizar(n.name()).contains(busca) && !normalizar(n.imo()).contains(busca)) {
                continue;
            }
            if (f.tipo() != null && f.tipo() != n.tipo()) {
                continue;
            }
            if (f.bandeira() != null && !f.bandeira().isBlank()
                    && !f.bandeira().trim().equalsIgnoreCase(n.flagCode())) {
                continue;
            }
            if (f.status() != null && !f.status().name().equals(a.status().name())) {
                continue;
            }
            out.add(a);
        }
        out.sort(Comparator
                .comparing((NavioAvaliado a) -> normalizar(a.navio().name()))
                .thenComparing(a -> a.navio().id()));
        return out;
    }

    NavioAvaliado avaliar(NavioLinha n, List<EmbarqueLinha> emb, Map<UUID, String> nomesTransbordo,
            LocalDate hoje) {
        List<ViagemNavio> viagens = viagens(emb, nomesTransbordo);
        ViagemNavio atual = motor.selecionarViagemAtual(viagens).orElse(null);
        StatusNavio status = motor.derivarStatusNavio(atual);
        int dias = atual == null ? 0 : motor.calcularDiasAtraso(atual.eta(), atual.ata(), hoje);
        Indicador<String> local = motor.localizarNavio(motor.montarEscalas(viagens));
        return new NavioAvaliado(n, status, motor.alertaAtrasoNavio(atual, hoje), dias,
                atual == null ? null : atual.eta(), local.semDados() ? null : local.valor(), emb.size(), atual);
    }

    static List<ViagemNavio> viagens(Collection<EmbarqueLinha> emb, Map<UUID, String> nomesTransbordo) {
        List<ViagemNavio> out = new ArrayList<>();
        for (EmbarqueLinha l : emb) {
            out.add(new ViagemNavio(l.id().toString(), l.shipmentNumber(), l.status(), l.etd(), l.eta(), l.ata(),
                    l.portoOrigemNome(), l.transshipmentPortId() == null ? null
                            : nomesTransbordo.get(l.transshipmentPortId()),
                    l.portoDestinoNome()));
        }
        return out;
    }

    private NavioLinha navio(UUID org, UUID id) {
        return navios.porId(org, id).orElseThrow(
                () -> LogisticsException.notFound("NOT_FOUND", "Navio não encontrado"));
    }

    private List<EmbarqueLinha> embarquesDo(UUID org, UUID navioId) {
        return embarques.buscar(org, new FiltroBase(null, null, null, null, null, null, null)).stream()
                .filter(l -> navioId.equals(l.navioId())).toList();
    }

    private static void semSeNulo(Map<String, String> sem, String campo, Object valor) {
        if (valor == null) {
            sem.put(campo, MOTIVO_NAO_PREENCHIDO);
        }
    }

    /** Minusculas sem acento, para a busca por nome ou IMO. */
    static String normalizar(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .trim();
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
