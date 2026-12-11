package com.eip.modules.configuracoes.application;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.configuracoes.domain.CatalogoConfiguracoes;
import com.eip.modules.configuracoes.domain.CatalogoConfiguracoes.Item;
import com.eip.modules.configuracoes.domain.CatalogoConfiguracoes.Tipo;
import com.eip.modules.configuracoes.domain.ConfiguracoesPort;
import com.eip.modules.configuracoes.domain.ConfiguracoesPort.Valor;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;

/** Configuracoes do Sistema (docs/configuracoes-auditoria-contract.md). Valores fora do catalogo sao rejeitados. */
@Service
public class ConfiguracoesService {

    /** Chaves expostas a qualquer usuario autenticado (comportamento das telas). */
    static final List<String> PUBLICAS = List.of("geral.moeda_padrao", "seguranca.timeout_sessao_min", "documentos.ocr_ativo",
            "ia.assistente_ativo", "financeiro.meta_margem_pct");

    private final ConfiguracoesPort port;

    public ConfiguracoesService(ConfiguracoesPort port) {
        this.port = port;
    }

    public record ItemView(String chave, String rotulo, String descricao, String tipo, String valor, String padrao, Integer minimo,
            Integer maximo, List<String> opcoes, String aplicadoEm, String rota, boolean personalizado, Instant alteradoEm,
            String alteradoPor) {
    }

    public record CategoriaView(String codigo, String rotulo, String descricao, String icone, List<ItemView> itens) {
    }

    @Transactional(readOnly = true)
    public List<CategoriaView> listar() {
        Map<String, Valor> v = port.valores(org());
        List<String> modelos = port.modelosIa();
        return CatalogoConfiguracoes.CATEGORIAS.stream().map(c -> new CategoriaView(c.codigo(), c.rotulo(), c.descricao(), c.icone(),
                CatalogoConfiguracoes.ITENS.stream().filter(i -> i.categoria().equals(c.codigo())).map(i -> {
                    Valor x = v.get(i.chave());
                    String valor = i.tipo() == Tipo.INFO
                            ? ("ia.modelo".equals(i.chave()) && !modelos.isEmpty() ? String.join(", ", modelos) : i.padrao())
                            : x == null ? i.padrao() : x.valor();
                    return new ItemView(i.chave(), i.rotulo(), i.descricao(), i.tipo().name(), valor, i.padrao(), i.minimo(),
                            i.maximo(), i.opcoes(), i.aplicadoEm(), i.rota(), x != null, x == null ? null : x.alteradoEm(),
                            x == null ? null : x.alteradoPor());
                }).toList())).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, String> efetivas() {
        Map<String, Valor> v = port.valores(org());
        Map<String, String> r = new LinkedHashMap<>();
        for (String k : PUBLICAS) {
            Item i = CatalogoConfiguracoes.item(k).orElseThrow();
            r.put(k, v.containsKey(k) ? v.get(k).valor() : i.padrao());
        }
        return r;
    }

    @Transactional
    public List<CategoriaView> salvar(Map<String, String> valores) {
        if (valores == null || valores.isEmpty()) {
            throw new CamposInvalidosException(Map.of("valores", "Nenhuma altera\u00e7\u00e3o enviada"));
        }
        Map<String, String> erros = new LinkedHashMap<>();
        Map<String, String> ok = new LinkedHashMap<>();
        valores.forEach((k, val) -> {
            Item i = CatalogoConfiguracoes.item(k).orElse(null);
            if (i == null || i.tipo() == Tipo.INFO) {
                erros.put(k, "Configura\u00e7\u00e3o n\u00e3o edit\u00e1vel");
                return;
            }
            String n = CatalogoConfiguracoes.validar(i, val);
            if (n == null) {
                erros.put(k, i.tipo() == Tipo.INTEIRO ? "Use um n\u00famero de " + i.minimo() + " a " + i.maximo() : "Valor inv\u00e1lido");
            } else {
                ok.put(k, n);
            }
        });
        if (!erros.isEmpty()) {
            throw new CamposInvalidosException(erros);
        }
        ok.forEach((k, n) -> port.gravar(org(), k, n, usuario()));
        return listar();
    }

    @Transactional
    public List<CategoriaView> restaurar(String chave) {
        Item i = CatalogoConfiguracoes.item(chave).orElseThrow(() -> new ResourceNotFoundException("CONFIG_NOT_FOUND",
                "Configura\u00e7\u00e3o n\u00e3o encontrada"));
        port.remover(org(), i.chave());
        return listar();
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
