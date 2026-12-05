package com.eip.modules.compliance.application;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.ComplianceException.FieldIssue;
import com.eip.modules.compliance.domain.model.RestricaoSeveridade;
import com.eip.modules.compliance.domain.model.RestricaoTipo;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.TipoOpcao;
import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort;
import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort.Nova;
import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort.Restricao;
import com.eip.modules.compliance.api.ExportacaoLeituraPort;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Exportacao;
import com.eip.modules.integration.api.DueLookupApi;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Painel "Restricoes e Embargos Ativos" e cadastro de restricoes regulatorias (requisitos 9.2 a 9.8). Lista as
 * vigentes na data de consulta, cadastra e encerra (define {@code data_fim}); toda alteracao entra no log de
 * auditoria. O tratamento administrativo da DU-E (fonte "Siscomex", leitura via DueLookupApi) so aparece quando o
 * orgao devolve o dado (ver docs/licencas-contract.md).
 */
@Service
public class RestricoesService {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    static final String MSG_FIM = "Data fim deve ser maior ou igual \u00e0 data in\u00edcio";

    private final RestricaoRegulatoriaPort restricoes;
    private final LicencaGestaoPort gestao;
    private final AuditEventPublisherPort auditoria;
    private final Clock clock;

    private final ExportacaoLeituraPort exportacoes;
    private final DueLookupApi due;

    @Autowired
    public RestricoesService(RestricaoRegulatoriaPort restricoes, LicencaGestaoPort gestao,
            AuditEventPublisherPort auditoria, ExportacaoLeituraPort exportacoes, DueLookupApi due) {
        this(restricoes, gestao, auditoria, Clock.system(FUSO), exportacoes, due);
    }

    public RestricoesService(RestricaoRegulatoriaPort restricoes, LicencaGestaoPort gestao,
            AuditEventPublisherPort auditoria, Clock clock) {
        this(restricoes, gestao, auditoria, clock, null, null);
    }

    public RestricoesService(RestricaoRegulatoriaPort restricoes, LicencaGestaoPort gestao,
            AuditEventPublisherPort auditoria, Clock clock, ExportacaoLeituraPort exportacoes, DueLookupApi due) {
        this.restricoes = restricoes;
        this.gestao = gestao;
        this.auditoria = auditoria;
        this.clock = clock;
        this.exportacoes = exportacoes;
        this.due = due;
    }

    /** Dados de cadastro; enums como texto do vocabulario do contrato. */
    public record Entrada(String paisCodigo, UUID productId, String tipo, String severidade, String descricao,
            LocalDate inicio, LocalDate fim, String fonte, String fonteUrl) {
    }

    /** Restricoes vigentes hoje, mais graves e mais recentes primeiro. */
    @Transactional(readOnly = true)
    public List<Restricao> vigentes() {
        UUID org = org();
        LocalDate hoje = LocalDate.now(clock);
        List<Restricao> todas = new ArrayList<>(restricoes.listar(org));
        todas.addAll(restricoesSiscomex(org, hoje));
        return RestricoesPainel.vigentes(todas, hoje);
    }

    /**
     * Tratamento administrativo lido (somente leitura) da DU-E vinculada a cada exportacao nao concluida, como
     * restricao de fonte "Siscomex". Sem numero oficial, falha na consulta ou sem o dado no retorno: nada.
     */
    List<Restricao> restricoesSiscomex(UUID org, LocalDate hoje) {
        if (exportacoes == null || due == null) {
            return List.of();
        }
        UUID usuario = OrganizationContextHolder.current().userId();
        List<Restricao> out = new ArrayList<>();
        try {
            for (Exportacao e : exportacoes.naoConcluidas(org)) {
                var numero = restricoes.numeroOficialDue(org, e.id());
                if (numero.isEmpty()) {
                    continue;
                }
                String json;
                try {
                    json = due.due(org, usuario, null, numero.get()).json();
                } catch (DueLookupApi.LookupException ex) {
                    continue;
                }
                for (String texto : SiscomexTratamentoParser.extrair(json)) {
                    out.add(new Restricao(
                            UUID.nameUUIDFromBytes((e.id() + "|" + texto).getBytes(StandardCharsets.UTF_8)),
                            e.paisDestino() == null ? "" : e.paisDestino().trim(), e.paisDestino(), null, null,
                            "OUTRA", "MEDIA", "DU-E " + numero.get() + ": " + texto, hoje, null, "Siscomex", null,
                            0L));
                }
            }
        } catch (RuntimeException ex) {
            return out;
        }
        return out;
    }

