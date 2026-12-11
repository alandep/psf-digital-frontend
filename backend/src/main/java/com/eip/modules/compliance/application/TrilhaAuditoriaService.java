package com.eip.modules.compliance.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.domain.port.out.TrilhaAuditoriaPort;
import com.eip.modules.compliance.domain.port.out.TrilhaAuditoriaPort.Linha;
import com.eip.modules.compliance.domain.port.out.TrilhaAuditoriaPort.Usuario;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;

/**
 * Trilha de Auditoria (docs/configuracoes-auditoria-contract.md): eventos registrados automaticamente pelo BFF,
 * eventos de negocio antigos e eventos de seguranca, normalizados em acao e modulo. Somente leitura.
 */
@Service
public class TrilhaAuditoriaService {

    public static final int LIMITE = 5000;
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final Set<String> ACOES_CRITICAS = Set.of("EXCLUSAO", "SEGURANCA", "REJEICAO");

    private final TrilhaAuditoriaPort port;

    public TrilhaAuditoriaService(TrilhaAuditoriaPort port) {
        this.port = port;
    }

    public record Filtro(String q, String acao, String modulo, UUID usuarioId, LocalDate dataInicio, LocalDate dataFim,
            Boolean critico) {
    }

    public record Evento(Linha linha, String acao, String modulo, boolean critico) {
    }

    public record Kpis(long total, long hoje, long usuariosUnicos, long criticas, String moduloMaisAtivo, Instant ultimoEvento) {
    }

    @Transactional(readOnly = true)
    public List<Evento> listar(Filtro f) {
        if (f != null && f.dataInicio() != null && f.dataFim() != null && f.dataFim().isBefore(f.dataInicio())) {
            throw new CamposInvalidosException(Map.of("dataFim", "Data final antes da inicial"));
        }
        Instant de = f == null || f.dataInicio() == null ? null : f.dataInicio().atStartOfDay(FUSO).toInstant();
        Instant ate = f == null || f.dataFim() == null ? null : f.dataFim().plusDays(1).atStartOfDay(FUSO).toInstant();
        String q = Campos.norm(f == null ? null : f.q());
        return port.listar(org(), de, ate, LIMITE).stream().map(TrilhaAuditoriaService::normalizar)
                .filter(e -> f == null || Campos.vazio(f.acao()) || f.acao().equals(e.acao()))
                .filter(e -> f == null || Campos.vazio(f.modulo()) || f.modulo().equals(e.modulo()))
                .filter(e -> f == null || f.usuarioId() == null || f.usuarioId().equals(e.linha().usuarioId()))
                .filter(e -> f == null || f.critico() == null || f.critico() == e.critico())
                .filter(e -> q.isEmpty() || Campos.norm(e.linha().descricao()).contains(q) || Campos.norm(e.linha().usuarioNome()).contains(q)
                        || Campos.norm(e.linha().usuarioEmail()).contains(q) || Campos.norm(e.linha().caminho()).contains(q)
                        || Campos.norm(e.linha().tipoRecurso()).contains(q) || Campos.norm(e.linha().entidadeId()).contains(q)
                        || Campos.norm(e.linha().ip()).contains(q) || Campos.norm(e.linha().acaoBruta()).contains(q))
                .toList();
    }

    @Transactional(readOnly = true)
    public Kpis kpis(Filtro f) {
        List<Evento> l = listar(f);
        Instant hoje = LocalDate.now(FUSO).atStartOfDay(FUSO).toInstant();
        String topo = l.stream().collect(Collectors.groupingBy(Evento::modulo, Collectors.counting())).entrySet().stream()
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        return new Kpis(l.size(), l.stream().filter(e -> !e.linha().quando().isBefore(hoje)).count(),
                l.stream().map(e -> e.linha().usuarioId()).filter(u -> u != null).distinct().count(),
                l.stream().filter(Evento::critico).count(), topo,
                l.stream().map(e -> e.linha().quando()).max(Comparator.naturalOrder()).orElse(null));
    }

    @Transactional(readOnly = true)
    public List<Usuario> usuarios() {
        return port.usuarios(org());
    }

    /** Eventos antigos (sem modulo) e de seguranca recebem acao e modulo derivados do texto original. */
    static Evento normalizar(Linha l) {
        String bruta = l.acaoBruta() == null ? "" : l.acaoBruta().toUpperCase(Locale.ROOT);
        String acao;
        String modulo;
        if ("SEGURANCA".equals(l.origem())) {
            acao = bruta.contains("LOGIN") ? "LOGIN" : bruta.contains("EXPORT") ? "EXPORTACAO" : "SEGURANCA";
            modulo = "USUARIOS";
        } else if (l.modulo() != null) {
            acao = bruta;
            modulo = l.modulo();
        } else {
            acao = bruta.contains("EXPORT") ? "EXPORTACAO" : bruta.contains("DELETE") || bruta.endsWith("_END") || bruta.contains("REMOV")
                    ? "EXCLUSAO" : bruta.contains("UPDATE") || bruta.contains("EDIT") ? "ATUALIZACAO"
                    : bruta.contains("SYNC") || bruta.contains("VALIDATION") ? "EXECUCAO" : "CRIACAO";
            String rt = l.tipoRecurso() == null ? "" : l.tipoRecurso().toUpperCase(Locale.ROOT);
            modulo = Set.of("LICENCA", "RESTRICAO", "SCREENING").contains(rt) ? "COMPLIANCE" : "EXPORT".equals(rt) ? "EXPORTACOES"
                    : Set.of("EMBARQUE", "CONTAINER", "NAVIO", "PORTO", "TRANSPORTADORA").contains(rt) ? "LOGISTICA"
                    : rt.isEmpty() ? "SISTEMA" : rt;
        }
        boolean critico = ACOES_CRITICAS.contains(acao) || (l.status() != null && (l.status() == 401 || l.status() == 403
                || l.status() >= 500)) || ("ADMIN".equals(modulo) && !"EXPORTACAO".equals(acao));
        return new Evento(l, acao, modulo, critico);
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
