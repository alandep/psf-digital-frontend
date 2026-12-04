package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.application.EmbarqueQueryService.ItemLista;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.ContainerLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.Cadastro;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.ContainerDados;
import com.eip.modules.logistics.domain.port.out.EmbarqueEscritaPort.EmbarqueDados;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Criacao, edicao, exclusao e detalhe do embarque (abas Geral e Transporte), conforme
 * docs/embarques-contract.md (secoes 5.3, 6.2 e 7). Tabelas de regras: numero livre unico por
 * Tenant ou {@code EMB-AAAA-NNNNN} gerado, quantidade positiva, identificadores validados contra o
 * Tenant (422 no campo), {@code version} divergente (409) e historico de alteracoes com valor
 * anterior e novo.
 *
 * <p>Ganchos para a tarefa 3.18 ({@link #validarDatasETracking}) e para os containers da 3.14
 * (validados por {@link ContainerPesosValidator}: ISO 6346 e pesos).
 */
@Service
@RequiredArgsConstructor
public class EmbarqueApplicationService {

    public static final String MSG_NUMERO_DUPLICADO = "N\u00famero de embarque j\u00e1 cadastrado";
    static final String MSG_OBRIGATORIO = "Campo obrigat\u00f3rio";
    static final String MSG_VERSAO = "O embarque foi alterado por outro usu\u00e1rio. Recarregue e tente novamente.";
    private static final Set<String> UNIDADES = Set.of("MT", "KG", "TON");
    private static final Set<String> MODAIS = Set.of("MARITIMO", "RODOVIARIO", "FERROVIARIO");
    private static final Set<String> TIPOS_FRETE = Set.of("FCL", "LCL", "BULK");
    private static final Set<String> TIPOS_CONTAINER = Set.of("20GP", "40HC", "40HQ", "BULK");

    private final EmbarqueEscritaPort escrita;
    private final EmbarqueConsultaPort consulta;
    private final IndicadoresListaEmbarquesService motor;
    private final HistoricoAlteracoesService historico;

    /** Container recebido (identificadores ja convertidos para UUID). */
    public record ContainerComando(
            UUID id,
            String containerNumber,
            String containerType,
            String sealNumber,
            BigDecimal tareWeight,
            BigDecimal grossWeight,
            BigDecimal netWeight,
            LocalDate stuffingDate) {
    }

    /** Dados de criacao/edicao ({@code version} so vale na edicao). */
    public record Comando(
            String shipmentNumber,
            UUID contractId,
            UUID exporterId,
            UUID importerId,
            UUID commodityId,
            BigDecimal quantity,
            String unit,
            String incoterm,
            String transportMode,
            UUID vesselId,
            UUID shippingCompanyId,
            String bookingNumber,
            UUID billOfLadingId,
            String freightType,
            List<ContainerComando> containers,
            UUID portOriginId,
            UUID portDestinationId,
            UUID transshipmentPortId,
            String routeDescription,
            LocalDate etd,
            LocalDate eta,
            LocalDate ata,
            String trackingUrl,
            ShipmentStatus shipmentStatus,
            BigDecimal freightCost,
            BigDecimal insuranceCost,
            BigDecimal portCharges,
            String currency,
            Long version) {
    }

    @Transactional(readOnly = true)
    public ItemLista obter(UUID id) {
        UUID org = currentOrg();
        return montar(org, id);
    }

    @Transactional
    public ItemLista criar(Comando cmd) {
        UUID org = currentOrg();
        List<FieldIssue> erros = validar(org, cmd, true);
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        validarContainersUnicos(cmd);
        String numero = vazio(cmd.shipmentNumber()) ? gerarNumero(org) : cmd.shipmentNumber().trim();
        if (escrita.numeroExiste(org, numero, null)) {
            throw numeroDuplicado();
        }
        ShipmentStatus status = cmd.shipmentStatus() == null ? ShipmentStatus.PLANEJADO : cmd.shipmentStatus();
        if (status != ShipmentStatus.PLANEJADO) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "shipmentStatus",
                    "Embarque novo deve iniciar como PLANEJADO");
        }
        EmbarqueDados dados = paraDados(UUID.randomUUID(), numero, cmd, status, 0L);
        EmbarqueDados salvo = escrita.criar(org, userId(), dados);
        historico.registrar(Tipo.EMBARQUE, salvo.id(), "CRIACAO", diff(null, salvo));
        return montar(org, salvo.id());
    }

    @Transactional
    public ItemLista atualizar(UUID id, Comando cmd) {
        UUID org = currentOrg();
        EmbarqueDados atual = escrita.buscar(org, id).orElseThrow(() -> naoEncontrado(id));
        List<FieldIssue> erros = validar(org, cmd, false);
        if (cmd.version() == null) {
            erros.add(new FieldIssue("version", MSG_OBRIGATORIO));
        }
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        if (cmd.version() != atual.version()) {
            throw conflitoVersao();
        }
        validarContainersUnicos(cmd);
        String numero = cmd.shipmentNumber().trim();
        if (escrita.numeroExiste(org, numero, id)) {
            throw numeroDuplicado();
        }
        ShipmentStatus status = aplicarStatus(atual.status(), cmd.shipmentStatus());
        EmbarqueDados dados = paraDados(id, numero, cmd, status, cmd.version());
        EmbarqueDados salvo;
        try {
            salvo = escrita.atualizar(org, userId(), dados);
        } catch (ConcurrentModificationConflictException ex) {
            throw conflitoVersao();
        }
        Map<String, Object> alterados = diff(atual, salvo);
        if (!alterados.isEmpty()) {
            historico.registrar(Tipo.EMBARQUE, id, "EDICAO", alterados);
        }
        return montar(org, id);
    }

    @Transactional
    public void excluir(UUID id) {
        UUID org = currentOrg();
        EmbarqueDados atual = escrita.buscar(org, id).orElseThrow(() -> naoEncontrado(id));
        if (atual.status() != ShipmentStatus.PLANEJADO) {
            throw LogisticsException.conflict("SHIPMENT_NOT_DELETABLE",
                    "Somente embarques PLANEJADO podem ser exclu\u00eddos");
        }
        if (escrita.temDocumentosVinculados(org, id)) {
            throw LogisticsException.conflict("SHIPMENT_HAS_DOCUMENTS",
                    "Embarque com documentos vinculados n\u00e3o pode ser exclu\u00eddo");
        }
        escrita.excluir(org, id);
        Map<String, Object> campos = new LinkedHashMap<>();
        campos.put("shipmentNumber", mudanca(atual.shipmentNumber(), null));
        historico.registrar(Tipo.EMBARQUE, id, "EXCLUSAO", campos);
    }

    // ---- validacao ----

    /**
     * ETA &gt;= ETD, ATA &gt;= ETD e trackingUrl https valida (422 no campo). delayDays, trackingStatus
     * e delayRiskScore sao somente leitura (calculados pelo Motor na montagem).
     */
    void validarDatasETracking(Comando cmd, List<FieldIssue> erros) {
        if (cmd.etd() != null && cmd.eta() != null && cmd.eta().isBefore(cmd.etd())) {
            erros.add(new FieldIssue("eta", "ETA n\u00e3o pode ser anterior ao ETD"));
        }
        if (cmd.etd() != null && cmd.ata() != null && cmd.ata().isBefore(cmd.etd())) {
            erros.add(new FieldIssue("ata", "ATA n\u00e3o pode ser anterior ao ETD"));
        }
        if (!vazio(cmd.trackingUrl()) && !urlHttpsValida(cmd.trackingUrl())) {
            erros.add(new FieldIssue("trackingUrl", "URL de tracking deve ser uma URL https v\u00e1lida"));
        }
    }

    static boolean urlHttpsValida(String valor) {
        try {
            java.net.URI uri = new java.net.URI(valor.trim());
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && !uri.getHost().isBlank();
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }

    /**
     * Regra de status na edicao: manter e livre; mudar segue a matriz de transicoes do contrato
     * ({@link ShipmentStatus#canTransitionTo}), com 422 no campo shipmentStatus nas demais.
     */
    static ShipmentStatus aplicarStatus(ShipmentStatus atual, ShipmentStatus pedido) {
        if (pedido == null || pedido == atual) {
            return atual;
        }
        if (!atual.canTransitionTo(pedido)) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "shipmentStatus",
                    "Transi\u00e7\u00e3o de status n\u00e3o permitida: " + atual + " para " + pedido);
        }
        return pedido;
    }

    private List<FieldIssue> validar(UUID org, Comando c, boolean criacao) {
        List<FieldIssue> erros = new ArrayList<>();
        if (!criacao && vazio(c.shipmentNumber())) {
            erros.add(new FieldIssue("shipmentNumber", MSG_OBRIGATORIO));
        }
        if (c.shipmentNumber() != null && c.shipmentNumber().length() > 60) {
            erros.add(new FieldIssue("shipmentNumber", "M\u00e1ximo de 60 caracteres"));
        }
        obrigatorio(erros, "exporterId", c.exporterId());
        obrigatorio(erros, "importerId", c.importerId());
        obrigatorio(erros, "commodityId", c.commodityId());
        obrigatorio(erros, "portOriginId", c.portOriginId());
        obrigatorio(erros, "portDestinationId", c.portDestinationId());
        if (c.quantity() == null) {
            erros.add(new FieldIssue("quantity", MSG_OBRIGATORIO));
        } else if (c.quantity().signum() <= 0) {
            erros.add(new FieldIssue("quantity", "Quantidade deve ser maior que zero"));
        }
        if (vazio(c.unit())) {
            erros.add(new FieldIssue("unit", MSG_OBRIGATORIO));
        } else {
            vocabulario(erros, "unit", c.unit(), UNIDADES);
        }
        if (!vazio(c.transportMode())) {
            vocabulario(erros, "transportMode", c.transportMode(), MODAIS);
        }
        if (!vazio(c.freightType())) {
            vocabulario(erros, "freightType", c.freightType(), TIPOS_FRETE);
        }
        if (c.incoterm() != null && c.incoterm().length() > 10) {
            erros.add(new FieldIssue("incoterm", "M\u00e1ximo de 10 caracteres"));
        }
        if (c.bookingNumber() != null && c.bookingNumber().length() > 60) {
            erros.add(new FieldIssue("bookingNumber", "M\u00e1ximo de 60 caracteres"));
        }
        if (c.routeDescription() != null && c.routeDescription().length() > 500) {
            erros.add(new FieldIssue("routeDescription", "M\u00e1ximo de 500 caracteres"));
        }
        naoNegativo(erros, "freightCost", c.freightCost());
        naoNegativo(erros, "insuranceCost", c.insuranceCost());
        naoNegativo(erros, "portCharges", c.portCharges());
        if (c.currency() != null && c.currency().length() != 3) {
            erros.add(new FieldIssue("currency", "Moeda deve ter 3 letras"));
        }
        validarContainers(erros, c.containers());
        validarDatasETracking(c, erros);
        // Identificadores contra o Tenant (so os que passaram nas checagens de formato acima).
        referencia(erros, org, "exporterId", Cadastro.CLIENTE, c.exporterId());
        referencia(erros, org, "importerId", Cadastro.CLIENTE, c.importerId());
        referencia(erros, org, "commodityId", Cadastro.PRODUTO, c.commodityId());
        referencia(erros, org, "portOriginId", Cadastro.PORTO, c.portOriginId());
        referencia(erros, org, "portDestinationId", Cadastro.PORTO, c.portDestinationId());
        referencia(erros, org, "transshipmentPortId", Cadastro.PORTO, c.transshipmentPortId());
        referencia(erros, org, "vesselId", Cadastro.NAVIO, c.vesselId());
        referencia(erros, org, "shippingCompanyId", Cadastro.TRANSPORTADORA, c.shippingCompanyId());
        referencia(erros, org, "contractId", Cadastro.CONTRATO, c.contractId());
        referencia(erros, org, "billOfLadingId", Cadastro.BILL_OF_LADING, c.billOfLadingId());
        return erros;
    }

    /** Regras basicas, ISO 6346 e consistencia de pesos dos containers (POST/PUT do embarque e 3.14). */
    static void validarContainers(List<FieldIssue> erros, List<ContainerComando> containers) {
        if (containers == null) {
            return;
        }
        ContainerPesosValidator.validar(erros, containers);
        for (int i = 0; i < containers.size(); i++) {
            ContainerComando k = containers.get(i);
            String base = "containers[" + i + "].";
            if (vazio(k.containerNumber())) {
                erros.add(new FieldIssue(base + "containerNumber", MSG_OBRIGATORIO));
            } else if (k.containerNumber().length() > 11) {
                erros.add(new FieldIssue(base + "containerNumber", "M\u00e1ximo de 11 caracteres"));
            }
            if (vazio(k.containerType())) {
                erros.add(new FieldIssue(base + "containerType", MSG_OBRIGATORIO));
            } else {
                vocabulario(erros, base + "containerType", k.containerType(), TIPOS_CONTAINER);
            }
            naoNegativo(erros, base + "tareWeight", k.tareWeight());
            naoNegativo(erros, base + "grossWeight", k.grossWeight());
            naoNegativo(erros, base + "netWeight", k.netWeight());
        }
    }

    /** Numero repetido no mesmo embarque: 409 (restricao unica do banco). */
    private static void validarContainersUnicos(Comando c) {
        if (c.containers() == null) {
            return;
        }
        Set<String> vistos = new java.util.HashSet<>();
        for (int i = 0; i < c.containers().size(); i++) {
            String numero = c.containers().get(i).containerNumber().trim();
            if (!vistos.add(numero)) {
                String msg = "Container j\u00e1 informado neste embarque";
                throw new LogisticsException("DUPLICATE_CONTAINER", msg, 409,
                        List.of(new FieldIssue("containers[" + i + "].containerNumber", msg)));
            }
        }
    }

    private void referencia(List<FieldIssue> erros, UUID org, String campo, Cadastro cadastro, UUID id) {
        if (id != null && !escrita.existe(org, cadastro, id)) {
            erros.add(new FieldIssue(campo, "Registro n\u00e3o encontrado"));
        }
    }

    private static void obrigatorio(List<FieldIssue> erros, String campo, Object valor) {
        if (valor == null) {
            erros.add(new FieldIssue(campo, MSG_OBRIGATORIO));
        }
    }

    private static void vocabulario(List<FieldIssue> erros, String campo, String valor, Set<String> aceitos) {
        if (!aceitos.contains(valor)) {
            erros.add(new FieldIssue(campo, "Valor fora do vocabul\u00e1rio: " + valor));
        }
    }

    private static void naoNegativo(List<FieldIssue> erros, String campo, BigDecimal valor) {
        if (valor != null && valor.signum() < 0) {
            erros.add(new FieldIssue(campo, "N\u00e3o pode ser negativo"));
        }
    }

    // ---- numero gerado ----

    private String gerarNumero(UUID org) {
        String prefixo = "EMB-" + LocalDate.now().getYear() + "-";
        int proximo = escrita.maiorSequencial(org, prefixo) + 1;
        String numero = String.format("%s%05d", prefixo, proximo);
        while (escrita.numeroExiste(org, numero, null)) {
            proximo++;
            numero = String.format("%s%05d", prefixo, proximo);
        }
        return numero;
    }

    // ---- montagem ----

    private ItemLista montar(UUID org, UUID id) {
        EmbarqueLinha linha = consulta.porId(org, id).orElseThrow(() -> naoEncontrado(id));
        List<ContainerLinha> containers = consulta.containersDe(org, List.of(id)).getOrDefault(id, List.of());
        Avaliado avaliado = motor.avaliar(EmbarqueQueryService.entrada(linha,
                consulta.taxaAtrasoPorTransportadora(org), consulta.taxaAtrasoPorPortoDestino(org)),
                LocalDate.now());
        return new ItemLista(linha, avaliado, containers);
    }

    private static EmbarqueDados paraDados(UUID id, String numero, Comando c, ShipmentStatus status, long version) {
        List<ContainerDados> containers = new ArrayList<>();
        if (c.containers() != null) {
            for (ContainerComando k : c.containers()) {
                containers.add(new ContainerDados(k.id(), k.containerNumber().trim(), k.containerType(),
                        k.sealNumber(), k.tareWeight(), k.grossWeight(), k.netWeight(), k.stuffingDate()));
            }
        }
        return new EmbarqueDados(id, numero, c.contractId(), c.exporterId(), c.importerId(), c.commodityId(),
                c.quantity(), c.unit(), c.incoterm(), c.transportMode(), c.vesselId(), c.shippingCompanyId(),
                c.bookingNumber(), c.billOfLadingId(), c.freightType(), c.portOriginId(), c.portDestinationId(),
                c.transshipmentPortId(), c.routeDescription(), c.etd(), c.eta(), c.ata(), c.trackingUrl(),
                status, c.freightCost(), c.insuranceCost(), c.portCharges(), c.currency(), containers, version);
    }

    // ---- historico ----

    /** Campos alterados com valor anterior ({@code de}) e novo ({@code para}); {@code antes} nulo = criacao. */
    static Map<String, Object> diff(EmbarqueDados antes, EmbarqueDados depois) {
        Map<String, Object> a = antes == null ? Map.of() : campos(antes);
        Map<String, Object> d = campos(depois);
        Map<String, Object> alterados = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : d.entrySet()) {
            Object anterior = a.get(e.getKey());
            if (!Objects.equals(anterior, e.getValue())) {
                alterados.put(e.getKey(), mudanca(anterior, e.getValue()));
            }
        }
        return alterados;
    }

    private static Map<String, Object> mudanca(Object de, Object para) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("de", de);
        m.put("para", para);
        return m;
    }

    private static Map<String, Object> campos(EmbarqueDados e) {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, "shipmentNumber", e.shipmentNumber());
        put(m, "contractId", e.contractId());
        put(m, "exporterId", e.exporterId());
        put(m, "importerId", e.importerId());
        put(m, "commodityId", e.commodityId());
        put(m, "quantity", e.quantity());
        put(m, "unit", e.unit());
        put(m, "incoterm", e.incoterm());
        put(m, "transportMode", e.transportMode());
        put(m, "vesselId", e.vesselId());
        put(m, "shippingCompanyId", e.shippingCompanyId());
        put(m, "bookingNumber", e.bookingNumber());
        put(m, "billOfLadingId", e.billOfLadingId());
        put(m, "freightType", e.freightType());
        put(m, "portOriginId", e.portOriginId());
        put(m, "portDestinationId", e.portDestinationId());
        put(m, "transshipmentPortId", e.transshipmentPortId());
        put(m, "routeDescription", e.routeDescription());
        put(m, "etd", e.etd());
        put(m, "eta", e.eta());
        put(m, "ata", e.ata());
        put(m, "trackingUrl", e.trackingUrl());
        put(m, "shipmentStatus", e.status());
        put(m, "freightCost", e.freightCost());
        put(m, "insuranceCost", e.insuranceCost());
        put(m, "portCharges", e.portCharges());
        put(m, "currency", e.currency());
        List<String> containers = new ArrayList<>();
        if (e.containers() != null) {
            for (ContainerDados c : e.containers()) {
                containers.add(c.numero() + ":" + c.tipo());
            }
        }
        containers.sort(String::compareTo);
        m.put("containers", containers.isEmpty() ? null : containers);
        return m;
    }

    /** Valores como texto estavel; numeros sem zeros a direita (10.0 e 10.00 sao iguais). */
    private static void put(Map<String, Object> m, String campo, Object valor) {
        if (valor == null) {
            m.put(campo, null);
        } else if (valor instanceof BigDecimal bd) {
            m.put(campo, bd.stripTrailingZeros().toPlainString());
        } else {
            m.put(campo, valor.toString());
        }
    }

    // ---- erros e contexto ----

    private static LogisticsException numeroDuplicado() {
        return new LogisticsException("DUPLICATE_SHIPMENT_NUMBER", MSG_NUMERO_DUPLICADO, 409,
                List.of(new FieldIssue("shipmentNumber", MSG_NUMERO_DUPLICADO)));
    }

    private static LogisticsException conflitoVersao() {
        return new LogisticsException("CONCURRENT_MODIFICATION", MSG_VERSAO, 409,
                List.of(new FieldIssue("version", MSG_VERSAO)));
    }

    private static LogisticsException naoEncontrado(UUID id) {
        return LogisticsException.notFound("NOT_FOUND", "Embarque n\u00e3o encontrado: " + id);
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    private static UUID currentOrg() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID userId() {
        OrganizationContext ctx = OrganizationContextHolder.current();
        return ctx.userId();
    }
}
