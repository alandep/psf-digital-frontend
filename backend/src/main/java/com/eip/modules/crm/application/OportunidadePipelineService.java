package com.eip.modules.crm.application;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Campo;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Tipo;
import com.eip.modules.crm.domain.port.out.OportunidadePipelinePort;
import com.eip.modules.crm.domain.port.out.OportunidadePipelinePort.Gravacao;
import com.eip.modules.crm.domain.port.out.OportunidadePipelinePort.Linha;
import com.eip.modules.crm.domain.port.out.OportunidadePipelinePort.Opcao;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import com.eip.platform.web.RespostaPreenchimentoIa;
import com.eip.platform.web.RespostaPreenchimentoIa.Sugestao;

/**
 * Pipeline comercial (docs/contatos-oportunidades-contract.md). Valores so de dados gravados; previsao ponderada =
 * soma de valor x probabilidade das oportunidades abertas. GANHA fixa 100%, PERDIDA fixa 0% e exige motivo.
 */
@Service
public class OportunidadePipelineService {

    public static final List<String> ESTAGIOS = List.of("PROSPECCAO", "QUALIFICACAO", "PROPOSTA", "NEGOCIACAO", "GANHA",
            "PERDIDA");
    static final Map<String, Integer> PROBABILIDADE_PADRAO = Map.of("PROSPECCAO", 10, "QUALIFICACAO", 25, "PROPOSTA", 50,
            "NEGOCIACAO", 75, "GANHA", 100, "PERDIDA", 0);
    private static final List<String> MOEDAS = List.of("USD", "EUR", "BRL", "CNY", "GBP", "JPY");
    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");

    private final OportunidadePipelinePort port;
    private final PreencherFormularioUseCase preencher;
    private final Clock clock;

    @Autowired
    public OportunidadePipelineService(OportunidadePipelinePort port, PreencherFormularioUseCase preencher) {
        this(port, preencher, Clock.system(FUSO));
    }

    OportunidadePipelineService(OportunidadePipelinePort port, PreencherFormularioUseCase preencher, Clock clock) {
        this.port = port;
        this.preencher = preencher;
        this.clock = clock;
    }

    public record Filtro(String q, String estagio, UUID responsavelId, UUID clienteId) {
    }

    public record Entrada(String titulo, UUID clienteId, BigDecimal valor, String moeda, Integer probabilidade,
            String estagio, LocalDate fechamentoPrevisto, UUID responsavelId, UUID produtoId, String descricao,
            String motivoPerda, Long version) {
    }

    public record Etapa(String estagio, long quantidade, BigDecimal valorUsd) {
    }

    /** {@code atrasadas}: abertas com previsao de fechamento vencida. {@code taxaConversao}: ganhas/(ganhas+perdidas). */
    public record Resumo(long total, BigDecimal pipelineAbertoUsd, BigDecimal previsaoPonderadaUsd, BigDecimal ganhoUsd,
            Integer taxaConversao, long atrasadas, List<Etapa> etapas, long semUsd) {
    }

    @Transactional(readOnly = true)
    public List<Linha> listar(Filtro f) {
        String q = Campos.norm(f == null ? null : f.q());
        return port.listar(org()).stream()
                .filter(o -> f == null || Campos.vazio(f.estagio()) || f.estagio().equals(o.estagio()))
                .filter(o -> f == null || f.responsavelId() == null || f.responsavelId().equals(o.responsavelId()))
                .filter(o -> f == null || f.clienteId() == null || f.clienteId().equals(o.clienteId()))
                .filter(o -> q.isEmpty() || Campos.norm(o.titulo()).contains(q) || Campos.norm(o.clienteNome()).contains(q)
                        || Campos.norm(o.responsavelNome()).contains(q) || Campos.norm(o.produtoNome()).contains(q))
                .toList();
    }

