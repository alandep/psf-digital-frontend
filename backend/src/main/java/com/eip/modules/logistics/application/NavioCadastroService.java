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

import com.eip.modules.logistics.api.MotorIndicadoresService;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.model.LogisticsException.FieldIssue;
import com.eip.modules.logistics.domain.model.NavioTipo;
import com.eip.modules.logistics.domain.model.UnidadeCapacidade;
import com.eip.modules.logistics.domain.port.out.NavioPort;
import com.eip.modules.logistics.domain.port.out.NavioPort.Gravar;
import com.eip.modules.logistics.domain.port.out.NavioPort.NavioLinha;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Cadastro e edicao de navios ("Rastrear Navio"; docs/navios-contract.md). Valida IMO (Formula F3), capacidade,
 * bandeira e operador; IMO unico por Tenant (409) e controle por {@code version} (409). Cada criacao e edicao vai ao
 * Historico_Alteracoes (entity_type NAVIO) na mesma transacao.
 */
@Service
@RequiredArgsConstructor
public class NavioCadastroService {

    static final String MSG_IMO_INVALIDO = "IMO inválido";
    static final String MSG_IMO_DUPLICADO = "IMO já cadastrado";
    static final String MSG_CAPACIDADE = "Capacidade deve ser maior que zero";
    static final String MSG_VERSAO = "O navio foi alterado por outro usuário. Recarregue e tente novamente.";

    private final NavioPort navios;
    private final MotorIndicadoresService motor;
    private final HistoricoAlteracoesService historico;

    /** Dados de entrada ja desacoplados do DTO HTTP. */
    public record Comando(
            String name,
            String imoNumber,
            String flagCode,
            NavioTipo vesselType,
            BigDecimal capacity,
            UnidadeCapacidade capacityUnit,
            String operatorId,
            String voyageNumber,
            Long version,
            String owner,
            Integer yearBuilt,
            BigDecimal length,
            BigDecimal beam,
            BigDecimal draft,
            BigDecimal grossTonnage,
            BigDecimal deadweight) {
    }

    @Transactional
    public UUID criar(Comando c) {
        UUID org = org();
        Gravar g = validar(org, UUID.randomUUID(), c);
        if (navios.existeImo(org, g.imo(), g.id())) {
            throw LogisticsException.conflict("CONFLICT", MSG_IMO_DUPLICADO);
        }
        navios.criar(g);
        NavioLinha novo = recarregar(org, g.id());
        historico.registrar(Tipo.NAVIO, g.id(), "CRIACAO", snapshot(novo));
        return g.id();
    }

