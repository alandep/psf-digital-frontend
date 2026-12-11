package com.eip.modules.lotes.application;

import com.eip.modules.lotes.domain.LotesPort;
import com.eip.modules.lotes.domain.LotesPort.Dados;
import com.eip.modules.lotes.domain.LotesPort.Inspecao;
import com.eip.modules.lotes.domain.LotesPort.Lote;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Controle de Lotes: entrada, reserva, bloqueio, inspecao e score de qualidade. O score e deterministico (inspecao x
 * especificacao do produto no catalogo, validade e situacao do lote); as sugestoes de destino vem do historico real de
 * exportacoes do produto.
 */
@Service
public class LotesService {

    static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final ObjectMapper JSON = new ObjectMapper();
    public static final List<String> STATUS = List.of("DISPONIVEL", "BLOQUEADO", "QUARENTENA", "EM_TRANSITO", "RESERVADO", "ESGOTADO");

    public record Localizacao(UUID warehouseId, String section, String row, String position) {
    }

    /** Lote no formato da tela Controle de Lotes. */
    public record LoteView(UUID id, String loteNumber, String productName, UUID productId, String harvest, String status, UUID warehouseId,
            String warehouseName, BigDecimal quantity, BigDecimal reservedQuantity, BigDecimal exportedQuantity, BigDecimal availableQuantity,
            String unit, LocalDate expiryDate, Localizacao physicalLocation, int aiScore, OffsetDateTime createdAt, OffsetDateTime updatedAt,
            String destinationCountry, String farmName, String farmPlot, String producerName, LocalDate productionDate, String clientName,
            UUID exportId, String exportReference, long version) {
    }

    public record Entrada(UUID productId, String harvest, UUID warehouseId, BigDecimal quantity, String unit, LocalDate expiryDate,
            Localizacao physicalLocation, String destinationCountry, String farmName, String farmPlot, String producerName,
            LocalDate productionDate) {
    }

    public record InspecaoEntrada(BigDecimal humidity, BigDecimal impurity, BigDecimal protein, BigDecimal pH, BigDecimal weight,
            BigDecimal temperature, String color, String odor, boolean pestPresence, String labResults, String inspectedBy,
            OffsetDateTime inspectedAt) {
    }

    public record Sugestao(String destination, int confidence, String reason) {
    }

    public record Alerta(String severity, String description, OffsetDateTime detectedAt) {
    }

    public record Validade(long daysToExpiry, String riskLevel) {
    }

    public record Insights(UUID loteId, int score, List<Sugestao> exportSuggestions, List<Alerta> anomalyAlerts, Validade expiryPrediction,
            OffsetDateTime calculatedAt) {
    }

    final LotesPort port;
    private final JdbcTemplate jdbc;

    public LotesService(LotesPort port, JdbcTemplate jdbc) {
        this.port = port;
        this.jdbc = jdbc;
    }

    static OrganizationContext ctx() {
        return OrganizationContextHolder.current();
    }

    static UUID org() {
        return ctx().organizationId().value();
    }

    // ------------------------------------------------------------------ leitura

    @Transactional(readOnly = true)
    public List<LoteView> listar() {
        Map<UUID, Inspecao> insp = port.ultimasInspecoes(org());
        return port.listar(org()).stream().map(l -> view(l, insp.get(l.id()))).toList();
    }

    @Transactional(readOnly = true)
    public LoteView porId(UUID id) {
        Lote l = exigir(id);
        List<Inspecao> i = port.inspecoes(org(), id);
        return view(l, i.isEmpty() ? null : i.get(0));
    }

    LoteView view(Lote l, Inspecao ultima) {
        BigDecimal disp = l.quantidade().subtract(l.reservado()).subtract(l.exportado());
        return new LoteView(l.id(), l.numero(), l.produtoNome(), l.produtoId(), l.safra(), l.status(), l.armazemId(), l.armazemNome(),
                l.quantidade(), l.reservado(), l.exportado(), disp.max(BigDecimal.ZERO), l.unidade(), l.vencimento(),
                new Localizacao(l.armazemId(), l.secao(), l.fileira(), l.posicao()), score(l, ultima, LocalDate.now(FUSO)).score(), l.criadoEm(),
                l.atualizadoEm(), l.paisDestino(), l.fazenda(), l.talhao(), l.produtor(), l.dataProducao(), l.clienteNome(), l.exportId(),
                l.exportReferencia(), l.versao());
    }