    /** Resumo por estagio sobre a lista filtrada. So USD entra nas somas; outras moedas sao contadas em {@code semUsd}. */
    @Transactional(readOnly = true)
    public Resumo resumo(Filtro f) {
        List<Linha> l = listar(f);
        LocalDate hoje = LocalDate.now(clock);
        Map<String, long[]> qtd = new LinkedHashMap<>();
        Map<String, BigDecimal> val = new LinkedHashMap<>();
        ESTAGIOS.forEach(e -> {
            qtd.put(e, new long[1]);
            val.put(e, BigDecimal.ZERO);
        });
        BigDecimal aberto = BigDecimal.ZERO;
        BigDecimal ponderado = BigDecimal.ZERO;
        long ganhas = 0;
        long perdidas = 0;
        long atrasadas = 0;
        long semUsd = 0;
        for (Linha o : l) {
            qtd.computeIfAbsent(o.estagio(), k -> new long[1])[0]++;
            boolean aberta = !"GANHA".equals(o.estagio()) && !"PERDIDA".equals(o.estagio());
            ganhas += "GANHA".equals(o.estagio()) ? 1 : 0;
            perdidas += "PERDIDA".equals(o.estagio()) ? 1 : 0;
            if (aberta && o.fechamentoPrevisto() != null && o.fechamentoPrevisto().isBefore(hoje)) {
                atrasadas++;
            }
            if (o.valor() == null) {
                continue;
            }
            if (!"USD".equals(o.moeda())) {
                semUsd++;
                continue;
            }
            val.merge(o.estagio(), o.valor(), BigDecimal::add);
            if (aberta) {
                aberto = aberto.add(o.valor());
                int p = o.probabilidade() == null ? PROBABILIDADE_PADRAO.getOrDefault(o.estagio(), 0) : o.probabilidade();
                ponderado = ponderado.add(o.valor().multiply(BigDecimal.valueOf(p)).divide(BigDecimal.valueOf(100)));
            }
        }
        List<Etapa> etapas = new ArrayList<>();
        qtd.forEach((e, n) -> etapas.add(new Etapa(e, n[0], val.getOrDefault(e, BigDecimal.ZERO))));
        Integer conv = ganhas + perdidas == 0 ? null : Math.round(100f * ganhas / (ganhas + perdidas));
        return new Resumo(l.size(), aberto, ponderado.setScale(2, java.math.RoundingMode.HALF_UP),
                val.getOrDefault("GANHA", BigDecimal.ZERO), conv, atrasadas, etapas, semUsd);
    }

    @Transactional(readOnly = true)
    public Map<String, List<Opcao>> opcoes() {
        UUID org = org();
        return Map.of("clientes", port.clientes(org), "responsaveis", port.usuarios(org), "produtos", port.produtos(org));
    }

    @Transactional
    public Linha criar(Entrada in) {
        UUID id = UUID.randomUUID();
        port.inserir(org(), id, validar(in), usuario());
        return exigir(id);
    }

    @Transactional
    public Linha atualizar(UUID id, Entrada in) {
        exigir(id);
        if (in == null || in.version() == null) {
            throw new CamposInvalidosException(Map.of("version", "Campo obrigat\u00f3rio"));
        }
        if (!port.atualizar(org(), id, validar(in), in.version())) {
            throw new ConcurrentModificationConflictException("Oportunidade alterada por outro usu\u00e1rio. Recarregue.");
        }
        return exigir(id);
    }

    /** Muda so o estagio (arrastar no pipeline / menu da linha), mantendo os demais campos. */
    @Transactional
    public Linha mover(UUID id, String estagio, String motivoPerda, Long version) {
        Linha o = exigir(id);
        Integer prob = "GANHA".equals(estagio) || "PERDIDA".equals(estagio) || o.probabilidade() == null
                ? PROBABILIDADE_PADRAO.get(estagio) : o.probabilidade();
        return atualizar(id, new Entrada(o.titulo(), o.clienteId(), o.valor(), o.moeda(), prob, estagio,
                o.fechamentoPrevisto(), o.responsavelId(), o.produtoId(), o.descricao(),
                "PERDIDA".equals(estagio) ? motivoPerda : null, version == null ? o.version() : version));
    }

    @Transactional
    public void remover(UUID id) {
        if (!port.remover(org(), id)) {
            throw new ResourceNotFoundException("OPPORTUNITY_NOT_FOUND", "Oportunidade n\u00e3o encontrada");
        }
    }

