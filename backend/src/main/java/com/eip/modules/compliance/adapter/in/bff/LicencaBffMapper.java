package com.eip.modules.compliance.adapter.in.bff;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.ExportacaoBloqueadaDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.IssueDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaDetalheDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaKpisDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaPaginaDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.LicencaResumoDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.MotivoBloqueioDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.OrigemDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.RestricaoDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.StatusOficialDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.TimelineEventoDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.ValidacaoExportacaoDTO;
import com.eip.modules.compliance.adapter.in.bff.dto.licenca.VerificacaoDTO;
import com.eip.modules.compliance.api.ExportacaoBloqueadaPort.ExportacaoBloqueada;
import com.eip.modules.compliance.application.LicencaApplicationService.Detalhe;
import com.eip.modules.compliance.application.LicencaApplicationService.ItemLicenca;
import com.eip.modules.compliance.application.LicencaApplicationService.Kpis;
import com.eip.modules.compliance.application.LicencaApplicationService.Pagina;
import com.eip.modules.compliance.domain.model.LicencaStatus;
import com.eip.modules.compliance.domain.model.LicencaTipo;
import com.eip.modules.compliance.domain.model.Risco;
import com.eip.modules.compliance.domain.model.RestricaoSeveridade;
import com.eip.modules.compliance.domain.model.RestricaoTipo;
import com.eip.modules.compliance.domain.motor.MotorCompliance.ResultadoValidacaoExportacao;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Linha;
import com.eip.modules.compliance.domain.port.out.LicencaVerificacaoPort.Registro;
import com.eip.modules.compliance.domain.port.out.RestricaoRegulatoriaPort.Restricao;
import com.eip.modules.compliance.domain.port.out.TimelineLicencaRepositoryPort.Evento;

/** Traducao dos resultados da aplicacao para os DTOs do contrato (docs/licencas-contract.md). */
public final class LicencaBffMapper {

    private LicencaBffMapper() {
    }

    public static LicencaPaginaDTO pagina(Pagina p) {
        return new LicencaPaginaDTO(p.itens().stream().map(LicencaBffMapper::resumo).toList(), p.page(), p.size(),
                p.total());
    }

    public static LicencaKpisDTO kpis(Kpis k) {
        var l = k.licencas();
        return new LicencaKpisDTO(l.ativas(), l.vencidas(), l.vencendo30Dias(), l.naoConformidades(),
                k.exportacoesBloqueadas(), l.scoreComplianceMedio().semDados() ? null : l.scoreComplianceMedio().valor());
    }

    public static LicencaResumoDTO resumo(ItemLicenca i) {
        Linha l = i.linha();
        return new LicencaResumoDTO(str(l.id()), l.numero(), l.numeroOficial(), tipo(l.tipo()), str(l.empresaId()),
                l.empresaNome(), str(l.productId()), l.produtoNome(), l.paisDestino(), l.paisNome(),
                str(l.orgaoId()), l.orgaoSigla(), LicencaStatus.valueOf(i.efetivo().name()), l.validade(),
                i.diasParaVencer(), i.score(), i.risco() == null ? null : Risco.valueOf(i.risco().name()),
                statusOficial(l), l.version());
    }

    public static LicencaDetalheDTO detalhe(Detalhe d) {
        ItemLicenca i = d.item();
        Linha l = i.linha();
        return new LicencaDetalheDTO(str(l.id()), l.numero(), l.numeroOficial(), tipo(l.tipo()),
                str(l.empresaId()), l.empresaNome(), str(l.productId()), l.produtoNome(), l.paisDestino(),
                l.paisNome(), str(l.orgaoId()), l.orgaoSigla(), LicencaStatus.valueOf(i.efetivo().name()),
                l.validade(), i.diasParaVencer(), i.score(),
                i.risco() == null ? null : Risco.valueOf(i.risco().name()), statusOficial(l), l.version(),
                l.emissao(), str(l.responsavelId()), l.responsavelNome(), str(l.exportId()), l.exportReferencia(),
                str(l.contratoId()), l.codigoProduto(), l.observacoes(), l.scoreCalculadoEm(),
                verificacoes(d.verificacoes()));
    }

    public static List<VerificacaoDTO> verificacoes(List<Registro> regs) {
        return regs.stream().map(r -> new VerificacaoDTO(r.tipo(), r.status(), r.aplicavel(), r.pontuacaoRisco(),
                r.origens().stream().map(o -> new OrigemDTO(o.kind(), o.id())).toList(), r.verificadoEm(),
                str(r.verificadoPor()), r.observacoes())).toList();
    }

    public static RestricaoDTO restricao(Restricao r) {
        return new RestricaoDTO(str(r.id()), r.paisCodigo(), r.paisNome(), str(r.productId()), r.produtoNome(),
                enumOuNulo(RestricaoTipo.class, r.tipo()), enumOuNulo(RestricaoSeveridade.class, r.severidade()),
                r.descricao(), r.inicio(), r.fim(), r.fonte(), r.fonteUrl());
    }

    /** Evento da timeline; {@code nomes} resolve o autor (id do usuario para nome), quando conhecido. */
    public static TimelineEventoDTO evento(Evento e, Map<UUID, String> nomes) {
        return new TimelineEventoDTO(e.evento(), e.ocorridoEm(),
                e.usuarioId() == null ? null : nomes.get(e.usuarioId()), e.origem(), e.detalhesJson());
    }

    public static ExportacaoBloqueadaDTO bloqueada(ExportacaoBloqueada b) {
        List<MotivoBloqueioDTO> motivos = new ArrayList<>();
        b.motivos().forEach(m -> motivos.add(new MotivoBloqueioDTO(m.regra(), m.descricao(), m.sourceKind(),
                m.sourceId())));
        return new ExportacaoBloqueadaDTO(str(b.exportId()), b.referencia(), motivos);
    }

    public static ValidacaoExportacaoDTO validacao(ResultadoValidacaoExportacao r) {
        return new ValidacaoExportacaoDTO(r.score().semDados() ? null : r.score().valor(), r.canProceed(),
                r.issues().stream().map(i -> new IssueDTO(i.tipo(), i.descricao(), i.sourceKind(), i.sourceId()))
                        .toList());
    }

    private static StatusOficialDTO statusOficial(Linha l) {
        if (l.statusOficial() == null || l.statusOficial().isBlank()) {
            return null;
        }
        return new StatusOficialDTO(l.statusOficial(), l.statusOficialFonte(), l.statusOficialAmbiente(),
                l.statusOficialConsultadoEm());
    }

    private static LicencaTipo tipo(String t) {
        return enumOuNulo(LicencaTipo.class, t);
    }

    static <E extends Enum<E>> E enumOuNulo(Class<E> tipo, String v) {
        if (v == null) {
            return null;
        }
        try {
            return Enum.valueOf(tipo, v);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static String str(UUID id) {
        return id == null ? null : id.toString();
    }

    /** Auxiliar para controllers: mapeia lista. */
    static <T, R> List<R> lista(List<T> itens, Function<T, R> f) {
        return itens.stream().map(f).toList();
    }
}
