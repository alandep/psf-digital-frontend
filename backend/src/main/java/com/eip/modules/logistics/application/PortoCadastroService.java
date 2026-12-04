package com.eip.modules.logistics.application;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.port.out.PortoCadastroPort;
import com.eip.modules.logistics.domain.port.out.PortoCadastroPort.Gravar;
import com.eip.modules.logistics.domain.port.out.PortoCadastroPort.Referencia;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort;
import com.eip.modules.logistics.domain.port.out.PortoConsultaPort.PortoCadastro;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Cadastro e edicao de portos (docs/portos-contract.md, secoes 3 e 3.2). Nome, UN/LOCODE e pais vem de
 * {@code porto_referencia} pelo {@code portoReferenciaId}; o usuario vem da identidade autenticada.
 * Cada criacao/edicao vai ao Historico_Alteracoes (e dai ao AuditEvent) na mesma transacao.
 */
@Service
@RequiredArgsConstructor
public class PortoCadastroService {

    static final BigDecimal LAT_MAX = new BigDecimal("90");
    static final BigDecimal LON_MAX = new BigDecimal("180");

    private final PortoCadastroPort cadastro;
    private final PortoConsultaPort consulta;
    private final HistoricoAlteracoesService historico;

    /** Dados de entrada ja desacoplados do DTO HTTP. */
    public record Comando(
            String portoReferenciaId,
            String city,
            BigDecimal latitude,
            BigDecimal longitude,
            String portType,
            String operator,
            Long annualCapacity,
            String operationalStatus,
            String operatingHours,
            Integer berthCount,
            BigDecimal maxDraft,
            Long storageCapacity,
            Integer siloCount,
            Integer warehouseCount,
            Integer containerYardCapacity,
            List<String> equipment,
            Integer dailyMovementCapacity,
            List<String> supportedModals,
            List<String> customsServices,
            Long version) {
    }

    @Transactional
    public PortoCadastro criar(Comando c) {
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        validarCampos(c);
        Referencia ref = referencia(c);
        UUID id = UUID.randomUUID();
        if (cadastro.existeUnlocode(org, ref.codigo(), id)) {
            throw jaCadastrado();
        }
        cadastro.criar(gravar(id, org, ctx.userId(), ref, c));
        PortoCadastro novo = recarregar(org, id);
        historico.registrar(Tipo.PORTO, id, "CREATE", snapshot(novo));
        return novo;
    }