    @Transactional
    public UUID editar(UUID id, Comando c) {
        UUID org = org();
        Gravar g = validar(org, id, c);
        if (c.version() == null) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "version", "version é obrigatório");
        }
        NavioLinha antes = navios.porId(org, id).orElseThrow(
                () -> LogisticsException.notFound("NOT_FOUND", "Navio não encontrado"));
        if (antes.version() != c.version()) {
            throw LogisticsException.conflict("VERSION_CONFLICT", MSG_VERSAO);
        }
        if (navios.existeImo(org, g.imo(), id)) {
            throw LogisticsException.conflict("CONFLICT", MSG_IMO_DUPLICADO);
        }
        navios.atualizar(g, c.version());
        NavioLinha depois = recarregar(org, id);
        historico.registrar(Tipo.NAVIO, id, "EDICAO", diff(snapshot(antes), snapshot(depois)));
        return id;
    }

    // ------------------------------------------------------------------ validacao

    private Gravar validar(UUID org, UUID id, Comando c) {
        List<FieldIssue> erros = new ArrayList<>();
        if (vazio(c.name())) {
            erros.add(new FieldIssue("name", "name é obrigatório"));
        }
        String imo = c.imoNumber() == null ? null : c.imoNumber().trim();
        if (vazio(imo)) {
            erros.add(new FieldIssue("imoNumber", "imoNumber é obrigatório"));
        } else if (!motor.validarImo(imo)) {
            erros.add(new FieldIssue("imoNumber", MSG_IMO_INVALIDO));
        }
        String flag = c.flagCode() == null ? null : c.flagCode().trim().toUpperCase(Locale.ROOT);
        if (vazio(flag)) {
            erros.add(new FieldIssue("flagCode", "flagCode é obrigatório"));
        } else if (!navios.paisExiste(flag)) {
            erros.add(new FieldIssue("flagCode", "Bandeira não encontrada no cadastro de países"));
        }
        if (c.vesselType() == null) {
            erros.add(new FieldIssue("vesselType", "vesselType é obrigatório"));
        }
        if (c.capacity() == null) {
            erros.add(new FieldIssue("capacity", "capacity é obrigatório"));
        } else if (c.capacity().signum() <= 0) {
            erros.add(new FieldIssue("capacity", MSG_CAPACIDADE));
        }
        if (c.capacityUnit() == null) {
            erros.add(new FieldIssue("capacityUnit", "capacityUnit é obrigatório"));
        }
        UUID operador = null;
        if (vazio(c.operatorId())) {
            erros.add(new FieldIssue("operatorId", "operatorId é obrigatório"));
        } else {
            try {
                operador = UUID.fromString(c.operatorId().trim());
                if (!navios.operadorExiste(org, operador)) {
                    erros.add(new FieldIssue("operatorId", "Operador não encontrado no cadastro de transportadoras"));
                }
            } catch (IllegalArgumentException ex) {
                erros.add(new FieldIssue("operatorId", "operatorId inválido"));
            }
        }
        negativo(erros, "yearBuilt", c.yearBuilt() == null ? null : BigDecimal.valueOf(c.yearBuilt()));
        negativo(erros, "length", c.length());
        negativo(erros, "beam", c.beam());
        negativo(erros, "draft", c.draft());
        negativo(erros, "grossTonnage", c.grossTonnage());
        negativo(erros, "deadweight", c.deadweight());
        if (!erros.isEmpty()) {
            throw LogisticsException.unprocessable("VALIDATION_ERROR", "Dados inválidos.", erros);
        }
        return new Gravar(id, org, c.name().trim(), imo, flag, c.vesselType(), c.capacity(), c.capacityUnit(),
                operador, texto(c.voyageNumber()), texto(c.owner()), c.yearBuilt(), c.length(), c.beam(),
                c.draft(), c.grossTonnage(), c.deadweight());
    }

    private static void negativo(List<FieldIssue> erros, String campo, BigDecimal v) {
        if (v != null && v.signum() < 0) {
            erros.add(new FieldIssue(campo, campo + " não pode ser negativo"));
        }
    }

    private NavioLinha recarregar(UUID org, UUID id) {
        return navios.porId(org, id).orElseThrow(
                () -> LogisticsException.notFound("NOT_FOUND", "Navio não encontrado"));
    }

    private static boolean vazio(String s) {
        return s == null || s.isBlank();
    }

    private static String texto(String s) {
        return vazio(s) ? null : s.trim();
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    // ------------------------------------------------------------------ historico

    static Map<String, Object> snapshot(NavioLinha n) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", n.name());
        m.put("imoNumber", n.imo());
        m.put("flagCode", n.flagCode());
        m.put("vesselType", n.tipo() == null ? null : n.tipo().name());
        m.put("capacity", plano(n.capacidade()));
        m.put("capacityUnit", n.unidade() == null ? null : n.unidade().name());
        m.put("operatorId", n.operadorId() == null ? null : n.operadorId().toString());
        m.put("voyageNumber", n.numeroViagem());
        m.put("owner", n.proprietario());
        m.put("yearBuilt", n.anoConstrucao());
        m.put("length", plano(n.comprimento()));
        m.put("beam", plano(n.boca()));
        m.put("draft", plano(n.calado()));
        m.put("grossTonnage", plano(n.arqueacaoBruta()));
        m.put("deadweight", plano(n.porteBruto()));
        return m;
    }

    /** Campos alterados no formato {@code {campo: {de, para}}}; vazio quando nada mudou. */
    static Map<String, Object> diff(Map<String, Object> antes, Map<String, Object> depois) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : depois.entrySet()) {
            Object a = antes.get(e.getKey());
            if (!Objects.equals(a, e.getValue())) {
                Map<String, Object> par = new LinkedHashMap<>();
                par.put("de", a);
                par.put("para", e.getValue());
                out.put(e.getKey(), par);
            }
        }
        return out;
    }

    private static String plano(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }
}
