package com.eip.modules.logistics.application;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Alerta;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Entrada;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Resumo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.FiltroBase;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.Opcao;
import com.eip.modules.logistics.domain.port.out.EmbarqueUsuarioPort;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Consulta da lista de embarques: filtros (E logico), resumo do conjunto filtrado, alertas,
 * ordenacao por ultima atualizacao e paginacao. Status de tracking e atraso sao derivados pelo
 * Motor_Indicadores; por isso o filtro de tracking e aplicado depois de derivar, sobre o mesmo
 * calculo usado no resumo.
 */
@Service
@RequiredArgsConstructor
public class EmbarqueQueryService {

    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 100;
    static final String MSG_PERIODO_INVALIDO = "Data início deve ser menor ou igual à data fim";

    private final EmbarqueConsultaPort consulta;
    private final IndicadoresListaEmbarquesService motor;
    private final EmbarqueUsuarioPort usuarios;

    /** Filtros da lista; qualquer campo nulo significa "sem filtro". */
    public record Filtro(
            ShipmentStatus shipmentStatus,
            TrackingStatus trackingStatus,
            UUID exportadorId,
            UUID commodityId,
            UUID portoOrigemId,
            UUID portoDestinoId,
            LocalDate dataInicio,
            LocalDate dataFim) {
    }

    /** Embarque da pagina com seus indicadores derivados. */
    public record ItemLista(EmbarqueLinha linha, Avaliado avaliado, List<ContainerLinha> containers,
            Map<UUID, String> nomesUsuarios) {

        public ItemLista {
            nomesUsuarios = nomesUsuarios == null ? Map.of() : nomesUsuarios;
        }

        public ItemLista(EmbarqueLinha linha, Avaliado avaliado, List<ContainerLinha> containers) {
            this(linha, avaliado, containers, Map.of());
        }

        /** Nome real do usuario; null quando desconhecido. */
        public String nomeUsuario(UUID userId) {
            return userId == null ? null : nomesUsuarios.get(userId);
        }
    }

    /** Resposta: pagina, resumo e alertas do conjunto filtrado. */
    public record Resultado(
            List<ItemLista> itens,
            Resumo resumo,
            List<Alerta> alertas,
            int page,
            int size,
            long totalElements,
            int totalPages) {
    }

    @Transactional(readOnly = true)
    public Resultado listar(Filtro filtro, Integer page, Integer size) {
        int pagina = page == null ? 0 : Math.max(0, page);
        int tamanho = size == null || size < 1 ? TAMANHO_PADRAO : Math.min(size, TAMANHO_MAXIMO);
        return consultar(filtro, pagina, tamanho);
    }

    /** Todos os embarques do conjunto filtrado, sem paginacao (exportacao CSV/PDF). */
    @Transactional(readOnly = true)
    public Resultado listarTodos(Filtro filtro) {
        return consultar(filtro, 0, Integer.MAX_VALUE);
    }

    private Resultado consultar(Filtro filtro, int pagina, int tamanho) {
        validarPeriodo(filtro.dataInicio(), filtro.dataFim());

        UUID org = currentOrg();
        LocalDate hoje = LocalDate.now();
        List<EmbarqueLinha> linhas = consulta.buscar(org, new FiltroBase(
                filtro.shipmentStatus(), filtro.exportadorId(), filtro.commodityId(),
                filtro.portoOrigemId(), filtro.portoDestinoId(), filtro.dataInicio(), filtro.dataFim()));

        Map<UUID, Double> taxaTransp = consulta.taxaAtrasoPorTransportadora(org);
        Map<UUID, Double> taxaPorto = consulta.taxaAtrasoPorPortoDestino(org);

        List<EmbarqueLinha> mantidas = new ArrayList<>();
        List<Avaliado> avaliados = new ArrayList<>();
        for (EmbarqueLinha l : linhas) {
            Avaliado a = motor.avaliar(entrada(l, taxaTransp, taxaPorto), hoje);
            if (filtro.trackingStatus() == null || a.tracking() == filtro.trackingStatus()) {
                mantidas.add(l);
                avaliados.add(a);
            }
        }

        Resumo resumo = motor.resumir(avaliados);
        List<Alerta> alertas = motor.gerarAlertas(avaliados, hoje);

        long total = mantidas.size();
        int totalPaginas = (int) ((total + tamanho - 1) / tamanho);
        long inicio = (long) pagina * tamanho;
        int de = (int) Math.min(inicio, total);
        int ate = (int) Math.min(inicio + tamanho, total);
        List<EmbarqueLinha> paginaLinhas = mantidas.subList(de, ate);
        Map<UUID, List<ContainerLinha>> containers = consulta.containersDe(org,
                paginaLinhas.stream().map(EmbarqueLinha::id).toList());

        Set<UUID> usuarioIds = new HashSet<>();
        for (EmbarqueLinha l : paginaLinhas) {
            usuarioIds.add(l.createdBy());
            usuarioIds.add(l.updatedBy());
        }
        usuarioIds.remove(null);
        Map<UUID, String> nomes = usuarioIds.isEmpty() ? Map.of() : usuarios.nomes(usuarioIds);

        List<ItemLista> itens = new ArrayList<>();
        for (int i = de; i < ate; i++) {
            EmbarqueLinha l = mantidas.get(i);
            itens.add(new ItemLista(l, avaliados.get(i), containers.getOrDefault(l.id(), List.of()), nomes));
        }
        return new Resultado(itens, resumo, alertas, pagina, tamanho, total, totalPaginas);
    }

    @Transactional(readOnly = true)
    public List<Opcao> exportadores() {
        return consulta.clientes(currentOrg());
    }

    @Transactional(readOnly = true)
    public List<Opcao> importadores() {
        return consulta.clientes(currentOrg());
    }

    @Transactional(readOnly = true)
    public List<Opcao> commodities() {
        return consulta.commodities(currentOrg());
    }

    @Transactional(readOnly = true)
    public List<Opcao> portos() {
        return consulta.portos(currentOrg());
    }

    @Transactional(readOnly = true)
    public List<Opcao> navios() {
        return consulta.navios(currentOrg());
    }

    @Transactional(readOnly = true)
    public List<Opcao> transportadoras() {
        return consulta.transportadoras(currentOrg());
    }

    @Transactional(readOnly = true)
    public List<Opcao> contratos() {
        return consulta.contratos(currentOrg());
    }

    private static void validarPeriodo(LocalDate inicio, LocalDate fim) {
        if (inicio != null && fim != null && inicio.isAfter(fim)) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "dataInicio", MSG_PERIODO_INVALIDO);
        }
    }

    static Entrada entrada(EmbarqueLinha l, Map<UUID, Double> taxaTransp, Map<UUID, Double> taxaPorto) {
        return new Entrada(
                l.id(), l.shipmentNumber(), l.status(), l.eta(), l.ata(), l.quantity(), l.unit(),
                documentosPresentes(l), l.certificadoValidade(),
                l.transportadoraId() == null ? null : taxaTransp.get(l.transportadoraId()),
                l.portoDestinoId() == null ? null : taxaPorto.get(l.portoDestinoId()));
    }

    /** Presentes entre os obrigatorios: DU-E, RE, Invoice, Packing List e BL. */
    public static int documentosPresentes(EmbarqueLinha l) {
        int n = 0;
        for (UUID doc : new UUID[] {l.dueId(), l.reId(), l.invoiceId(), l.packingListId(), l.billOfLadingId()}) {
            if (doc != null) {
                n++;
            }
        }
        return n;
    }

    private static UUID currentOrg() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
