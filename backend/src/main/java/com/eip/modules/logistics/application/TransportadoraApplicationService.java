package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.api.Indicador;
import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.api.MotorIndicadoresService.CargaFrete;
import com.eip.modules.logistics.api.MotorIndicadoresService.Entrega;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Avaliado;
import com.eip.modules.logistics.api.IndicadoresListaEmbarquesService.Entrada;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.ShipmentStatus;
import com.eip.modules.logistics.domain.model.TrackingStatus;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.CadastroLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.EmbarqueLigadoLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.EntregaLinha;
import com.eip.modules.logistics.domain.port.out.TransportadoraConsultaPort.TransportadoraLinha;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Lista e KPIs da tela de Transportadoras (docs/transportadoras-contract.md, secoes 3 e 4). Os
 * indicadores sao calculados pelo {@link MotorIndicadoresService} sobre os embarques ENTREGUE do
 * Tenant; sem entregas ou sem historico o indicador fica em Sem_Dados, nunca estimado. Filtros em
 * E logico, validos para a lista e para os KPIs.
 */
@Service
@RequiredArgsConstructor
public class TransportadoraApplicationService {

    public static final int TAMANHO_PADRAO = 20;
    public static final int TAMANHO_MAXIMO = 100;
    static final String STATUS_ATIVA = "ATIVA";
    static final String MOTIVO_SEM_ENTREGAS = "Transportadora sem embarques entregues";
    static final String MOTIVO_SEM_SCORE = "Nenhuma transportadora com score";
    static final String MOTIVO_SEM_SLA = "Nenhuma transportadora com SLA";
    static final String MOTIVO_SEM_CUSTO = "Nenhuma transportadora com custo por tonelada";

    static final int MAX_EMBARQUES_LIGADOS = 50;
    static final int MAX_ROTAS_FREQUENTES = 10;
    static final BigDecimal SLA_ALERTA_MEDIO = new BigDecimal("80");
    static final BigDecimal SLA_ALERTA_ALTO = new BigDecimal("60");
    static final BigDecimal FATOR_CUSTO_ACIMA_REFERENCIA = new BigDecimal("1.2");
    static final String MOTIVO_SEM_TEMPO = "Sem entregas com ETA e ATA";
    static final String MOTIVO_ROTA_SEM_TEMPO = "Sem entregas com ETD e ATA na rota";
    static final String MOTIVO_ROTA_SEM_FRETE = "Sem frete em BRL nos embarques entregues da rota";

    private final TransportadoraConsultaPort consulta;
    private final MotorIndicadoresService motor;
    private final EmbarqueConsultaPort embarqueConsulta;
    private final IndicadoresListaEmbarquesService indicadoresEmbarque;

    /** Filtros comuns da lista e dos KPIs; nulo ou vazio significa "sem filtro". */
    public record Filtro(
            String q,
            String modalPrincipal,
            String status,
            String state,
            Integer minScore,
            BigDecimal maxCostPerTon) {
    }

    /** Transportadora com os indicadores derivados pelo Motor_Indicadores. */
    public record TransportadoraAvaliada(
            TransportadoraLinha linha,
            Indicador<Integer> score,
            Indicador<BigDecimal> sla,
            Indicador<BigDecimal> custoPorTonelada,
            int totalEntregas) {
    }

    /** Pagina da lista ordenada por razao social e id. */
    public record Pagina(List<TransportadoraAvaliada> itens, long total, int page, int size) {
    }

    /** KPIs do conjunto filtrado. */
    public record Kpis(
            int totalTransportadoras,
            int ativas,
            int transportadorasComEntregas,
            Indicador<Integer> scoreMedio,
            Indicador<BigDecimal> slaMedio,
            Indicador<BigDecimal> custoMedioPorTonelada) {
    }

    /** Opcao de combo. */
    public record Opcao(UUID id, String nome, String cnpj, String status) {
    }

    /** Rota (origem/destino) derivada dos embarques da transportadora. */
    public record Rota(String origem, String destino, int shipmentCount,
                       Indicador<BigDecimal> tempoMedioDias, Indicador<BigDecimal> custoMedioFrete) {
    }

