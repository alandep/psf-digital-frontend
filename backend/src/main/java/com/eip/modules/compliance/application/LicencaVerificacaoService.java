package com.eip.modules.compliance.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.compliance.domain.model.VerificacaoTipo;
import com.eip.modules.compliance.domain.motor.MotorCompliance;
import com.eip.modules.compliance.domain.motor.MotorCompliance.EntradaLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Indicador;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Risco;
import com.eip.modules.compliance.domain.motor.MotorCompliance.RestricaoRegulatoria;
import com.eip.modules.compliance.domain.motor.MotorCompliance.StatusLicenca;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao;
import com.eip.modules.compliance.domain.port.out.LicencaVerificacaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaVerificacaoPort.Registro;
import com.eip.modules.compliance.domain.port.out.TimelineLicencaRepositoryPort;
import com.eip.modules.customs.api.CertificadosVigentesPort;
import com.eip.modules.customs.api.CertificadosVigentesPort.Cobertura;
import com.eip.modules.compliance.api.ExportacaoLeituraPort;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Exportacao;
import com.eip.modules.compliance.api.ExportacaoLeituraPort.Item;
import com.eip.modules.reference.api.OrgaoReguladorPort;
import com.eip.modules.reference.api.OrgaoReguladorPort.Integracao;

/**
 * Executa as seis verificacoes de uma licenca (Formula F8): carrega as entradas (documentos anexados,
 * certificados vigentes pela porta {@code customs.api}, restricoes regulatorias, status oficial e
 * integracao do orgao), roda o Motor_Compliance (puro) e persiste o resultado em
 * {@code licenca_verificacao}. Cada verificacao que mudou de status em relacao a ultima gravada gera um
 * evento na Timeline_Licenca (Formula F10). A data de consulta e sempre um parametro.
 */
@Service
public class LicencaVerificacaoService {

    private final MotorCompliance motor = new MotorCompliance();
    private final LicencaVerificacaoPort verificacoes;
    private final TimelineLicencaRepositoryPort timeline;
    private final CertificadosVigentesPort certificados;
    private final ExportacaoLeituraPort exportacoes;
    private final OrgaoReguladorPort orgaos;

    public LicencaVerificacaoService(LicencaVerificacaoPort verificacoes, TimelineLicencaRepositoryPort timeline,
            CertificadosVigentesPort certificados, ExportacaoLeituraPort exportacoes, OrgaoReguladorPort orgaos) {
        this.verificacoes = verificacoes;
        this.timeline = timeline;
        this.certificados = certificados;
        this.exportacoes = exportacoes;
        this.orgaos = orgaos;
    }

    /** Dados persistidos da licenca necessarios as verificacoes. */
    public record DadosLicenca(UUID id, StatusLicenca statusPersistido, LocalDate emissao, LocalDate validade,
            UUID empresaId, UUID productId, String paisDestino, UUID orgaoReguladorId, UUID exportId,
            String statusOficial) {
    }

    /** Entradas carregadas, o motor ja executado e o que foi calculado. */
    public record Resultado(EntradaLicenca entrada, List<Cobertura> coberturas, List<Verificacao> verificacoes,
            Indicador<Integer> score, Indicador<Risco> risco, StatusLicenca statusEfetivo, String hashEntrada) {
    }

    /** Carrega as entradas e roda o motor, sem persistir (leituras e comparacao de hash). */
    @Transactional(readOnly = true)
    public Resultado calcular(UUID org, DadosLicenca d, LocalDate hoje) {
        int documentos = verificacoes.contarDocumentos(org, d.id());
        String ncm = null;
        if (d.exportId() != null) {
            ncm = exportacoes.porId(org, d.exportId()).map(e -> ncmDoProduto(e, d.productId())).orElse(null);
        }
        List<Cobertura> coberturas = d.paisDestino() == null || d.paisDestino().isBlank()
                ? List.of() : certificados.cobertura(org, d.exportId(), d.paisDestino(), ncm, hoje);
        List<RestricaoRegulatoria> restricoes = verificacoes.restricoesPara(org, d.paisDestino(), d.productId());
        boolean integrado = d.orgaoReguladorId() != null && orgaos.porId(org, d.orgaoReguladorId())
                .map(o -> o.integracao() != Integracao.NENHUMA).orElse(false);
        EntradaLicenca entrada = new EntradaLicenca(d.id().toString(), d.statusPersistido(), d.emissao(),
                d.validade(), texto(d.empresaId()), texto(d.productId()), d.paisDestino(),
                texto(d.orgaoReguladorId()), documentos, ExigenciasPais.paraMotor(coberturas), restricoes,
                integrado, d.statusOficial());
        List<Verificacao> vs = motor.executarVerificacoes(entrada, hoje);
        StatusLicenca efetivo = motor.calcularStatusEfetivo(d.statusPersistido(), d.validade(), hoje);
        Indicador<Integer> score = motor.calcularScore(vs);
        Indicador<Risco> risco = motor.derivarRisco(efetivo, score.valor());
        return new Resultado(entrada, coberturas, vs, score, risco, efetivo, hashEntrada(entrada, hoje));
    }

    /**
     * Calcula, grava uma linha por verificacao em {@code licenca_verificacao} e registra na Timeline_Licenca
     * cada verificacao cujo status mudou em relacao a ultima gravada (status anterior e novo).
     */
    @Transactional
    public Resultado executarEPersistir(UUID org, UUID usuarioId, DadosLicenca d, LocalDate hoje) {
        Resultado r = calcular(org, d, hoje);
        Map<VerificacaoTipo, Registro> anteriores = verificacoes.ultimasPorTipo(org, d.id());
        verificacoes.inserir(org, d.id(), usuarioId, r.verificacoes(), Instant.now());
        for (Verificacao v : r.verificacoes()) {
            Registro anterior = anteriores.get(VerificacaoTipo.valueOf(v.tipo().name()));
            if (anterior != null && !anterior.status().name().equals(v.status().name())) {
                Map<String, Object> detalhes = new LinkedHashMap<>();
                detalhes.put("tipo", v.tipo().name());
                detalhes.put("statusAnterior", anterior.status().name());
                detalhes.put("statusNovo", v.status().name());
                timeline.registrar(org, d.id(), usuarioId, "Verificação " + v.tipo().name() + " alterada",
                        TimelineLicencaRepositoryPort.ORIGEM_EIP, detalhes);
            }
        }
        return r;
    }

    /**
     * Hash das entradas das verificacoes e da data de consulta (Formula F10): se igual ao ultimo calculado,
     * o recalculo e desnecessario.
     */
    public static String hashEntrada(EntradaLicenca entrada, LocalDate hoje) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256")
                    .digest((entrada + "|" + hoje).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String ncmDoProduto(Exportacao e, UUID productId) {
        if (e.itens() == null) {
            return null;
        }
        for (Item i : e.itens()) {
            if (productId != null && productId.equals(i.produtoId()) && i.ncm() != null) {
                return i.ncm();
            }
        }
        return null;
    }

    private static String texto(UUID id) {
        return id == null ? null : id.toString();
    }
}
