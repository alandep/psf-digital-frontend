package com.eip.modules.compliance.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionOperations;

import com.eip.modules.compliance.domain.model.ComplianceException;
import com.eip.modules.compliance.domain.model.ComplianceException.FieldIssue;
import com.eip.modules.compliance.domain.model.PlanoAcaoPrioridade;
import com.eip.modules.compliance.domain.model.PlanoAcaoStatus;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.TipoOpcao;
import com.eip.modules.compliance.domain.port.out.LicencaPlanoAcaoPort;
import com.eip.modules.compliance.domain.port.out.LicencaPlanoAcaoPort.Evidencia;
import com.eip.modules.compliance.domain.port.out.LicencaPlanoAcaoPort.Gravacao;
import com.eip.modules.compliance.domain.port.out.LicencaPlanoAcaoPort.Plano;
import com.eip.modules.compliance.domain.port.out.TimelineLicencaRepositoryPort;
import com.eip.modules.document.api.StoragePort;
import com.eip.platform.tenant.OrganizationContextHolder;

import lombok.RequiredArgsConstructor;

/**
 * Aba Planos de Acao (requisitos 12.7 e 12.9): criar, editar e concluir planos com responsavel e prazo; evidencias
 * no Servico_Armazenamento. Toda mudanca de plano entra na Timeline_Licenca. O upload (chamada externa) fica fora
 * da transacao de banco.
 */
@Service
@RequiredArgsConstructor
public class PlanoAcaoService {

    private final LicencaPlanoAcaoPort planos;
    private final LicencaGestaoPort gestao;
    private final TimelineLicencaRepositoryPort timeline;
    private final StoragePort storage;
    private final TransactionOperations tx;

    /** Corpo de criacao e edicao; {@code version} so na edicao. */
    public record Entrada(String titulo, String descricao, UUID responsavelId, LocalDate prazo, String prioridade,
            String status, Long version) {
    }

    @Transactional(readOnly = true)
    public List<Plano> listar(UUID licencaId) {
        UUID org = org();
        exigirLicenca(org, licencaId);
        return planos.listar(org, licencaId);
    }

    @Transactional
    public Plano criar(UUID licencaId, Entrada in) {
        UUID org = org();
        UUID usuario = usuario();
        exigirLicenca(org, licencaId);
        Gravacao g = validar(org, in, PlanoAcaoStatus.ABERTO);
        UUID id = UUID.randomUUID();
        planos.inserir(org, licencaId, id, g, usuario);
        timeline.registrar(org, licencaId, usuario, "Plano de a\u00e7\u00e3o criado",
                TimelineLicencaRepositoryPort.ORIGEM_EIP, detalhes(id, g));
        return planos.porId(org, licencaId, id).orElseThrow();
    }