    @Transactional(readOnly = true)
    public List<LotesPort.Movimento> movimentos(UUID id) {
        exigir(id);
        return port.movimentos(org(), id);
    }

    @Transactional(readOnly = true)
    public List<Inspecao> inspecoes(UUID id) {
        exigir(id);
        return port.inspecoes(org(), id);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> referencias() {
        List<String> safras = new ArrayList<>(port.listar(org()).stream().map(Lote::safra).distinct().toList());
        int ano = LocalDate.now(FUSO).getYear();
        for (int a = ano - 2; a <= ano; a++) {
            String s = a + "/" + (a + 1);
            if (!safras.contains(s)) {
                safras.add(s);
            }
        }
        safras.sort(java.util.Comparator.reverseOrder());
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("produtos", port.produtos(org()).stream().map(p -> Map.of("id", p.id(), "nome", p.nome())).toList());
        r.put("armazens", port.armazens(org()));
        r.put("safras", safras);
        return r;
    }

    // ------------------------------------------------------------------ escrita

    @Transactional
    public LoteView criar(Entrada e) {
        Dados d = validar(e, true);
        UUID id = UUID.randomUUID();
        String numero = port.proximoNumero(org(), LocalDate.now(FUSO).getYear());
        String unidade = e.unit() == null || e.unit().isBlank() ? "kg" : e.unit().trim().toLowerCase();
        port.inserir(org(), id, numero, d, unidade, ctx().userId());
        port.registrarMovimento(org(), id, "ENTRY", null, "DISPONIVEL", d.quantidade(), ctx().userId(), nomeUsuario(),
                "Entrada no armaz\u00e9m");
        return porId(id);
    }

    @Transactional
    public LoteView atualizar(UUID id, Entrada e) {
        Lote l = exigir(id);
        if ("ESGOTADO".equals(l.status())) {
            throw new BusinessRuleException("Lote esgotado n\u00e3o pode ser alterado.");
        }
        Dados d = validar(e, false);
        port.atualizarDados(org(), id, new Dados(d.produtoId(), d.safra(), d.armazemId(), l.quantidade(), d.vencimento(), d.paisDestino(),
                d.secao(), d.fileira(), d.posicao(), d.fazenda(), d.talhao(), d.produtor(), d.dataProducao()));
        if (!d.armazemId().equals(l.armazemId())) {
            port.registrarMovimento(org(), id, "TRANSFER", l.status(), l.status(), l.quantidade(), ctx().userId(), nomeUsuario(),
                    "Transfer\u00eancia para outro armaz\u00e9m");
        }
        return porId(id);
    }

    @Transactional
    public LoteView bloquear(UUID id, String notas, boolean quarentena) {
        Lote l = exigir(id);
        String n = Campos.texto(notas, 500);
        if (n == null || n.length() < 5) {
            throw new CamposInvalidosException(Map.of("notes", "Informe o motivo (m\u00ednimo 5 caracteres)"));
        }
        if (List.of("ESGOTADO", "EM_TRANSITO").contains(l.status())) {
            throw new BusinessRuleException("Lote " + l.status().toLowerCase() + " n\u00e3o pode ser bloqueado.");
        }
        String novo = quarentena ? "QUARENTENA" : "BLOQUEADO";
        estoque(l, novo, l.reservado(), l.exportado());
        port.registrarMovimento(org(), id, "BLOCK", l.status(), novo, BigDecimal.ZERO, ctx().userId(), nomeUsuario(), n);
        return porId(id);
    }

    @Transactional
    public LoteView desbloquear(UUID id, String notas) {
        Lote l = exigir(id);
        if (!List.of("BLOQUEADO", "QUARENTENA").contains(l.status())) {
            throw new BusinessRuleException("O lote n\u00e3o est\u00e1 bloqueado.");
        }
        String n = Campos.texto(notas, 500);
        if (n == null || n.length() < 5) {
            throw new CamposInvalidosException(Map.of("notes", "Informe o motivo (m\u00ednimo 5 caracteres)"));
        }
        String novo = statusPorEstoque(l.quantidade(), l.reservado(), l.exportado());
        estoque(l, novo, l.reservado(), l.exportado());
        port.registrarMovimento(org(), id, "UNBLOCK", l.status(), novo, BigDecimal.ZERO, ctx().userId(), nomeUsuario(), n);
        return porId(id);
    }

    @Transactional
    public LoteView reservar(UUID id, BigDecimal qtd, String destino) {
        Lote l = exigir(id);
        if (!List.of("DISPONIVEL", "RESERVADO").contains(l.status())) {
            throw new BusinessRuleException("S\u00f3 \u00e9 poss\u00edvel reservar lotes dispon\u00edveis.");
        }
        BigDecimal disp = l.quantidade().subtract(l.reservado()).subtract(l.exportado());
        if (qtd == null || qtd.signum() <= 0) {
            throw new CamposInvalidosException(Map.of("quantity", "Informe a quantidade"));
        }
        if (qtd.compareTo(disp) > 0) {
            throw new CamposInvalidosException(Map.of("quantity", "Quantidade maior que o dispon\u00edvel (" + disp.stripTrailingZeros().toPlainString()
                    + " " + l.unidade() + ")"));
        }
        String dest = Campos.texto(destino, 120);
        if (dest == null) {
            throw new CamposInvalidosException(Map.of("destination", "Informe o destino da reserva"));
        }
        BigDecimal res = l.reservado().add(qtd);
        String novo = statusPorEstoque(l.quantidade(), res, l.exportado());
        estoque(l, novo, res, l.exportado());
        port.registrarMovimento(org(), id, "RESERVE", l.status(), novo, qtd, ctx().userId(), nomeUsuario(), "Reserva para " + dest);
        return porId(id);
    }

    /** Vincula o lote a uma exportacao (cliente e destino vem da exportacao) para a rastreabilidade. */
    @Transactional
    public LoteView vincularExportacao(UUID id, UUID exportId) {
        Lote l = exigir(id);
        Map<String, Object> ex = port.exportacao(org(), exportId)
                .orElseThrow(() -> new CamposInvalidosException(Map.of("exportId", "Exporta\u00e7\u00e3o n\u00e3o encontrada")));
        port.vincularExportacao(org(), id, exportId, (UUID) ex.get("customer_id"), (String) ex.get("destination_country"));
        port.registrarMovimento(org(), id, "STATUS_CHANGE", l.status(), l.status(), BigDecimal.ZERO, ctx().userId(), nomeUsuario(),
                "Vinculado \u00e0 exporta\u00e7\u00e3o " + ex.get("reference"));
        return porId(id);
    }

    @Transactional
    public Inspecao inspecionar(UUID id, InspecaoEntrada e) {
        exigir(id);
        Map<String, String> err = new LinkedHashMap<>();
        faixa(err, "humidity", e.humidity(), 0, 100);
        faixa(err, "impurity", e.impurity(), 0, 100);
        faixa(err, "protein", e.protein(), 0, 100);
        faixa(err, "pH", e.pH(), 0, 14);
        faixa(err, "temperature", e.temperature(), -50, 80);
        faixa(err, "weight", e.weight(), 0, 1000);
        String insp = Campos.texto(e.inspectedBy(), 120);
        if (insp == null) {
            err.put("inspectedBy", "Informe o respons\u00e1vel pela inspe\u00e7\u00e3o");
        }
        OffsetDateTime em = e.inspectedAt() == null ? OffsetDateTime.now(FUSO) : e.inspectedAt();
        if (em.isAfter(OffsetDateTime.now(FUSO).plusMinutes(5))) {
            err.put("inspectedAt", "Data da inspe\u00e7\u00e3o no futuro");
        }
        if (!err.isEmpty()) {
            throw new CamposInvalidosException(err);
        }
        Inspecao i = new Inspecao(UUID.randomUUID(), id, e.humidity(), e.impurity(), e.protein(), e.pH(), e.weight(), e.temperature(),
                Campos.texto(e.color(), 60), Campos.texto(e.odor(), 60), e.pestPresence(), Campos.texto(e.labResults(), 2000), insp, em);
        port.inserirInspecao(org(), i);
        return i;
    }

    @Transactional
    public LotesPort.Armazem criarArmazem(String nome, String cidade, String uf, BigDecimal capacidade) {
        String n = Campos.texto(nome, 120);
        if (n == null) {
            throw new CamposInvalidosException(Map.of("nome", "Informe o nome do armaz\u00e9m"));
        }
        if (port.armazens(org()).stream().anyMatch(a -> a.nome().equalsIgnoreCase(n))) {
            throw new CamposInvalidosException(Map.of("nome", "J\u00e1 existe armaz\u00e9m com este nome"));
        }
        String u = uf == null || uf.isBlank() ? null : uf.trim().toUpperCase();
        if (u != null && !u.matches("[A-Z]{2}")) {
            throw new CamposInvalidosException(Map.of("uf", "UF inv\u00e1lida"));
        }
        UUID id = port.inserirArmazem(org(), n, Campos.texto(cidade, 120), u, capacidade);
        return port.armazem(org(), id).orElseThrow();
    }

    @Transactional
    public void ativarArmazem(UUID id, boolean ativo) {
        port.armazem(org(), id).orElseThrow(() -> new ResourceNotFoundException("Armaz\u00e9m n\u00e3o encontrado"));
        port.ativarArmazem(org(), id, ativo);
    }

    // ------------------------------------------------------------------ IA / score

    @Transactional(readOnly = true)
    public Insights insights(UUID id) {
        Lote l = exigir(id);
        List<Inspecao> i = port.inspecoes(org(), id);
        Insights base = score(l, i.isEmpty() ? null : i.get(0), LocalDate.now(FUSO));
        Map<String, Long> destinos = port.destinosDoProduto(org(), l.produtoId());
        long total = destinos.values().stream().mapToLong(Long::longValue).sum();
        List<Sugestao> sug = destinos.entrySet().stream().map(en -> new Sugestao(en.getKey(),
                (int) Math.round(100.0 * en.getValue() / Math.max(1, total)),
                en.getValue() + " exporta\u00e7\u00e3o(\u00f5es) anterior(es) deste produto para " + en.getKey())).toList();
        return new Insights(id, base.score(), sug, base.anomalyAlerts(), base.expiryPrediction(), OffsetDateTime.now(FUSO));
    }

    /** Score 0-100: inspecao dentro da especificacao do catalogo, validade e situacao do lote. */
    static Insights score(Lote l, Inspecao ultima, LocalDate hoje) {
        int s = 100;
        List<Alerta> alertas = new ArrayList<>();
        OffsetDateTime agora = OffsetDateTime.now(FUSO);
        JsonNode specs = specs(l.produtoDados());
        if (ultima == null) {
            s -= 15;
            alertas.add(new Alerta("MEDIUM", "Lote sem inspe\u00e7\u00e3o de qualidade registrada", agora));
        } else {
            if (acima(ultima.umidade(), specs.path("moisture_max"))) {
                s -= 20;
                alertas.add(new Alerta("HIGH", "Umidade " + ultima.umidade().stripTrailingZeros().toPlainString() + "% acima do m\u00e1ximo da especifica\u00e7\u00e3o ("
                        + specs.path("moisture_max").asText() + "%)", ultima.em()));
            }
            if (acima(ultima.impureza(), specs.path("foreign_material_max"))) {
                s -= 15;
                alertas.add(new Alerta("MEDIUM", "Impureza acima do m\u00e1ximo da especifica\u00e7\u00e3o", ultima.em()));
            }
            if (abaixo(ultima.proteina(), specs.path("protein_min"))) {
                s -= 10;
                alertas.add(new Alerta("MEDIUM", "Prote\u00edna abaixo do m\u00ednimo da especifica\u00e7\u00e3o", ultima.em()));
            }
            if (ultima.pragas()) {
                s -= 30;
                alertas.add(new Alerta("CRITICAL", "Presen\u00e7a de pragas na \u00faltima inspe\u00e7\u00e3o", ultima.em()));
            }
            if (ChronoUnit.DAYS.between(ultima.em().toLocalDate(), hoje) > 180) {
                s -= 5;
                alertas.add(new Alerta("LOW", "\u00daltima inspe\u00e7\u00e3o tem mais de 180 dias", ultima.em()));
            }
        }
        long dias = ChronoUnit.DAYS.between(hoje, l.vencimento());
        String risco = dias < 0 ? "CRITICAL" : dias <= 30 ? "HIGH" : dias <= 90 ? "MEDIUM" : "LOW";
        if (dias < 0) {
            s -= 50;
            alertas.add(new Alerta("CRITICAL", "Lote vencido h\u00e1 " + (-dias) + " dia(s)", agora));
        } else if (dias <= 30) {
            s -= 20;
            alertas.add(new Alerta("HIGH", "Vence em " + dias + " dia(s)", agora));
        } else if (dias <= 90) {
            s -= 10;
        }
        if (List.of("BLOQUEADO", "QUARENTENA").contains(l.status())) {
            s -= 20;
        }
        return new Insights(l.id(), Math.max(0, Math.min(100, s)), List.of(), alertas, new Validade(dias, risco), agora);
    }

    // ------------------------------------------------------------------ apoio

    private Dados validar(Entrada e, boolean novo) {
        Map<String, String> err = new LinkedHashMap<>();
        if (e.productId() == null || port.produto(org(), e.productId()).isEmpty()) {
            err.put("productId", "Selecione um produto do cat\u00e1logo");
        }
        if (e.warehouseId() == null || port.armazem(org(), e.warehouseId()).filter(LotesPort.Armazem::ativo).isEmpty()) {
            err.put("warehouseId", "Selecione um armaz\u00e9m ativo");
        }
        String safra = e.harvest() == null ? "" : e.harvest().trim();
        if (!safra.matches("\\d{4}(/\\d{4})?") || (safra.length() == 9
                && Integer.parseInt(safra.substring(5)) - Integer.parseInt(safra.substring(0, 4)) != 1)) {
            err.put("harvest", "Use o formato 2024/2025");
        }
        if (novo && (e.quantity() == null || e.quantity().signum() <= 0)) {
            err.put("quantity", "Informe a quantidade");
        }
        if (e.expiryDate() == null) {
            err.put("expiryDate", "Informe o vencimento");
        } else if (novo && !e.expiryDate().isAfter(LocalDate.now(FUSO))) {
            err.put("expiryDate", "Vencimento deve ser futuro");
        }
        Localizacao loc = e.physicalLocation();
        if (loc == null || Campos.vazio(loc.section()) || Campos.vazio(loc.row()) || Campos.vazio(loc.position())) {
            err.put("physicalLocation", "Informe se\u00e7\u00e3o, fileira e posi\u00e7\u00e3o");
        }
        if (e.productionDate() != null && e.productionDate().isAfter(LocalDate.now(FUSO))) {
            err.put("productionDate", "Data de produ\u00e7\u00e3o no futuro");
        }
        if (!err.isEmpty()) {
            throw new CamposInvalidosException(err);
        }
        return new Dados(e.productId(), safra, e.warehouseId(), e.quantity(), e.expiryDate(), Campos.texto(e.destinationCountry(), 80),
                Campos.texto(loc.section(), 30), Campos.texto(loc.row(), 30), Campos.texto(loc.position(), 30), Campos.texto(e.farmName(), 160),
                Campos.texto(e.farmPlot(), 80), Campos.texto(e.producerName(), 160), e.productionDate());
    }

    private void estoque(Lote l, String status, BigDecimal reservado, BigDecimal exportado) {
        if (port.atualizarEstoque(org(), l.id(), l.versao(), status, reservado, exportado) == 0) {
            throw new ConcurrentModificationConflictException("O lote foi alterado por outro usu\u00e1rio. Recarregue e tente de novo.");
        }
    }

    static String statusPorEstoque(BigDecimal qtd, BigDecimal reservado, BigDecimal exportado) {
        BigDecimal disp = qtd.subtract(reservado).subtract(exportado);
        if (disp.signum() > 0) {
            return "DISPONIVEL";
        }
        return exportado.compareTo(qtd) >= 0 ? "ESGOTADO" : "RESERVADO";
    }

    private static void faixa(Map<String, String> err, String campo, BigDecimal v, double min, double max) {
        if (v != null && (v.doubleValue() < min || v.doubleValue() > max)) {
            err.put(campo, "Valor entre " + (int) min + " e " + (int) max);
        }
    }

    private static boolean acima(BigDecimal v, JsonNode limite) {
        return v != null && limite.isNumber() && v.doubleValue() > limite.asDouble();
    }

    private static boolean abaixo(BigDecimal v, JsonNode limite) {
        return v != null && limite.isNumber() && v.doubleValue() < limite.asDouble();
    }

    static JsonNode specs(String dados) {
        try {
            return dados == null ? JSON.createObjectNode() : JSON.readTree(dados).path("quality_specs");
        } catch (Exception e) {
            return JSON.createObjectNode();
        }
    }

    private String nomeUsuario() {
        var l = jdbc.queryForList("SELECT name FROM app_user WHERE id = ?", String.class, ctx().userId());
        return l.isEmpty() ? null : l.get(0);
    }

    Lote exigir(UUID id) {
        return port.porId(org(), id).orElseThrow(() -> new ResourceNotFoundException("Lote n\u00e3o encontrado: " + id));
    }
}
