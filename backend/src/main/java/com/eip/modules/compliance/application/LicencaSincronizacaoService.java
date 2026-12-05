package com.eip.modules.compliance.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.compliance.application.LicencaVerificacaoService.Resultado;
import com.eip.modules.compliance.domain.motor.MotorCompliance;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import com.eip.modules.compliance.domain.port.out.LicencaConsultaOficialPort;
import com.eip.modules.compliance.domain.port.out.LicencaConsultaOficialPort.Consulta;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Linha;
import com.eip.modules.compliance.domain.port.out.TimelineLicencaRepositoryPort;
import com.eip.modules.integration.api.DueLookupApi.LookupException;
import com.eip.modules.integration.api.DueLookupApi.LookupResult;
import com.eip.modules.integration.api.LpcoLookupApi;
import com.eip.modules.reference.api.OrgaoReguladorPort;
import com.eip.modules.reference.api.OrgaoReguladorPort.Integracao;
import com.eip.modules.reference.api.OrgaoReguladorPort.Orgao;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * "Sincronizar" licencas (requisitos 17.x e 25.x): consulta somente leitura ({@code LpcoLookupApi}, GET) das
 * licencas com orgao integrado e numero oficial informado. Cache de 5 minutos por licenca e Tenant
 * ({@code licenca_consulta_oficial}). Orgao sem integracao (ANVISA e outros) e contado a parte; credencial ausente
 * ("Nao configurado") e falha preservam o ultimo status lido, com codigo estavel. Divergencia entre o status oficial e
 * o efetivo vai para a Timeline_Licenca e para a verificacao STATUS_OFICIAL, sem alterar o status persistido.
 */
@Service
public class LicencaSincronizacaoService {

    private static final Logger LOG = LoggerFactory.getLogger(LicencaSincronizacaoService.class);
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    public static final Duration TTL = Duration.ofMinutes(5);
    static final String CODIGO_NAO_CONFIGURADO = "NOT_CONFIGURED";
    private static final List<String> CAMPOS_STATUS = List.of("situacao", "situacaoLpco", "status");

    /** Resumo da sincronizacao. */
    public record Resumo(int consultadas, int atualizadas, int semIntegracao, int comFalha, boolean naoConfigurado) {
    }

    private final MotorCompliance motor = new MotorCompliance();
    private final LicencaGestaoPort gestao;
    private final LicencaConsultaOficialPort cache;
    private final OrgaoReguladorPort orgaos;
    private final LpcoLookupApi lpco;
    private final LicencaVerificacaoService verificacaoService;
    private final TimelineLicencaRepositoryPort timeline;
    private final AuditEventPublisherPort auditoria;
    private final ObjectMapper mapper;
    private final Clock clock;

    @Autowired
    public LicencaSincronizacaoService(LicencaGestaoPort gestao, LicencaConsultaOficialPort cache,
            OrgaoReguladorPort orgaos, LpcoLookupApi lpco, LicencaVerificacaoService verificacaoService,
            TimelineLicencaRepositoryPort timeline, AuditEventPublisherPort auditoria, ObjectMapper mapper) {
        this(gestao, cache, orgaos, lpco, verificacaoService, timeline, auditoria, mapper, Clock.system(FUSO));
    }

