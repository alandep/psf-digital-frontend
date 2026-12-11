package com.eip.modules.bi.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.bi.domain.model.Metrica;
import com.eip.modules.bi.domain.model.MetricaInvalidaException;
import com.eip.modules.bi.domain.model.TipoWidgetBi;
import com.eip.modules.bi.domain.model.WidgetDado;
import com.eip.modules.bi.domain.port.in.ConsultarMetricasUseCase;
import com.eip.modules.bi.domain.port.out.MeusDashboardsPort;
import com.eip.modules.bi.domain.port.out.MeusDashboardsPort.DashboardLinha;
import com.eip.modules.bi.domain.port.out.MeusDashboardsPort.Gravacao;
import com.eip.modules.bi.domain.port.out.MeusDashboardsPort.WidgetLinha;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;

/**
 * Criar Dashboard Personalizado e Meus Dashboards (Requisitos 14 a 18): CRUD por Tenant com versao, widgets
 * validados contra o Catalogo_Metricas, compartilhamento no Tenant, KPIs e dados reais de cada widget. So o dono
 * altera ou exclui; compartilhados sao somente leitura para os demais usuarios do Tenant.
 */
@Service
public class MeusDashboardsService {

    private static final ZoneId FUSO = ZoneId.of("America/Sao_Paulo");
    private static final int MAX_WIDGETS = 24;

    private final MeusDashboardsPort port;
    private final ConsultarMetricasUseCase catalogo;
    private final WidgetDataService dados;

    public MeusDashboardsService(MeusDashboardsPort port, ConsultarMetricasUseCase catalogo, WidgetDataService dados) {
        this.port = port;
        this.catalogo = catalogo;
        this.dados = dados;
    }

    public record WidgetEntrada(String tipo, String titulo, String metricCode, Integer largura,
            Map<String, String> parametros) {
    }

    public record Entrada(String nome, String descricao, Integer colunas, Boolean compartilhado,
            List<WidgetEntrada> widgets, Long version, String permissao) {
    }

    public record Kpis(int totalDashboards, int totalWidgets, int compartilhados, Instant ultimoUpdate) {
    }

    public record Item(DashboardLinha linha, boolean meu) {
        /** Dono edita sempre; destinatario so com compartilhamento em EDICAO. */
        public boolean podeEditar() {
            return meu || (linha.compartilhado() && MeusDashboardsPort.EDICAO.equals(linha.permissao()));
        }
    }

    /** Compartilhados comigo: dashboards de outros usuarios do Tenant com compartilhamento ativo. */
    @Transactional(readOnly = true)
    public List<Item> compartilhadosComigo() {
        return listar().stream().filter(i -> !i.meu() && i.linha().compartilhado()).toList();
    }

    /** Encerra o compartilhamento: dono ou destinatario com permissao EDICAO. */
    @Transactional
    public void descompartilhar(UUID id) {
        Item i = porId(id);
        if (!i.podeEditar()) {
            throw new BusinessRuleException("NOT_ALLOWED", "Sem permiss\u00e3o para remover o compartilhamento");
        }
        port.descompartilhar(org(), id);
    }

    @Transactional(readOnly = true)
    public List<Item> listar() {
        UUID u = usuario();
        return port.listar(org(), u).stream().map(d -> new Item(d, Objects.equals(d.userId(), u) || d.userId() == null))
                .toList();
    }

    @Transactional(readOnly = true)
    public Kpis kpis() {
        List<Item> l = listar();
        return new Kpis(l.size(), l.stream().mapToInt(i -> i.linha().widgets().size()).sum(),
                (int) l.stream().filter(i -> i.linha().compartilhado()).count(),
                l.stream().map(i -> i.linha().atualizadoEm()).max(Instant::compareTo).orElse(null));
    }

    @Transactional(readOnly = true)
    public Item porId(UUID id) {
        DashboardLinha d = exigir(id);
        UUID u = usuario();
        if (!Objects.equals(d.userId(), u) && d.userId() != null && !d.compartilhado()) {
            throw naoEncontrado();
        }
        return new Item(d, Objects.equals(d.userId(), u) || d.userId() == null);
    }

    @Transactional
    public Item criar(Entrada in) {
        UUID id = UUID.randomUUID();
        port.inserir(org(), usuario(), id, validar(in));
        return porId(id);
    }