    @Transactional
    public PortoCadastro editar(UUID id, Comando c) {
        OrganizationContext ctx = OrganizationContextHolder.current();
        UUID org = ctx.organizationId().value();
        validarCampos(c);
        if (c.version() == null) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "version", "version é obrigatório");
        }
        PortoCadastro antes = consulta.cadastro(org, id).orElseThrow(
                () -> LogisticsException.notFound("NOT_FOUND", "Porto não encontrado"));
        Referencia ref = referencia(c);
        if (antes.version() != c.version()) {
            throw versaoDivergente();
        }
        if (cadastro.existeUnlocode(org, ref.codigo(), id)) {
            throw jaCadastrado();
        }
        cadastro.atualizar(gravar(id, org, ctx.userId(), ref, c), c.version());
        PortoCadastro depois = recarregar(org, id);
        historico.registrar(Tipo.PORTO, id, "UPDATE", diff(snapshot(antes), snapshot(depois)));
        return depois;
    }

    // ------------------------------------------------------------------ validacao

    static void validarCampos(Comando c) {
        List<FieldIssue> erros = new ArrayList<>();
        if (vazio(c.portoReferenciaId())) {
            erros.add(new FieldIssue("portoReferenciaId", "portoReferenciaId é obrigatório"));
        }
        if (vazio(c.portType())) {
            erros.add(new FieldIssue("portType", "portType é obrigatório"));
        }
        if (vazio(c.operationalStatus())) {
            erros.add(new FieldIssue("operationalStatus", "operationalStatus é obrigatório"));
        }
        if (c.latitude() != null && c.latitude().abs().compareTo(LAT_MAX) > 0) {
            erros.add(new FieldIssue("latitude", "latitude deve estar entre -90 e 90"));
        }
        if (c.longitude() != null && c.longitude().abs().compareTo(LON_MAX) > 0) {
            erros.add(new FieldIssue("longitude", "longitude deve estar entre -180 e 180"));
        }
        if (c.annualCapacity() != null && c.annualCapacity() < 0) {
            erros.add(new FieldIssue("annualCapacity", "annualCapacity não pode ser negativa"));
        }
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inválidos.", erros);
        }
    }

    private Referencia referencia(Comando c) {
        return cadastro.referencia(c.portoReferenciaId().trim().toUpperCase(Locale.ROOT)).orElseThrow(
                () -> LogisticsException.unprocessable("VALIDATION_ERROR", "portoReferenciaId",
                        "Porto de referência não encontrado"));
    }

    private PortoCadastro recarregar(UUID org, UUID id) {
        return consulta.cadastro(org, id).orElseThrow(
                () -> LogisticsException.notFound("NOT_FOUND", "Porto não encontrado"));
    }

    static LogisticsException jaCadastrado() {
        return LogisticsException.conflict("CONFLICT", "Porto já cadastrado");
    }

    static LogisticsException versaoDivergente() {
        return LogisticsException.conflict("VERSION_CONFLICT",
                "O porto foi alterado por outro usuário. Recarregue e tente novamente.");
    }

    // ------------------------------------------------------------------ mapeamento

    private static Gravar gravar(UUID id, UUID org, UUID userId, Referencia ref, Comando c) {
        return new Gravar(id, org, userId, ref, texto(c.city()), c.latitude(), c.longitude(),
                texto(c.portType()), texto(c.operator()), c.annualCapacity(), texto(c.operationalStatus()),
                texto(c.operatingHours()), c.berthCount(), c.maxDraft(), c.storageCapacity(), c.siloCount(),
                c.warehouseCount(), c.containerYardCapacity(), limpar(c.equipment()),
                c.dailyMovementCapacity(), limpar(c.supportedModals()), limpar(c.customsServices()));
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    private static String texto(String s) {
        return vazio(s) ? null : s.trim();
    }

    private static List<String> limpar(List<String> l) {
        return l == null ? List.of() : l.stream().filter(x -> x != null && !x.isBlank()).map(String::trim).toList();
    }

    // ------------------------------------------------------------------ historico

    static Map<String, Object> snapshot(PortoCadastro c) {
        var p = c.linha();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("portoReferenciaId", p.portoReferenciaId());
        m.put("name", p.name());
        m.put("unLocode", p.unLocode());
        m.put("country", p.country());
        m.put("city", p.city());
        m.put("latitude", plano(p.latitude()));
        m.put("longitude", plano(p.longitude()));
        m.put("portType", p.portType());
        m.put("operator", p.operator());
        m.put("annualCapacity", p.annualCapacity());
        m.put("operationalStatus", p.operationalStatus());
        m.put("operatingHours", p.operatingHours());
        m.put("berthCount", p.berthCount());
        m.put("maxDraft", plano(p.maxDraft()));
        m.put("storageCapacity", p.storageCapacity());
        m.put("siloCount", c.silosCount());
        m.put("warehouseCount", c.warehousesCount());
        m.put("containerYardCapacity", p.containerYardCapacity());
        m.put("equipment", c.equipment());
        m.put("dailyMovementCapacity", p.dailyThroughput());
        m.put("supportedModals", c.supportedModals());
        m.put("customsServices", c.customsServices());
        return m;
    }

    private static String plano(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    static Map<String, Object> diff(Map<String, Object> antes, Map<String, Object> depois) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (var e : depois.entrySet()) {
            Object a = antes.get(e.getKey());
            if (!Objects.equals(a, e.getValue())) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("de", a);
                d.put("para", e.getValue());
                out.put(e.getKey(), d);
            }
        }
        return out;
    }
}
