package com.eip.modules.compliance.application;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.motor.MotorCompliance;
import com.eip.modules.compliance.domain.motor.MotorCompliance.ClassificacaoBloqueio;
import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaExportacao;
import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.ExigenciaPais;
import com.eip.modules.compliance.domain.motor.MotorCompliance.RestricaoRegulatoria;
import com.eip.modules.compliance.domain.motor.MotorCompliance.ResultadoValidacaoExportacao;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Linha;
import com.eip.modules.compliance.domain.port.out.LicencaVerificacaoPort;
import com.eip.modules.customs.api.CertificadosVigentesPort;
import com.eip.modules.customs.api.CertificadosVigentesPort.Cobertura;
import com.eip.modules.compliance.api.ExportacaoLeituraPort;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Exportacao;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Item;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Validar Exportacao e classificacao de bloqueio (Formulas F8 e F12). Carrega as entradas (licencas vinculadas,
 * exigencias do pais e do NCM com certificados vigentes, restricoes) e delega ao Motor_Compliance. Somente leitura:
 * nunca escreve em orgao regulador nem na exportacao. {@link #carregar} e a unica montagem de
 * {@link EntradaExportacao}, usada tambem pelo KPI Exportacoes Bloqueadas.
 */
@Service
public class ValidacaoExportacaoService {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final MotorCompliance motor = new MotorCompliance();
    private final ExportacaoLeituraPort exportacoes;
    private final LicencaGestaoPort gestao;
    private final LicencaVerificacaoPort verificacoes;
    private final LicencaVerificacaoService verificacaoService;
    private final CertificadosVigentesPort certificados;
    private final AuditEventPublisherPort auditoria;
    private final Clock clock;

    @Autowired
    public ValidacaoExportacaoService(ExportacaoLeituraPort exportacoes, LicencaGestaoPort gestao,
            LicencaVerificacaoPort verificacoes, LicencaVerificacaoService verificacaoService,
            CertificadosVigentesPort certificados, AuditEventPublisherPort auditoria) {
        this(exportacoes, gestao, verificacoes, verificacaoService, certificados, auditoria, Clock.system(FUSO));
    }

    public ValidacaoExportacaoService(ExportacaoLeituraPort exportacoes, LicencaGestaoPort gestao,
            LicencaVerificacaoPort verificacoes, LicencaVerificacaoService verificacaoService,
            CertificadosVigentesPort certificados, AuditEventPublisherPort auditoria, Clock clock) {
        this.exportacoes = exportacoes;
        this.gestao = gestao;
        this.verificacoes = verificacoes;
        this.verificacaoService = verificacaoService;
        this.certificados = certificados;
        this.auditoria = auditoria;
        this.clock = clock;
    }

    /** Valida a exportacao do Tenant atual; 404 quando e de outro Tenant ou nao existe. */
    @Transactional
    public ResultadoValidacaoExportacao validar(UUID exportId) {
        UUID org = OrganizationContextHolder.current().organizationId().value();
        UUID usuario = OrganizationContextHolder.current().userId();
        Exportacao e = exportacoes.porId(org, exportId).orElseThrow(
                () -> ComplianceException.notFound("NOT_FOUND", "Exporta\u00e7\u00e3o n\u00e3o encontrada: " + exportId));
        LocalDate hoje = LocalDate.now(clock);
        ResultadoValidacaoExportacao r = motor.validarExportacao(carregar(org, e, hoje), hoje);
        auditoria.publicar(org, usuario, "EXPORT_VALIDATION", "EXPORT", exportId.toString());
        return r;
    }

    /** Classificacao de bloqueio (F12) de uma exportacao ja carregada. */
    @Transactional(readOnly = true)
    public ClassificacaoBloqueio classificar(UUID org, Exportacao e, LocalDate hoje) {
        return motor.classificarBloqueio(carregar(org, e, hoje), hoje);
    }

    /** Monta a entrada do motor para a exportacao (licencas vinculadas, exigencias e restricoes). */
    @Transactional(readOnly = true)
    public EntradaExportacao carregar(UUID org, Exportacao e, LocalDate hoje) {
        List<Linha> vinculadas = gestao.porExportacao(org, e.id());
        List<EntradaLicenca> licencas = new ArrayList<>();
        for (Linha l : vinculadas) {
            licencas.add(verificacaoService.calcular(org, LicencaDados.de(l), hoje).entrada());
        }
        String pais = paisIso(e, vinculadas);
        List<Item> itens = e.itens() == null ? List.of() : e.itens();
        Map<String, ExigenciaPais> exigencias = new LinkedHashMap<>();
        Map<String, RestricaoRegulatoria> restricoes = new LinkedHashMap<>();
        if (pais != null) {
            Set<String> ncms = new LinkedHashSet<>();
            for (Item i : itens) {
                ncms.add(i.ncm() == null ? "" : i.ncm());
            }
            if (ncms.isEmpty()) {
                ncms.add("");
            }
            for (String ncm : ncms) {
                List<Cobertura> cob = certificados.cobertura(org, e.id(), pais, ncm.isEmpty() ? null : ncm, hoje);
                for (ExigenciaPais x : ExigenciasPais.paraMotor(cob)) {
                    exigencias.putIfAbsent(x.id(), x);
                }
            }
            Set<UUID> produtos = new LinkedHashSet<>();
            for (Item i : itens) {
                produtos.add(i.produtoId());
            }
            if (produtos.isEmpty()) {
                produtos.add(null);
            }
            for (UUID p : produtos) {
                for (RestricaoRegulatoria r : verificacoes.restricoesPara(org, pais, p)) {
                    restricoes.putIfAbsent(r.id(), r);
                }
            }
        }
        return new EntradaExportacao(e.id().toString(), licencas, List.copyOf(exigencias.values()),
                List.copyOf(restricoes.values()), null);
    }

    /** Pais ISO2 de destino: o da exportacao se tiver dois caracteres; senao o da primeira licenca vinculada. */
    static String paisIso(Exportacao e, List<Linha> vinculadas) {
        String p = e.paisDestino() == null ? "" : e.paisDestino().trim();
        if (p.length() == 2) {
            return p.toUpperCase(Locale.ROOT);
        }
        for (Linha l : vinculadas) {
            if (l.paisDestino() != null && l.paisDestino().trim().length() == 2) {
                return l.paisDestino().trim().toUpperCase(Locale.ROOT);
            }
        }
        return null;
    }
}