    /** Servicos e cobertura derivados dos embarques. */
    public record Cobertura(String modalPrincipal, List<String> modais, List<String> portos,
                            List<String> paises, List<Rota> rotas, int amostraEmbarques) {
    }

    /** Desempenho da transportadora (Motor_Indicadores). */
    public record Desempenho(Indicador<Integer> score, Indicador<BigDecimal> pontualidade,
                             Indicador<BigDecimal> sla, Indicador<BigDecimal> tempoMedioEntregaDias,
                             Indicador<BigDecimal> custoPorTonelada, int totalEntregas) {
    }

    /** Embarque ligado com atraso e tracking calculados como na tela de Embarques. */
    public record EmbarqueLigado(EmbarqueLigadoLinha linha, int diasAtraso, TrackingStatus tracking) {
    }

    /** Alerta deterministico (nunca de IA). */
    public record Alerta(String severidade, String codigo, String mensagem) {
    }

    /** Detalhe da transportadora; {@code embarques} traz so os 50 mais recentes. */
    public record Detalhe(CadastroLinha cadastro, Cobertura cobertura, Desempenho desempenho,
                          List<EmbarqueLigado> embarques, int totalEmbarques,
                          Indicador<Integer> score, List<Alerta> alertas) {
    }

    /** Detalhe da transportadora do Tenant corrente; 404 quando nao existe (ou e de outro Tenant). */
    @Transactional(readOnly = true)
    public Detalhe detalhe(UUID id) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        CadastroLinha cadastro = consulta.cadastro(org, id).orElseThrow(() -> LogisticsException.notFound(
                "TRANSPORTADORA_NOT_FOUND", "Transportadora não encontrada"));
        List<TransportadoraAvaliada> avaliadas = avaliar(
                consulta.transportadoras(org), consulta.entregas(org), motor);
        TransportadoraAvaliada avaliada = avaliadas.stream()
                .filter(a -> a.linha().id().equals(id)).findFirst().orElseThrow(
                        () -> LogisticsException.notFound("TRANSPORTADORA_NOT_FOUND", "Transportadora não encontrada"));
        List<EmbarqueLigadoLinha> embarques = consulta.embarquesLigados(org, id);
        Double taxaTransp = embarqueConsulta.taxaAtrasoPorTransportadora(org).get(id);
        Map<UUID, Double> taxaPorto = embarqueConsulta.taxaAtrasoPorPortoDestino(org);
        return montarDetalhe(cadastro, avaliada, referenciaCusto(avaliadas), embarques,
                taxaTransp, taxaPorto, indicadoresEmbarque, LocalDate.now());
    }

    @Transactional(readOnly = true)
    public Pagina listar(Filtro filtro, Integer page, Integer size) {
        int pagina = page == null ? 0 : Math.max(0, page);
        int tamanho = size == null || size < 1 ? TAMANHO_PADRAO : Math.min(size, TAMANHO_MAXIMO);
        List<TransportadoraAvaliada> todos = filtradas(filtro);
        long total = todos.size();
        int de = (int) Math.min((long) pagina * tamanho, total);
        int ate = (int) Math.min((long) pagina * tamanho + tamanho, total);
        return new Pagina(List.copyOf(todos.subList(de, ate)), total, pagina, tamanho);
    }

    @Transactional(readOnly = true)
    public Kpis kpis(Filtro filtro) {
        return kpis(filtradas(filtro));
    }

    @Transactional(readOnly = true)
    public List<Opcao> opcoes(String q, boolean somenteAtivas) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        String busca = normalizar(q);
        List<Opcao> out = new ArrayList<>();
        for (TransportadoraLinha t : consulta.transportadoras(org)) {
            if (somenteAtivas && !STATUS_ATIVA.equals(maiuscula(t.status()))) {
                continue;
            }
            if (busca != null && !contem(t.razaoSocial(), busca) && !contem(t.nomeFantasia(), busca)
                    && !correspondeCnpj(t.cnpj(), q)) {
                continue;
            }
            String nome = t.razaoSocial() != null && !t.razaoSocial().isBlank()
                    ? t.razaoSocial() : t.nomeFantasia();
            out.add(new Opcao(t.id(), nome, t.cnpj(), t.status()));
        }
        out.sort(Comparator
                .comparing(Opcao::nome, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(o -> o.id().toString()));
        return out;
    }

    private List<TransportadoraAvaliada> filtradas(Filtro filtro) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        List<TransportadoraAvaliada> avaliadas = avaliar(
                consulta.transportadoras(org), consulta.entregas(org), motor);
        return filtrarEOrdenar(avaliadas, filtro);
    }

    // ------------------------------------------------------------- calculo puro

    /** Deriva SLA, custo por tonelada, score e total de entregas de cada transportadora. */
    static List<TransportadoraAvaliada> avaliar(
            List<TransportadoraLinha> transportadoras, List<EntregaLinha> entregas,
            MotorIndicadoresService motor) {
        Map<UUID, List<EntregaLinha>> porTransportadora = new HashMap<>();
        for (EntregaLinha e : entregas) {
            if (e.transportadoraId() != null) {
                porTransportadora.computeIfAbsent(e.transportadoraId(), k -> new ArrayList<>()).add(e);
            }
        }
        Map<UUID, Indicador<BigDecimal>> slas = new HashMap<>();
        Map<UUID, Indicador<BigDecimal>> custos = new HashMap<>();
        List<BigDecimal> custosExistentes = new ArrayList<>();
        for (TransportadoraLinha t : transportadoras) {
            List<EntregaLinha> es = porTransportadora.getOrDefault(t.id(), List.of());
            if (es.isEmpty()) {
                slas.put(t.id(), Indicador.semDados(MOTIVO_SEM_ENTREGAS));
                custos.put(t.id(), Indicador.semDados(MOTIVO_SEM_ENTREGAS));
                continue;
            }
            slas.put(t.id(), motor.calcularSla(es.stream().map(e -> new Entrega(e.eta(), e.ata())).toList()));
            Indicador<BigDecimal> custo = motor.calcularCustoPorTonelada(cargas(es, motor));
            custos.put(t.id(), custo);
            if (!custo.semDados()) {
                custosExistentes.add(custo.valor());
            }
        }
        // custo de referencia: media simples do custo por tonelada das transportadoras do Tenant
        BigDecimal referencia = media(custosExistentes);

        List<TransportadoraAvaliada> out = new ArrayList<>();
        for (TransportadoraLinha t : transportadoras) {
            int total = porTransportadora.getOrDefault(t.id(), List.of()).size();
            Indicador<BigDecimal> sla = slas.get(t.id());
            Indicador<BigDecimal> custo = custos.get(t.id());
            Indicador<Integer> score = motor.calcularScoreTransportadora(
                    total, sla.valor(), custo.valor(), referencia);
            out.add(new TransportadoraAvaliada(t, score, sla, custo, total));
        }
        return out;
    }

    /** Custo de referencia: media simples do custo por tonelada das transportadoras que tem valor. */
    static BigDecimal referenciaCusto(List<TransportadoraAvaliada> avaliadas) {
        return media(avaliadas.stream().map(a -> a.custoPorTonelada().valor())
                .filter(v -> v != null).toList());
    }

    /** Monta o detalhe a partir de dados ja carregados (sem I/O). */
    static Detalhe montarDetalhe(
            CadastroLinha cadastro, TransportadoraAvaliada avaliada, BigDecimal referencia,
            List<EmbarqueLigadoLinha> embarques, Double taxaAtrasoTransportadora,
            Map<UUID, Double> taxaAtrasoPorto,
            IndicadoresListaEmbarquesService indicadores, LocalDate hoje) {
        List<EmbarqueLigadoLinha> ordenados = new ArrayList<>(embarques);
        ordenados.sort(Comparator
                .comparing(EmbarqueLigadoLinha::updatedAt, Comparator.nullsLast(Comparator.<Instant>reverseOrder()))
                .thenComparing(e -> e.id().toString(), Comparator.reverseOrder()));
        List<EmbarqueLigado> ligados = new ArrayList<>();
        for (EmbarqueLigadoLinha l : ordenados.subList(0, Math.min(MAX_EMBARQUES_LIGADOS, ordenados.size()))) {
            Avaliado a = indicadores.avaliar(new Entrada(
                    l.id(), l.shipmentNumber(), l.status(), l.eta(), l.ata(), l.quantity(), l.unit(),
                    l.documentosPresentes(), l.certificadoValidade(), taxaAtrasoTransportadora,
                    l.portoDestinoId() == null ? null : taxaAtrasoPorto.get(l.portoDestinoId())), hoje);
            ligados.add(new EmbarqueLigado(l, a.diasAtraso(), a.tracking()));
        }
        Desempenho desempenho = desempenho(avaliada, ordenados);
        return new Detalhe(cadastro, cobertura(cadastro, ordenados), desempenho, List.copyOf(ligados),
                ordenados.size(), avaliada.score(), alertas(cadastro, avaliada, referencia));
    }

    private static Desempenho desempenho(TransportadoraAvaliada a, List<EmbarqueLigadoLinha> embarques) {
        List<BigDecimal> dias = new ArrayList<>();
        for (EmbarqueLigadoLinha e : embarques) {
            if (e.status() == ShipmentStatus.ENTREGUE && e.etd() != null && e.ata() != null) {
                dias.add(BigDecimal.valueOf(ChronoUnit.DAYS.between(e.etd(), e.ata())));
            }
        }
        BigDecimal media = media(dias);
        Indicador<BigDecimal> tempo = media != null ? Indicador.de(media)
                : Indicador.semDados(a.totalEntregas() == 0 ? MOTIVO_SEM_ENTREGAS : MOTIVO_SEM_TEMPO);
        return new Desempenho(a.score(), a.sla(), a.sla(), tempo, a.custoPorTonelada(), a.totalEntregas());
    }

    private static Cobertura cobertura(CadastroLinha c, List<EmbarqueLigadoLinha> embarques) {
        Set<String> modais = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> portos = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Set<String> paises = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Map<List<String>, List<EmbarqueLigadoLinha>> rotas = new LinkedHashMap<>();
        for (EmbarqueLigadoLinha e : embarques) {
            adicionar(modais, e.modal());
            adicionar(portos, e.portoOrigemNome());
            adicionar(portos, e.portoDestinoNome());
            adicionar(portos, e.portoTransbordoNome());
            adicionar(paises, e.paisOrigem());
            adicionar(paises, e.paisDestino());
            adicionar(paises, e.paisTransbordo());
            if (e.portoOrigemNome() != null && e.portoDestinoNome() != null) {
                rotas.computeIfAbsent(List.of(e.portoOrigemNome(), e.portoDestinoNome()),
                        k -> new ArrayList<>()).add(e);
            }
        }
        List<Rota> lista = new ArrayList<>();
        rotas.forEach((k, es) -> lista.add(rota(k.get(0), k.get(1), es)));
        lista.sort(Comparator.comparingInt(Rota::shipmentCount).reversed()
                .thenComparing(Rota::origem).thenComparing(Rota::destino));
        List<Rota> top = List.copyOf(lista.subList(0, Math.min(MAX_ROTAS_FREQUENTES, lista.size())));
        return new Cobertura(c.modalPrincipal(), List.copyOf(modais), List.copyOf(portos),
                List.copyOf(paises), top, embarques.size());
    }

    private static Rota rota(String origem, String destino, List<EmbarqueLigadoLinha> es) {
        List<BigDecimal> dias = new ArrayList<>();
        List<BigDecimal> fretes = new ArrayList<>();
        for (EmbarqueLigadoLinha e : es) {
            if (e.status() != ShipmentStatus.ENTREGUE) {
                continue;
            }
            if (e.etd() != null && e.ata() != null) {
                dias.add(BigDecimal.valueOf(ChronoUnit.DAYS.between(e.etd(), e.ata())));
            }
            if (e.freightCost() != null && emBrl(e.currency())) {
                fretes.add(e.freightCost());
            }
        }
        BigDecimal tempo = media(dias);
        BigDecimal frete = media(fretes);
        return new Rota(origem, destino, es.size(),
                tempo == null ? Indicador.semDados(MOTIVO_ROTA_SEM_TEMPO) : Indicador.de(tempo),
                frete == null ? Indicador.semDados(MOTIVO_ROTA_SEM_FRETE) : Indicador.de(frete));
    }

    private static void adicionar(Set<String> set, String v) {
        if (v != null && !v.isBlank()) {
            set.add(v.trim());
        }
    }

    /** Alertas deterministicos; a mensagem traz os numeros que dispararam a regra. */
    static List<Alerta> alertas(CadastroLinha c, TransportadoraAvaliada a, BigDecimal referencia) {
        List<Alerta> out = new ArrayList<>();
        if (a.totalEntregas() == 0) {
            out.add(new Alerta("LOW", "SEM_ENTREGAS", "Transportadora sem embarques entregues (0 entregas)"));
        }
        BigDecimal sla = a.sla().valor();
        if (sla != null && sla.compareTo(SLA_ALERTA_MEDIO) < 0) {
            out.add(new Alerta(sla.compareTo(SLA_ALERTA_ALTO) < 0 ? "HIGH" : "MEDIUM", "SLA_BAIXO",
                    "SLA de " + sla.toPlainString() + "% abaixo de " + SLA_ALERTA_MEDIO.toPlainString() + "%"));
        }
        BigDecimal custo = a.custoPorTonelada().valor();
        if (custo != null && referencia != null
                && custo.compareTo(referencia.multiply(FATOR_CUSTO_ACIMA_REFERENCIA)) > 0) {
            out.add(new Alerta("MEDIUM", "CUSTO_ACIMA_REFERENCIA",
                    "Custo por tonelada de R$ " + custo.toPlainString() + " acima de 1,2 x a referência de R$ "
                            + referencia.toPlainString()));
        }
        String status = maiuscula(c.status());
        if ("SUSPENSA".equals(status)) {
            out.add(new Alerta("HIGH", "STATUS_SUSPENSA", "Transportadora com status SUSPENSA"));
        } else if ("INATIVA".equals(status)) {
            out.add(new Alerta("LOW", "STATUS_INATIVA", "Transportadora com status INATIVA"));
        }
        return List.copyOf(out);
    }

    /** Frete em BRL (ou sem moeda informada) e quantidade em toneladas; outras moedas ficam fora. */
    private static List<CargaFrete> cargas(List<EntregaLinha> entregas, MotorIndicadoresService motor) {
        List<CargaFrete> out = new ArrayList<>();
        for (EntregaLinha e : entregas) {
            if (e.freightCost() == null || !emBrl(e.currency())) {
                continue;
            }
            BigDecimal ton = motor.converterParaToneladas(e.quantity(), e.unit());
            if (ton == null || ton.signum() <= 0) {
                continue;
            }
            out.add(new CargaFrete(e.freightCost(), ton));
        }
        return out;
    }

    private static boolean emBrl(String moeda) {
        return moeda == null || moeda.isBlank() || "BRL".equals(maiuscula(moeda));
    }

    /** Aplica os filtros em E logico e ordena por razao social ascendente e depois id. */
    static List<TransportadoraAvaliada> filtrarEOrdenar(List<TransportadoraAvaliada> avaliadas, Filtro f) {
        Filtro filtro = f == null ? new Filtro(null, null, null, null, null, null) : f;
        String q = normalizar(filtro.q());
        String modal = normalizar(filtro.modalPrincipal());
        String status = normalizar(filtro.status());
        String state = normalizar(filtro.state());
        List<TransportadoraAvaliada> out = new ArrayList<>();
        for (TransportadoraAvaliada a : avaliadas) {
            TransportadoraLinha t = a.linha();
            if (q != null && !contem(t.razaoSocial(), q) && !contem(t.nomeFantasia(), q)
                    && !correspondeCnpj(t.cnpj(), filtro.q())) {
                continue;
            }
            if (modal != null && !modal.equals(normalizar(t.modalPrincipal()))) {
                continue;
            }
            if (status != null && !status.equals(normalizar(t.status()))) {
                continue;
            }
            if (state != null && !state.equals(normalizar(t.state()))) {
                continue;
            }
            if (filtro.minScore() != null
                    && (a.score().valor() == null || a.score().valor() < filtro.minScore())) {
                continue;
            }
            if (filtro.maxCostPerTon() != null
                    && (a.custoPorTonelada().valor() == null
                        || a.custoPorTonelada().valor().compareTo(filtro.maxCostPerTon()) > 0)) {
                continue;
            }
            out.add(a);
        }
        out.sort(Comparator
                .comparing((TransportadoraAvaliada a) -> a.linha().razaoSocial(),
                        Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(a -> a.linha().id().toString()));
        return out;
    }

    /** KPIs do conjunto ja filtrado; medias ignoram transportadoras sem entregas ou sem o indicador. */
    static Kpis kpis(List<TransportadoraAvaliada> lista) {
        int ativas = 0;
        int comEntregas = 0;
        long somaScore = 0;
        int nScore = 0;
        List<BigDecimal> slas = new ArrayList<>();
        List<BigDecimal> custos = new ArrayList<>();
        for (TransportadoraAvaliada a : lista) {
            if (STATUS_ATIVA.equals(maiuscula(a.linha().status()))) {
                ativas++;
            }
            if (a.totalEntregas() <= 0) {
                continue;
            }
            comEntregas++;
            if (a.score().valor() != null) {
                somaScore += a.score().valor();
                nScore++;
            }
            if (a.sla().valor() != null) {
                slas.add(a.sla().valor());
            }
            if (a.custoPorTonelada().valor() != null) {
                custos.add(a.custoPorTonelada().valor());
            }
        }
        Indicador<Integer> score = nScore == 0
                ? Indicador.semDados(MOTIVO_SEM_SCORE)
                : Indicador.de((int) Math.round(somaScore / (double) nScore));
        BigDecimal slaMedio = media(slas);
        BigDecimal custoMedio = media(custos);
        return new Kpis(lista.size(), ativas, comEntregas, score,
                slaMedio == null ? Indicador.semDados(MOTIVO_SEM_SLA) : Indicador.de(slaMedio),
                custoMedio == null ? Indicador.semDados(MOTIVO_SEM_CUSTO) : Indicador.de(custoMedio));
    }

    private static BigDecimal media(List<BigDecimal> valores) {
        if (valores.isEmpty()) {
            return null;
        }
        BigDecimal soma = BigDecimal.ZERO;
        for (BigDecimal v : valores) {
            soma = soma.add(v);
        }
        return soma.divide(BigDecimal.valueOf(valores.size()), 2, RoundingMode.HALF_UP);
    }

    /**
     * CNPJ com ou sem mascara: so quando a busca tem apenas digitos e pontuacao de CNPJ
     * ("12.345", "12345678000195"), para um texto como "Transp 2" nao casar por acidente.
     */
    static boolean correspondeCnpj(String cnpj, String busca) {
        if (cnpj == null || busca == null || !busca.trim().matches("[0-9./\\-\\s]+")) {
            return false;
        }
        String digitos = busca.replaceAll("\\D", "");
        return !digitos.isEmpty() && cnpj.replaceAll("\\D", "").contains(digitos);
    }

    private static boolean contem(String valor, String q) {
        String v = normalizar(valor);
        return v != null && v.contains(q);
    }

    private static String maiuscula(String s) {
        return s == null ? null : s.trim().toUpperCase(Locale.ROOT);
    }

    /** Minusculas, sem acento e sem espacos nas pontas; nulo quando vazio. */
    static String normalizar(String s) {
        return PortoApplicationService.normalizar(s);
    }
}