    @Transactional
    public Plano atualizar(UUID licencaId, UUID planoId, Entrada in) {
        UUID org = org();
        UUID usuario = usuario();
        exigirLicenca(org, licencaId);
        Plano atual = planos.porId(org, licencaId, planoId).orElseThrow(() -> naoEncontrado(planoId));
        if (in.version() == null) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "version", "Campo obrigat\u00f3rio");
        }
        Gravacao g = validar(org, in, PlanoAcaoStatus.valueOf(atual.status()));
        if (!planos.atualizar(org, licencaId, planoId, g, in.version())) {
            throw ComplianceException.conflict("CONCURRENT_MODIFICATION",
                    "O plano foi alterado por outro usu\u00e1rio. Recarregue e tente novamente.");
        }
        boolean concluiu = PlanoAcaoStatus.CONCLUIDO.name().equals(g.status())
                && !PlanoAcaoStatus.CONCLUIDO.name().equals(atual.status());
        timeline.registrar(org, licencaId, usuario,
                concluiu ? "Plano de a\u00e7\u00e3o conclu\u00eddo" : "Plano de a\u00e7\u00e3o alterado",
                TimelineLicencaRepositoryPort.ORIGEM_EIP, detalhes(planoId, g));
        return planos.porId(org, licencaId, planoId).orElseThrow();
    }

    /** Anexa uma evidencia (PDF, PNG ou JPEG de ate 15 MB) ao plano. */
    public Evidencia anexarEvidencia(UUID licencaId, UUID planoId, String nomeArquivo, byte[] bytes) {
        UUID org = org();
        UUID usuario = usuario();
        String mime = LicencaArquivoValidator.validar(bytes);
        tx.executeWithoutResult(s -> ler(org, licencaId, planoId));
        UUID id = UUID.randomUUID();
        String nome = LicencaArquivoValidator.nomeSeguro(nomeArquivo);
        String key = storage.buildKey(org, id, nome);
        storage.upload(key, bytes, mime);
        Evidencia e = new Evidencia(id, planoId, key, nome, mime, bytes.length, usuario, Instant.now());
        tx.executeWithoutResult(s -> {
            planos.inserirEvidencia(org, e);
            timeline.registrar(org, licencaId, usuario, "Evid\u00eancia anexada ao plano de a\u00e7\u00e3o",
                    TimelineLicencaRepositoryPort.ORIGEM_EIP, Map.of("planoId", planoId.toString(),
                            "arquivo", e.nome()));
        });
        return e;
    }

    @Transactional(readOnly = true)
    public List<Evidencia> evidencias(UUID licencaId, UUID planoId) {
        UUID org = org();
        ler(org, licencaId, planoId);
        return planos.evidencias(org, planoId);
    }

    private Plano ler(UUID org, UUID licencaId, UUID planoId) {
        exigirLicenca(org, licencaId);
        return planos.porId(org, licencaId, planoId).orElseThrow(() -> naoEncontrado(planoId));
    }

    private Gravacao validar(UUID org, Entrada in, PlanoAcaoStatus padrao) {
        List<FieldIssue> erros = new ArrayList<>();
        if (in.titulo() == null || in.titulo().isBlank()) {
            erros.add(new FieldIssue("title", "Campo obrigat\u00f3rio"));
        }
        if (in.responsavelId() == null) {
            erros.add(new FieldIssue("responsibleId", "Campo obrigat\u00f3rio"));
        } else if (!gestao.existe(org, TipoOpcao.RESPONSAVEL, in.responsavelId())) {
            erros.add(new FieldIssue("responsibleId", "Registro n\u00e3o encontrado"));
        }
        if (in.prazo() == null) {
            erros.add(new FieldIssue("dueDate", "Campo obrigat\u00f3rio"));
        }
        PlanoAcaoPrioridade prio = PlanoAcaoPrioridade.MEDIA;
        if (in.prioridade() != null && !in.prioridade().isBlank()) {
            try {
                prio = PlanoAcaoPrioridade.valueOf(in.prioridade());
            } catch (IllegalArgumentException e) {
                erros.add(new FieldIssue("priority", "Prioridade inv\u00e1lida"));
            }
        }
        PlanoAcaoStatus st = padrao;
        if (in.status() != null && !in.status().isBlank()) {
            try {
                st = PlanoAcaoStatus.valueOf(in.status());
            } catch (IllegalArgumentException e) {
                erros.add(new FieldIssue("status", "Status inv\u00e1lido"));
            }
        }
        if (!erros.isEmpty()) {
            throw ComplianceException.unprocessable("VALIDATION_ERROR", "Dados inv\u00e1lidos.", erros);
        }
        return new Gravacao(in.titulo().trim(), in.descricao(), in.responsavelId(), in.prazo(), prio.name(),
                st.name());
    }

    private static Map<String, Object> detalhes(UUID planoId, Gravacao g) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("planoId", planoId.toString());
        m.put("titulo", g.titulo());
        m.put("status", g.status());
        m.put("prazo", g.prazo().toString());
        return m;
    }

    private void exigirLicenca(UUID org, UUID id) {
        gestao.porId(org, id).orElseThrow(
                () -> ComplianceException.notFound("NOT_FOUND", "Licen\u00e7a n\u00e3o encontrada: " + id));
    }

    private static ComplianceException naoEncontrado(UUID id) {
        return ComplianceException.notFound("NOT_FOUND", "Plano de a\u00e7\u00e3o n\u00e3o encontrado: " + id);
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