    public LicencaSincronizacaoService(LicencaGestaoPort gestao, LicencaConsultaOficialPort cache,
            OrgaoReguladorPort orgaos, LpcoLookupApi lpco, LicencaVerificacaoService verificacaoService,
            TimelineLicencaRepositoryPort timeline, AuditEventPublisherPort auditoria, ObjectMapper mapper,
            Clock clock) {
        this.gestao = gestao;
        this.cache = cache;
        this.orgaos = orgaos;
        this.lpco = lpco;
        this.verificacaoService = verificacaoService;
        this.timeline = timeline;
        this.auditoria = auditoria;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional
    public Resumo sincronizar() {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        UUID user = OrganizationContextHolder.current().userId();
        Instant agora = clock.instant();
        LocalDate hoje = LocalDate.now(clock);
        int consultadas = 0;
        int atualizadas = 0;
        int semIntegracao = 0;
        int falhas = 0;
        boolean naoConfigurado = false;
        for (Linha l : gestao.listar(org)) {
            Orgao orgao = l.orgaoId() == null ? null : orgaos.porId(org, l.orgaoId()).orElse(null);
            if (orgao == null || orgao.integracao() == Integracao.NENHUMA) {
                semIntegracao++;
                continue;
            }
            String numero = l.numeroOficial() == null ? "" : l.numeroOficial().trim();
            if (numero.isEmpty()) {
                continue;
            }
            Optional<Consulta> guardada = cache.buscar(org, l.id()).filter(c -> numero.equals(chave(c)));
            String lido;
            String ambiente;
            Instant quando;
            if (guardada.isPresent() && agora.isBefore(guardada.get().queriedAt().plus(TTL))) {
                lido = statusDoPayload(guardada.get());
                ambiente = guardada.get().ambiente();
                quando = guardada.get().queriedAt();
            } else {
                try {
                    LookupResult r = lpco.lpco(org, user, null, numero);
                    lido = statusDe(parse(r.json()));
                    ambiente = r.environment();
                    quando = agora;
                    ObjectNode payload = mapper.createObjectNode();
                    payload.put("chave", numero);
                    payload.put("status", lido);
                    payload.put("ambiente", ambiente);
                    cache.gravar(org, l.id(), new Consulta(payload.toString(), orgao.sigla(), ambiente, agora));
                } catch (LookupException ex) {
                    if (CODIGO_NAO_CONFIGURADO.equals(ex.code())) {
                        naoConfigurado = true;
                    } else {
                        falhas++;
                    }
                    LOG.info("licenca.sync licenca={} falha codigo={}", l.id(), codigoEstavel(ex.code()));
                    continue;
                } catch (RuntimeException ex) {
                    falhas++;
                    LOG.warn("licenca.sync licenca={} falha inesperada tipo={}", l.id(), ex.getClass().getSimpleName());
                    continue;
                }
            }
            consultadas++;
            if (lido == null) {
                continue;
            }
            boolean mudou = !lido.equalsIgnoreCase(l.statusOficial() == null ? "" : l.statusOficial());
            if (mudou) {
                gestao.gravarStatusOficial(org, l.id(), lido, orgao.sigla(), ambiente, quando);
                atualizadas++;
                registrarDivergencia(org, user, l, orgao, lido, hoje);
                recalcular(org, user, l.id(), hoje);
            }
        }
        auditoria.publicar(org, user, "LICENCA_SYNC", "LICENCA", "consultadas=" + consultadas);
        return new Resumo(consultadas, atualizadas, semIntegracao, falhas, naoConfigurado);
    }

    private void registrarDivergencia(UUID org, UUID user, Linha l, Orgao orgao, String lido, LocalDate hoje) {
        StatusLicenca efetivo = motor.calcularStatusEfetivo(LicencaDados.status(l.status()), l.validade(), hoje);
        if (!motor.statusOficialCompativel(efetivo, lido)) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("statusOficial", lido);
            d.put("statusEfetivo", efetivo.name());
            timeline.registrar(org, l.id(), user, "Diverg\u00eancia de status oficial", orgao.sigla(), d);
        }
    }

    /** Reexecuta as verificacoes (STATUS_OFICIAL muda) e atualiza o score; o status persistido nao muda. */
    private void recalcular(UUID org, UUID user, UUID id, LocalDate hoje) {
        gestao.porId(org, id).ifPresent(atual -> {
            Resultado r = verificacaoService.executarEPersistir(org, user, LicencaDados.de(atual), hoje);
            gestao.gravarScore(org, id, r.score().valor(),
                    r.risco().valor() == null ? null : r.risco().valor().name(), clock.instant());
        });
    }

    private String statusDoPayload(Consulta c) {
        JsonNode n = parse(c.payload());
        JsonNode s = n == null ? null : n.get("status");
        return s == null || s.isNull() ? null : s.asText();
    }

    private String chave(Consulta c) {
        JsonNode n = parse(c.payload());
        JsonNode s = n == null ? null : n.get("chave");
        return s == null || s.isNull() ? null : s.asText();
    }

    /** Texto de situacao do orgao (limitado a 120 caracteres); nulo quando a resposta nao traz. */
    static String statusDe(JsonNode json) {
        if (json != null && json.isObject()) {
            for (String campo : CAMPOS_STATUS) {
                JsonNode n = json.get(campo);
                if (n != null && n.isTextual() && !n.asText().isBlank()) {
                    String t = n.asText().trim();
                    return t.length() > 120 ? t.substring(0, 120) : t;
                }
            }
        }
        return null;
    }

    private static String codigoEstavel(String code) {
        return code != null && code.matches("^[A-Z][A-Z0-9_]{1,39}$") ? code : "ERRO_REGULATORIO";
    }

    private JsonNode parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return mapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    /** Normaliza para comparacao: usado nos testes. */
    static String norm(String s) {
        return s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
    }
}