    @Transactional
    public Item atualizar(UUID id, Entrada in) {
        Item atual = porId(id);
        if (!atual.podeEditar()) {
            throw new BusinessRuleException("NOT_ALLOWED", "Dashboard compartilhado somente para leitura");
        }
        if (in == null || in.version() == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "version: campo obrigat\u00f3rio");
        }
        Gravacao g = validar(in);
        if (!atual.meu()) {
            // Destinatario com EDICAO altera conteudo, mas nao muda o compartilhamento do dono.
            g = new Gravacao(g.nome(), g.descricao(), g.colunas(), true, atual.linha().permissao(), g.widgets());
        }
        if (!port.atualizar(org(), id, g, in.version())) {
            throw new ConcurrentModificationConflictException("Registro alterado por outro usu\u00e1rio");
        }
        return porId(id);
    }

    @Transactional
    public Item duplicar(UUID id) {
        DashboardLinha d = porId(id).linha();
        UUID novo = UUID.randomUUID();
        List<WidgetLinha> ws = d.widgets().stream().map(w -> new WidgetLinha(UUID.randomUUID(), w.tipo(), w.titulo(),
                w.metricCode(), w.posicao(), w.largura(), w.parametros())).toList();
        String nome = (d.nome() + " (c\u00f3pia)");
        port.inserir(org(), usuario(), novo, new Gravacao(nome.length() > 80 ? nome.substring(0, 80) : nome,
                d.descricao(), d.colunas(), false, MeusDashboardsPort.LEITURA, ws));
        return porId(novo);
    }

    @Transactional
    public void remover(UUID id) {
        exigirDono(id);
        port.remover(org(), id);
    }

    /** Dados reais de todos os widgets do dashboard (cada um com valor, serie ou Sem_Dados). */
    @Transactional(readOnly = true)
    public Map<UUID, WidgetDado> dados(UUID id) {
        DashboardLinha d = porId(id).linha();
        Map<UUID, WidgetDado> out = new LinkedHashMap<>();
        LocalDate hoje = LocalDate.now(FUSO);
        for (WidgetLinha w : d.widgets()) {
            out.put(w.id(), ler(w.metricCode(), w.parametros(), hoje));
        }
        return out;
    }

    /** Pre-visualizacao de uma metrica antes de salvar. */
    @Transactional(readOnly = true)
    public WidgetDado preview(String metricCode, Map<String, String> parametros) {
        return ler(metricCode, parametros, LocalDate.now(FUSO));
    }

    private WidgetDado ler(String metricCode, Map<String, String> parametros, LocalDate hoje) {
        if (metricCode == null) {
            return WidgetDado.semDados("Widget sem m\u00e9trica");
        }
        try {
            return dados.dados(metricCode, parametros == null ? Map.of() : parametros, hoje);
        } catch (MetricaInvalidaException e) {
            throw e;
        } catch (RuntimeException e) {
            return WidgetDado.semDados("Fonte indispon\u00edvel no momento");
        }
    }

    private Gravacao validar(Entrada in) {
        if (in == null) {
            throw new BusinessRuleException("VALIDATION_ERROR", "Corpo ausente");
        }
        String nome = in.nome() == null ? "" : in.nome().trim();
        if (nome.isEmpty() || nome.length() > 80) {
            throw new BusinessRuleException("VALIDATION_ERROR", "name: informe o nome (at\u00e9 80 caracteres)");
        }
        int colunas = in.colunas() == null ? 2 : in.colunas();
        if (colunas < 1 || colunas > 3) {
            throw new BusinessRuleException("VALIDATION_ERROR", "colunas: use 1, 2 ou 3");
        }
        List<WidgetEntrada> ws = in.widgets() == null ? List.of() : in.widgets();
        if (ws.size() > MAX_WIDGETS) {
            throw new BusinessRuleException("VALIDATION_ERROR", "widgets: no m\u00e1ximo " + MAX_WIDGETS);
        }
        List<WidgetLinha> out = new ArrayList<>();
        for (int i = 0; i < ws.size(); i++) {
            WidgetEntrada w = ws.get(i);
            Map<String, String> params = w.parametros() == null ? Map.of() : w.parametros();
            Metrica m = catalogo.validar(w.metricCode(), params);
            TipoWidgetBi tipo;
            try {
                tipo = TipoWidgetBi.valueOf(w.tipo() == null ? "" : w.tipo());
            } catch (IllegalArgumentException e) {
                throw MetricaInvalidaException.parametro("tipo", "tipo de widget inv\u00e1lido");
            }
            if (!m.compativelCom(tipo)) {
                throw MetricaInvalidaException.parametro("tipo", "tipo " + tipo + " n\u00e3o compat\u00edvel com " + m.codigo());
            }
            int largura = w.largura() == null ? 1 : Math.max(1, Math.min(colunas, w.largura()));
            String titulo = w.titulo() == null || w.titulo().isBlank() ? m.rotulo() : w.titulo().trim();
            Map<String, String> limpos = new LinkedHashMap<>();
            params.forEach((k, v) -> {
                if (v != null && !v.isBlank()) {
                    limpos.put(k, v.trim());
                }
            });
            out.add(new WidgetLinha(UUID.randomUUID(), tipo.name(), titulo.length() > 80 ? titulo.substring(0, 80) : titulo,
                    m.codigo(), i, largura, limpos));
        }
        String desc = in.descricao() == null || in.descricao().isBlank() ? null : in.descricao().trim();
        String permissao = MeusDashboardsPort.EDICAO.equals(in.permissao()) ? MeusDashboardsPort.EDICAO
                : MeusDashboardsPort.LEITURA;
        return new Gravacao(nome, desc, colunas, Boolean.TRUE.equals(in.compartilhado()), permissao, out);
    }

    private DashboardLinha exigir(UUID id) {
        return port.porId(org(), id).orElseThrow(MeusDashboardsService::naoEncontrado);
    }

    private void exigirDono(UUID id) {
        DashboardLinha d = exigir(id);
        if (d.userId() != null && !Objects.equals(d.userId(), usuario())) {
            throw new BusinessRuleException("NOT_OWNER", "Somente o dono pode alterar ou excluir este dashboard");
        }
    }

    private static ResourceNotFoundException naoEncontrado() {
        return new ResourceNotFoundException("DASHBOARD_NOT_FOUND", "Dashboard n\u00e3o encontrado");
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