    private Gravacao validar(Entrada in) {
        if (in == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "Corpo ausente");
        }
        UUID org = org();
        Map<String, String> erros = new LinkedHashMap<>();
        String titulo = Campos.texto(in.titulo(), 200);
        if (titulo == null || titulo.length() < 3) {
            erros.put("titulo", "Informe o t\u00edtulo (m\u00ednimo 3 caracteres)");
        }
        if (in.clienteId() == null || !port.clienteExiste(org, in.clienteId())) {
            erros.put("clienteId", "Selecione o cliente");
        }
        if (in.valor() == null || in.valor().signum() <= 0) {
            erros.put("valor", "Informe um valor maior que zero");
        } else if (in.valor().compareTo(new BigDecimal("999999999999")) > 0) {
            erros.put("valor", "Valor acima do limite");
        }
        String moeda = Campos.vazio(in.moeda()) ? "USD" : in.moeda();
        if (!MOEDAS.contains(moeda)) {
            erros.put("moeda", "Moeda inv\u00e1lida");
        }
        String estagio = Campos.vazio(in.estagio()) ? "PROSPECCAO" : in.estagio();
        if (!ESTAGIOS.contains(estagio)) {
            erros.put("estagio", "Est\u00e1gio inv\u00e1lido");
        }
        int prob = in.probabilidade() == null ? PROBABILIDADE_PADRAO.getOrDefault(estagio, 10) : in.probabilidade();
        if ("GANHA".equals(estagio)) {
            prob = 100;
        } else if ("PERDIDA".equals(estagio)) {
            prob = 0;
        } else if (prob < 0 || prob > 100) {
            erros.put("probabilidade", "Use 0 a 100");
        }
        String motivo = Campos.texto(in.motivoPerda(), 500);
        if ("PERDIDA".equals(estagio) && motivo == null) {
            erros.put("motivoPerda", "Informe o motivo da perda");
        }
        boolean aberta = !"GANHA".equals(estagio) && !"PERDIDA".equals(estagio);
        if (aberta && in.fechamentoPrevisto() != null && in.fechamentoPrevisto().isBefore(LocalDate.now(clock).minusYears(1))) {
            erros.put("fechamentoPrevisto", "Data muito antiga para uma oportunidade aberta");
        }
        if (in.responsavelId() != null && !port.usuarioDoTenant(org, in.responsavelId())) {
            erros.put("responsavelId", "Respons\u00e1vel n\u00e3o pertence \u00e0 empresa");
        }
        if (in.produtoId() != null && !port.produtoExiste(org, in.produtoId())) {
            erros.put("produtoId", "Produto n\u00e3o encontrado");
        }
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        return new Gravacao(titulo, in.clienteId(), in.valor(), moeda, prob, estagio, in.fechamentoPrevisto(),
                in.responsavelId() == null ? usuario() : in.responsavelId(), in.produtoId(),
                Campos.texto(in.descricao(), 2000), "PERDIDA".equals(estagio) ? motivo : null);
    }

    /** Console de IA: "Cargill quer 50 mil t de soja para marco, US$ 21 mi, negociacao, 70%". */
    @Transactional(readOnly = true)
    public RespostaPreenchimentoIa preencherPorTexto(String texto) {
        UUID org = org();
        List<Opcao> clientes = port.clientes(org);
        List<Opcao> produtos = port.produtos(org);
        List<Opcao> usuarios = port.usuarios(org);
        var r = preencher.preencher(new PreencherFormularioUseCase.Pedido("Nova Oportunidade comercial de exporta\u00e7\u00e3o",
                List.of(Campo.de("titulo", "T\u00edtulo curto da oportunidade", Tipo.TEXTO),
                        new Campo("cliente", "Cliente importador", Tipo.OPCAO, nomes(clientes)),
                        Campo.de("valor", "Valor estimado total", Tipo.NUMERO),
                        new Campo("moeda", "Moeda", Tipo.OPCAO, MOEDAS),
                        Campo.de("probabilidade", "Probabilidade de fechamento", Tipo.PERCENTUAL),
                        new Campo("estagio", "Est\u00e1gio", Tipo.OPCAO, ESTAGIOS),
                        Campo.de("fechamentoPrevisto", "Previs\u00e3o de fechamento", Tipo.DATA),
                        new Campo("produto", "Produto", Tipo.OPCAO, nomes(produtos)),
                        new Campo("responsavel", "Respons\u00e1vel interno", Tipo.OPCAO, nomes(usuarios)),
                        Campo.de("descricao", "Descri\u00e7\u00e3o / volumes / condi\u00e7\u00f5es", Tipo.TEXTO)), texto));
        List<Sugestao> s = new ArrayList<>();
        List<String> avisos = new ArrayList<>(r.avisos());
        r.valores().forEach((k, v) -> {
            switch (k) {
                case "cliente" -> s.add(new Sugestao("clienteId", v, id(clientes, v), null));
                case "produto" -> s.add(new Sugestao("produtoId", v, id(produtos, v), null));
                case "responsavel" -> s.add(new Sugestao("responsavelId", v, id(usuarios, v), null));
                default -> s.add(new Sugestao(k, v, v, null));
            }
        });
        if (s.stream().noneMatch(x -> x.field().equals("clienteId"))) {
            avisos.add("Cliente n\u00e3o identificado no texto: selecione no combo.");
        }
        return new RespostaPreenchimentoIa("CONCLUIDO", Math.min(100, s.size() * 100 / 7), true, avisos, s);
    }

    private static List<String> nomes(List<Opcao> l) {
        return l.stream().map(Opcao::nome).filter(n -> n != null && !n.isBlank()).distinct().toList();
    }

    private static String id(List<Opcao> l, String nome) {
        return l.stream().filter(o -> nome.equals(o.nome())).map(o -> o.id().toString()).findFirst().orElse(null);
    }

    private Linha exigir(UUID id) {
        return port.porId(org(), id).orElseThrow(() -> new ResourceNotFoundException("OPPORTUNITY_NOT_FOUND",
                "Oportunidade n\u00e3o encontrada"));
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