    /** Restricoes de um pais e produto (qualquer vigencia), para a aba Restricoes da licenca. */
    @Transactional(readOnly = true)
    public List<Restricao> doPaisEProduto(String pais, UUID productId) {
        if (pais == null || pais.isBlank()) {
            return List.of();
        }
        return restricoes.listar(org()).stream()
                .filter(r -> r.paisCodigo() != null && r.paisCodigo().trim().equalsIgnoreCase(pais.trim()))
                .filter(r -> r.productId() == null || r.productId().equals(productId))
                .toList();
    }

    @Transactional
    public Restricao criar(Entrada in) {
        UUID org = org();
        UUID usuario = OrganizationContextHolder.current().userId();
        List<FieldIssue> erros = new ArrayList<>();
        String pais = in.paisCodigo() == null ? "" : in.paisCodigo().trim();
        if (!pais.matches("[A-Za-z]{2}")) {
            erros.add(new FieldIssue("countryCode", pais.isEmpty() ? "Campo obrigat\u00f3rio" : "Pa\u00eds inv\u00e1lido"));
        }
        if (!enumValido(RestricaoTipo.class, in.tipo())) {
            erros.add(new FieldIssue("type", "Tipo inv\u00e1lido"));
        }
        if (!enumValido(RestricaoSeveridade.class, in.severidade())) {
            erros.add(new FieldIssue("severity", "Severidade inv\u00e1lida"));
        }
        if (in.descricao() == null || in.descricao().isBlank()) {
            erros.add(new FieldIssue("description", "Campo obrigat\u00f3rio"));
        }
        if (in.inicio() == null) {
            erros.add(new FieldIssue("startDate", "Campo obrigat\u00f3rio"));
        } else if (in.fim() != null && in.fim().isBefore(in.inicio())) {
            erros.add(new FieldIssue("endDate", MSG_FIM));
        }
        if (in.productId() != null && !gestao.existe(org, TipoOpcao.PRODUTO, in.productId())) {
            erros.add(new FieldIssue("productId", "Registro n\u00e3o encontrado"));
        }
        if (!erros.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        UUID id = UUID.randomUUID();
        restricoes.inserir(org, id, new Nova(pais.toUpperCase(java.util.Locale.ROOT), in.productId(), in.tipo(),
                in.severidade(), in.descricao().trim(), in.inicio(), in.fim(),
                in.fonte() == null || in.fonte().isBlank() ? "EIP" : in.fonte().trim(), in.fonteUrl()), usuario);
        auditoria.publicar(org, usuario, "RESTRICAO_CREATE", "RESTRICAO", id.toString());
        return restricoes.porId(org, id).orElseThrow();
    }

    /** Encerra a restricao na data de hoje (ou no inicio, se ela ainda nao comecou). */
    @Transactional
    public Restricao encerrar(UUID id) {
        UUID org = org();
        Restricao r = restricoes.porId(org, id).orElseThrow(
                () -> ComplianceException.notFound("NOT_FOUND", "Restri\u00e7\u00e3o n\u00e3o encontrada: " + id));
        LocalDate hoje = LocalDate.now(clock);
        LocalDate fim = r.inicio() != null && r.inicio().isAfter(hoje) ? r.inicio() : hoje;
        if (!restricoes.definirFim(org, id, fim)) {
            throw ComplianceException.notFound("NOT_FOUND", "Restri\u00e7\u00e3o n\u00e3o encontrada: " + id);
        }
        auditoria.publicar(org, OrganizationContextHolder.current().userId(), "RESTRICAO_END", "RESTRICAO",
                id.toString());
        return restricoes.porId(org, id).orElseThrow();
    }

    private static <E extends Enum<E>> boolean enumValido(Class<E> tipo, String v) {
        if (v == null) {
            return false;
        }
        try {
            Enum.valueOf(tipo, v);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }
}
