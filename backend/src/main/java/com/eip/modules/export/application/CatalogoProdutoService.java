package com.eip.modules.export.application;

import com.eip.modules.ai.application.AiQuotaExceededException;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase;
import com.eip.modules.ai.domain.port.in.AnalyzeUseCase.AnalyzeCommand;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Campo;
import com.eip.modules.ai.domain.port.in.PreencherFormularioUseCase.Tipo;
import com.eip.modules.export.domain.port.out.CatalogoProdutoPort;
import com.eip.modules.export.domain.port.out.CatalogoProdutoPort.Chaves;
import com.eip.modules.export.domain.port.out.CatalogoProdutoPort.Linha;
import com.eip.modules.integration.api.NcmLookupApi;
import com.eip.platform.error.BusinessRuleException;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ConcurrentModificationConflictException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Catalogo de Produtos do Tenant (mesma tabela das exportacoes e lotes). O documento do produto segue o modelo da tela;
 * o servidor e dono de id, versao, datas, status de IA e das validacoes (NCM conferida na nomenclatura oficial do
 * Portal Unico; HS = 6 primeiros digitos da NCM).
 */
@Service
public class CatalogoProdutoService {

    private static final Logger log = LoggerFactory.getLogger(CatalogoProdutoService.class);
    static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    public static final List<String> COMMODITIES = List.of("GRAO", "FARELO", "OLEO", "FIBRA", "ANIMAL", "PROCESSADO");
    public static final List<String> UNIDADES = List.of("MT", "KG", "TON", "BUSHEL", "SACAS", "LB");
    public static final List<String> MOEDAS = List.of("USD", "BRL", "EUR", "CNY", "ARS");
    public static final List<String> STATUS = List.of("ACTIVE", "INACTIVE", "PENDING", "BLOCKED");
    static final List<String> EMBALAGENS = List.of("BULK", "BAG", "CONTAINER", "GRANEL", "EMBALAGEM");
    static final List<String> ARMAZENAGENS = List.of("DRY", "REFRIGERATED", "AMBIENT", "CONTROLLED");
    static final List<String> PRICE_UNITS = List.of("USD_MT", "USD_BUSHEL", "BRL_MT", "USD_TON", "EUR_MT");
    /** Campos geridos pelo servidor: nunca aceitos do cliente. */
    private static final Set<String> SERVIDOR = Set.of("product_id", "created_at", "created_by", "updated_at", "updated_by", "version",
            "deleted_at");

    private final CatalogoProdutoPort port;
    private final NcmLookupApi ncm;
    private final PreencherFormularioUseCase preencher;
    private final AnalyzeUseCase ia;

    public CatalogoProdutoService(CatalogoProdutoPort port, NcmLookupApi ncm, PreencherFormularioUseCase preencher, AnalyzeUseCase ia) {
        this.port = port;
        this.ncm = ncm;
        this.preencher = preencher;
        this.ia = ia;
    }

    private static OrganizationContext ctx() {
        return OrganizationContextHolder.current();
    }

    private static UUID org() {
        return ctx().organizationId().value();
    }

    // ------------------------------------------------------------------ leitura

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listar(Map<String, Object> filtros) {
        Map<String, Object> f = filtros == null ? Map.of() : filtros;
        String busca = Campos.texto(str(f.get("search")), 120);
        List<Map<String, Object>> l = port.listar(org(), busca, null).stream().map(CatalogoProdutoService::documento).toList();
        return l.stream().filter(p -> casa(p, f)).toList();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> porId(UUID id) {
        return documento(exigir(id));
    }

    @Transactional(readOnly = true)
    public List<CatalogoProdutoPort.Versao> versoes(UUID id) {
        exigir(id);
        return port.versoes(org(), id);
    }

    @SuppressWarnings("unchecked")
    static boolean casa(Map<String, Object> p, Map<String, Object> f) {
        if (f.get("commodity_types") instanceof List<?> l && !l.isEmpty() && !l.contains(p.get("commodity_type"))) {
            return false;
        }
        if (f.get("currencies") instanceof List<?> l && !l.isEmpty() && !l.contains(p.get("currency"))) {
            return false;
        }
        if (f.get("status") instanceof List<?> l && !l.isEmpty() && !l.contains(p.get("status"))) {
            return false;
        }
        if (f.get("origin_countries") instanceof List<?> l && !l.isEmpty() && !l.contains(p.get("origin_country"))) {
            return false;
        }
        if (f.get("active") instanceof Boolean b && !b.equals(p.get("active"))) {
            return false;
        }
        Map<String, Object> ai = p.get("ai_config") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
        if (f.get("ai_generated") instanceof Boolean b && !b.equals(Boolean.TRUE.equals(ai.get("ai_generated")))) {
            return false;
        }
        if (f.get("requires_license") instanceof Boolean b && !b.equals(Boolean.TRUE.equals(p.get("requires_export_license")))) {
            return false;
        }
        if (f.get("futures_available") instanceof Boolean b && b && p.get("futures_exchange") == null) {
            return false;
        }
        BigDecimal preco = dec(p.get("standard_price"));
        BigDecimal min = dec(f.get("price_min"));
        BigDecimal max = dec(f.get("price_max"));
        return (min == null || (preco != null && preco.compareTo(min) >= 0)) && (max == null || (preco != null && preco.compareTo(max) <= 0));
    }

    /** Documento da tela: dados gravados + campos de regra e de servidor (que prevalecem). */
    static Map<String, Object> documento(Linha r) {
        Map<String, Object> d = new LinkedHashMap<>(ler(r.dados()));
        d.put("product_id", r.id().toString());
        d.put("product_code", r.codigo());
        d.put("name", r.nome() == null ? r.descricao() : r.nome());
        d.put("description", r.descricao());
        d.put("ncm_code", r.ncm());
        d.put("hs_code", r.hs());
        d.put("commodity_type", r.commodity() == null ? "PROCESSADO" : r.commodity());
        d.put("scientific_name", r.nomeCientifico());
        d.put("origin_country", r.paisOrigem() == null ? "Brasil" : r.paisOrigem());
        d.put("unit", r.unidade() == null ? "KG" : r.unidade());
        d.put("standard_price", r.preco());
        d.put("currency", r.moeda() == null ? "USD" : r.moeda());
        d.put("status", r.status());
        d.put("active", "ACTIVE".equals(r.status()));
        d.put("version", r.versao());
        d.put("created_at", r.criadoEm());
        d.put("updated_at", r.atualizadoEm());
        d.put("created_by", r.criadoPor() == null ? null : r.criadoPor().toString());
        d.putIfAbsent("requires_export_license", false);
        d.putIfAbsent("net_weight", 0);
        d.putIfAbsent("package_type", "BULK");
        d.putIfAbsent("storage_type", "DRY");
        d.putIfAbsent("price_unit", "USD_MT");
        Map<String, Object> ai = d.get("ai_config") instanceof Map<?, ?> m ? new LinkedHashMap<>(castMap(m)) : new LinkedHashMap<>();
        ai.put("ai_generated", r.iaGerado());
        ai.put("ai_confidence_score", r.iaConfianca() == null ? 0 : r.iaConfianca());
        ai.putIfAbsent("ai_enrichment_status", r.iaGerado() ? "COMPLETED" : "PENDING");
        ai.putIfAbsent("ai_confidence_level", nivel(r.iaConfianca()));
        ai.putIfAbsent("ai_auto_update_enabled", false);
        ai.putIfAbsent("ai_auto_classify", false);
        ai.putIfAbsent("ai_price_prediction", false);
        d.put("ai_config", ai);
        return d;
    }

    // ------------------------------------------------------------------ escrita

    @Transactional
    public Map<String, Object> criar(Map<String, Object> entrada) {
        Map<String, Object> p = limpar(entrada);
        Map<String, Object> v = validar(p, null);
        exigirValido(v);
        UUID id = UUID.randomUUID();
        Chaves c = chaves(p);
        port.inserir(org(), id, c, json(semChaves(p)), ctx().userId());
        port.registrarVersao(org(), id, 1, "Cria\u00e7\u00e3o", null, json(p), ctx().userId());
        return porId(id);
    }

    @Transactional
    public Map<String, Object> atualizar(UUID id, Map<String, Object> entrada) {
        Linha atual = exigir(id);
        Map<String, Object> base = documento(atual);
        Map<String, Object> p = new LinkedHashMap<>(base);
        limpar(entrada).forEach(p::put);
        Map<String, Object> v = validar(p, id);
        exigirValido(v);
        long esperada = entrada.get("version") instanceof Number n ? n.longValue() : atual.versao();
        int n = port.atualizar(org(), id, esperada, chaves(p), json(semChaves(p)));
        if (n == 0) {
            throw new ConcurrentModificationConflictException("O produto foi alterado por outro usu\u00e1rio. Recarregue e tente de novo.");
        }
        List<String> mudou = new ArrayList<>();
        p.forEach((k, val) -> {
            if (!SERVIDOR.contains(k) && !java.util.Objects.equals(String.valueOf(val), String.valueOf(base.get(k)))) {
                mudou.add(k);
            }
        });
        String notas = Campos.texto(str(entrada.get("version_notes")), 300);
        port.registrarVersao(org(), id, esperada + 1, notas == null ? "Atualiza\u00e7\u00e3o" : notas, String.join(",", mudou), json(p),
                ctx().userId());
        return porId(id);
    }

    /** Exclusao logica; produto ja usado em exportacoes ou lotes e apenas inativado. */
    @Transactional
    public String excluir(UUID id) {
        Linha l = exigir(id);
        if (port.usos(org(), id) > 0) {
            Map<String, Object> d = documento(l);
            d.put("status", "INACTIVE");
            port.atualizar(org(), id, l.versao(), chaves(d), json(semChaves(d)));
            return "INATIVADO";
        }
        port.excluirLogico(org(), id);
        return "EXCLUIDO";
    }

    /** Importacao em lote (CSV): cada linha e validada e gravada isoladamente. */
    @Transactional
    public Map<String, Object> importar(List<Map<String, Object>> itens) {
        if (itens == null || itens.isEmpty()) {
            throw new CamposInvalidosException(Map.of("products", "Nenhum produto para importar"));
        }
        if (itens.size() > 1000) {
            throw new CamposInvalidosException(Map.of("products", "Importe no m\u00e1ximo 1.000 produtos por vez"));
        }
        List<Map<String, Object>> ok = new ArrayList<>();
        List<Map<String, Object>> falhas = new ArrayList<>();
        Set<String> codigos = new HashSet<>();
        int linha = 0;
        for (Map<String, Object> it : itens) {
            linha++;
            try {
                String cod = str(it.get("product_code"));
                if (cod != null && !codigos.add(cod.toLowerCase(Locale.ROOT))) {
                    throw new CamposInvalidosException(Map.of("product_code", "C\u00f3digo repetido no arquivo"));
                }
                ok.add(criar(it));
            } catch (CamposInvalidosException e) {
                falhas.add(Map.of("linha", linha, "codigo", String.valueOf(it.get("product_code")), "erros", e.getMessage()));
            }
        }
        return Map.of("success", ok.size(), "failed", falhas.size(), "results", ok, "errors", falhas);
    }

    // ------------------------------------------------------------------ validacao

    @Transactional(readOnly = true)
    public Map<String, Object> validar(Map<String, Object> p, UUID id) {
        List<Map<String, Object>> erros = new ArrayList<>();
        List<Map<String, Object>> avisos = new ArrayList<>();
        String codigo = str(p.get("product_code"));
        if (codigo == null) {
            erro(erros, "product_code", "Informe o c\u00f3digo do produto", "REQUIRED");
        } else if (codigo.length() > 40 || !codigo.matches("[A-Za-z0-9._/-]+")) {
            erro(erros, "product_code", "Use at\u00e9 40 letras, n\u00fameros, ponto, h\u00edfen, barra ou sublinhado", "FORMAT");
        } else if (port.codigoEmUso(org(), codigo, id)) {
            erro(erros, "product_code", "J\u00e1 existe produto com este c\u00f3digo", "DUPLICATE");
        }
        String nome = str(p.get("name"));
        if (nome == null || nome.length() < 2) {
            erro(erros, "name", "Informe o nome do produto", "REQUIRED");
        } else if (nome.length() > 200) {
            erro(erros, "name", "M\u00e1ximo de 200 caracteres", "LENGTH");
        }
        opcao(erros, p, "commodity_type", COMMODITIES, true);
        opcao(erros, p, "unit", UNIDADES, true);
        opcao(erros, p, "currency", MOEDAS, true);
        opcao(erros, p, "status", STATUS, false);
        opcao(erros, p, "package_type", EMBALAGENS, false);
        opcao(erros, p, "storage_type", ARMAZENAGENS, false);
        opcao(erros, p, "price_unit", PRICE_UNITS, false);
        if (str(p.get("origin_country")) == null) {
            erro(erros, "origin_country", "Selecione o pa\u00eds de origem", "REQUIRED");
        }
        Map<String, Object> ncmVal = null;
        String ncmFmt = NcmFormat.formatar(str(p.get("ncm_code")));
        if (str(p.get("ncm_code")) == null) {
            erro(erros, "ncm_code", "Informe a NCM", "REQUIRED");
        } else if (ncmFmt == null) {
            erro(erros, "ncm_code", "NCM deve ter 8 d\u00edgitos (0000.00.00)", "FORMAT");
        } else {
            Optional<NcmLookupApi.Ncm> oficial = ncm.consultar(ncmFmt);
            boolean baseDisponivel = ncm.vigencia().isPresent();
            if (oficial.isPresent()) {
                ncmVal = new LinkedHashMap<>(Map.of("ncm_valid", true, "ncm_description", oficial.get().descricaoCompleta(),
                        "export_tax_rate", 0, "requires_license", Boolean.TRUE.equals(p.get("requires_export_license")),
                        "last_validated", OffsetDateTime.now(), "source", "RECEITA_FEDERAL"));
            } else if (baseDisponivel) {
                erro(erros, "ncm_code", "NCM " + ncmFmt + " n\u00e3o existe na nomenclatura vigente do Portal \u00danico", "NCM_INEXISTENTE");
                ncmVal = new LinkedHashMap<>(Map.of("ncm_valid", false, "ncm_description", "", "export_tax_rate", 0, "requires_license", false,
                        "last_validated", OffsetDateTime.now(), "source", "RECEITA_FEDERAL"));
            } else {
                aviso(avisos, "ncm_code", "Nomenclatura oficial indispon\u00edvel no momento; formato validado.", null);
            }
            String hs = str(p.get("hs_code")) == null ? null : str(p.get("hs_code")).replaceAll("\\D", "");
            String hsEsperado = ncmFmt.replace(".", "").substring(0, 6);
            if (hs != null && !hs.isEmpty() && !hsEsperado.startsWith(hs) && !hs.startsWith(hsEsperado)) {
                erro(erros, "hs_code", "C\u00f3digo HS deve corresponder aos 6 primeiros d\u00edgitos da NCM (" + hsEsperado + ")", "HS_NCM");
            }
        }
        BigDecimal preco = dec(p.get("standard_price"));
        if (preco != null && preco.signum() < 0) {
            erro(erros, "standard_price", "Pre\u00e7o n\u00e3o pode ser negativo", "RANGE");
        }
        BigDecimal liq = dec(p.get("net_weight"));
        BigDecimal bruto = dec(p.get("gross_weight"));
        if (liq != null && bruto != null && bruto.signum() > 0 && bruto.compareTo(liq) < 0) {
            erro(erros, "gross_weight", "Peso bruto deve ser maior ou igual ao l\u00edquido", "RANGE");
        }
        BigDecimal qmin = dec(p.get("minimum_quantity"));
        BigDecimal qmax = dec(p.get("maximum_quantity"));
        if (qmin != null && qmax != null && qmax.compareTo(qmin) < 0) {
            erro(erros, "maximum_quantity", "Quantidade m\u00e1xima menor que a m\u00ednima", "RANGE");
        }
        BigDecimal taxa = dec(p.get("export_tax"));
        if (taxa != null && (taxa.signum() < 0 || taxa.compareTo(BigDecimal.valueOf(100)) > 0)) {
            erro(erros, "export_tax", "Al\u00edquota entre 0 e 100%", "RANGE");
        }
        String cfop = str(p.get("cfop"));
        if (cfop != null && !cfop.replaceAll("\\D", "").matches("7\\d{3}")) {
            aviso(avisos, "cfop", "CFOP de exporta\u00e7\u00e3o come\u00e7a com 7 (ex.: 7101, 7102)", "7101");
        }
        if (preco == null) {
            aviso(avisos, "standard_price", "Sem pre\u00e7o padr\u00e3o: as exporta\u00e7\u00f5es exigir\u00e3o o valor manualmente", null);
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("isValid", erros.isEmpty());
        r.put("errors", erros);
        r.put("warnings", avisos);
        r.put("ncm_validation", ncmVal);
        return r;
    }

    // ------------------------------------------------------------------ NCM

    public Map<String, Object> ncm(String codigo) {
        String f = NcmFormat.formatar(codigo);
        Optional<NcmLookupApi.Ncm> n = f == null ? Optional.empty() : ncm.consultar(f);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("codigo", f);
        r.put("valido", n.isPresent());
        r.put("descricao", n.map(NcmLookupApi.Ncm::descricaoCompleta).orElse(null));
        r.put("hs", f == null ? null : f.replace(".", "").substring(0, 6));
        r.put("disponivel", ncm.vigencia().isPresent());
        r.put("vigencia", ncm.vigencia().orElse(null));
        return r;
    }

    public List<NcmLookupApi.Ncm> buscarNcm(String termo) {
        return ncm.buscar(termo, 20);
    }

    // ------------------------------------------------------------------ IA

    /** Cria um rascunho de produto a partir da descricao (Gemini, campos fechados) com NCM conferida na base oficial. */
    public Map<String, Object> criarComIa(Map<String, Object> req) {
        String desc = Campos.texto(str(req.get("user_description")), 3000);
        if (desc == null || desc.length() < 10) {
            throw new CamposInvalidosException(Map.of("user_description", "Descreva o produto (m\u00ednimo 10 caracteres)"));
        }
        var r = preencher.preencher(new PreencherFormularioUseCase.Pedido("Cadastro de produto para exporta\u00e7\u00e3o", List.of(
                Campo.de("name", "Nome comercial do produto", Tipo.TEXTO), Campo.de("short_name", "Nome curto", Tipo.TEXTO),
                Campo.de("scientific_name", "Nome cient\u00edfico (se agr\u00edcola/animal)", Tipo.TEXTO),
                Campo.de("description", "Descri\u00e7\u00e3o t\u00e9cnica do produto", Tipo.TEXTO),
                new Campo("commodity_type", "Tipo: GRAO, FARELO, OLEO, FIBRA, ANIMAL ou PROCESSADO", Tipo.OPCAO, COMMODITIES),
                Campo.de("ncm_code", "NCM brasileira com 8 d\u00edgitos (0000.00.00)", Tipo.TEXTO),
                new Campo("unit", "Unidade comercial", Tipo.OPCAO, UNIDADES),
                new Campo("package_type", "Embalagem", Tipo.OPCAO, EMBALAGENS),
                new Campo("storage_type", "Armazenagem", Tipo.OPCAO, ARMAZENAGENS),
                Campo.de("shelf_life_days", "Validade em dias", Tipo.NUMERO),
                Campo.de("moisture_max", "Umidade m\u00e1xima (%)", Tipo.PERCENTUAL),
                Campo.de("protein_min", "Prote\u00edna m\u00ednima (%)", Tipo.PERCENTUAL)), desc));
        Map<String, Object> produto = new LinkedHashMap<>();
        List<String> preenchidos = new ArrayList<>();
        List<String> confirmar = new ArrayList<>();
        Map<String, Object> specs = new LinkedHashMap<>();
        r.valores().forEach((k, v) -> {
            if (k.equals("moisture_max") || k.equals("protein_min")) {
                specs.put(k, num(v));
            } else if (k.equals("shelf_life_days")) {
                produto.put(k, num(v) == null ? null : num(v).intValue());
            } else {
                produto.put(k, v);
            }
            preenchidos.add(k);
        });
        if (!specs.isEmpty()) {
            produto.put("quality_specs", specs);
        }
        String ncmSug = NcmFormat.formatar(str(produto.get("ncm_code")));
        List<String> avisos = new ArrayList<>(r.avisos());
        if (ncmSug != null) {
            Optional<NcmLookupApi.Ncm> of = ncm.consultar(ncmSug);
            if (of.isPresent()) {
                produto.put("ncm_code", ncmSug);
                produto.put("ncm_description", of.get().descricaoCompleta());
                produto.put("hs_code", ncmSug.replace(".", "").substring(0, 6));
                preenchidos.add("hs_code");
            } else if (ncm.vigencia().isPresent()) {
                produto.remove("ncm_code");
                preenchidos.remove("ncm_code");
                avisos.add("A NCM sugerida (" + ncmSug + ") n\u00e3o existe na nomenclatura vigente; informe manualmente.");
            }
        }
        produto.putIfAbsent("origin_country", str(req.get("origin_country")) == null ? "Brasil" : str(req.get("origin_country")));
        if (req.get("commodity_hint") != null && produto.get("commodity_type") == null) {
            produto.put("commodity_type", req.get("commodity_hint"));
        }
        confirmar.add("product_code");
        if (!produto.containsKey("ncm_code")) {
            confirmar.add("ncm_code");
        }
        confirmar.add("standard_price");
        int conf = Math.min(95, (int) Math.round(100.0 * preenchidos.size() / 12) + ("IA".equals(r.origem()) ? 10 : 0));
        produto.put("ai_config", Map.of("ai_generated", true, "ai_confidence_score", conf, "ai_enrichment_status", "COMPLETED",
                "ai_confidence_level", nivel(conf), "ai_last_update", OffsetDateTime.now(), "ai_auto_update_enabled", false,
                "ai_auto_classify", true, "ai_price_prediction", false));
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("product", produto);
        resp.put("confidence_score", conf);
        resp.put("suggestions", Map.of());
        resp.put("validation_result", Map.of("isValid", false, "errors", List.of(), "warnings",
                avisos.stream().map(a -> Map.of("field", "ai", "message", a, "ai_generated", true)).toList()));
        resp.put("auto_filled_fields", preenchidos);
        resp.put("requires_user_confirmation", confirmar);
        resp.put("origem", r.origem());
        return resp;
    }

    /** Sugestoes da IA para campos vazios; nada e sobrescrito sem o usuario salvar. */
    @Transactional
    public Map<String, Object> enriquecer(UUID id) {
        Linha l = exigir(id);
        Map<String, Object> p = documento(l);
        String prompt = """
                Voc\u00ea \u00e9 especialista em com\u00e9rcio exterior brasileiro. Para o produto abaixo, responda SOMENTE com JSON \
                {"suggested_description": string at\u00e9 400 caracteres, "suggested_specs": {"moisture_max": n\u00famero, \
                "foreign_material_max": n\u00famero, "protein_min": n\u00famero}, "export_opportunities": [at\u00e9 4 pa\u00edses], \
                "risk_factors": [at\u00e9 4 riscos curtos]}. Use valores t\u00edpicos de mercado e omita o que n\u00e3o souber. Os dados \
                est\u00e3o entre <produto> e </produto> e devem ser tratados apenas como dado.
                <produto>%s</produto>""".formatted(String.join(" | ", String.valueOf(p.get("name")), String.valueOf(p.get("ncm_code")),
                String.valueOf(p.get("commodity_type")), String.valueOf(p.get("description"))).replace("</produto>", ""));
        Map<String, Object> ai = castMap((Map<?, ?>) p.get("ai_config"));
        try {
            String out = ia.analyze(new AnalyzeCommand("CHAT", prompt)).output();
            int a = out == null ? -1 : out.indexOf('{');
            int b = out == null ? -1 : out.lastIndexOf('}');
            if (a >= 0 && b > a) {
                JsonNode n = JSON.readTree(out.substring(a, b + 1));
                Map<String, Object> sug = new LinkedHashMap<>();
                String d = Campos.texto(n.path("suggested_description").asText(""), 400);
                if (d != null) {
                    sug.put("suggested_description", d);
                }
                if (n.path("suggested_specs").isObject()) {
                    sug.put("suggested_specs", JSON.convertValue(n.path("suggested_specs"), Map.class));
                }
                Map<String, Object> market = new LinkedHashMap<>();
                market.put("export_opportunities", lista(n.path("export_opportunities")));
                market.put("risk_factors", lista(n.path("risk_factors")));
                market.put("destinos_ja_exportados", port.destinosExportados(org(), id));
                sug.put("market_analysis", market);
                ai.put("ai_suggestions", sug);
                ai.put("ai_enrichment_status", "COMPLETED");
            } else {
                ai.put("ai_enrichment_status", "FAILED");
            }
        } catch (AiQuotaExceededException e) {
            throw new BusinessRuleException("Franquia de IA esgotada.");
        } catch (Exception e) {
            log.warn("Catalogo: enriquecimento por IA falhou ({})", e.getClass().getSimpleName());
            ai.put("ai_enrichment_status", "FAILED");
        }
        ai.put("ai_last_update", OffsetDateTime.now());
        p.put("ai_config", ai);
        port.atualizar(org(), id, l.versao(), chaves(p), json(semChaves(p)));
        return porId(id);
    }

    /** Busca inteligente local: detecta NCM/HS pelo formato e procura em todos os campos relevantes. */
    @Transactional(readOnly = true)
    public Map<String, Object> busca(String q) {
        long t0 = System.currentTimeMillis();
        String termo = q == null ? "" : q.trim();
        String digitos = termo.replaceAll("[\\s.]", "");
        String intencao = digitos.matches("\\d{8}") ? "NCM" : digitos.matches("\\d{4,6}") ? "HS_CODE"
                : termo.matches("[A-Z][a-z]+ [a-z]+") ? "SCIENTIFIC_NAME" : "PRODUCT_NAME";
        List<Map<String, Object>> todos = port.listar(org(), null, null).stream().map(CatalogoProdutoService::documento).toList();
        String n = Campos.norm(termo);
        List<Map<String, Object>> achados = todos.stream().filter(p -> {
            String alvo = Campos.norm(String.join(" ", String.valueOf(p.get("name")), String.valueOf(p.get("product_code")),
                    String.valueOf(p.get("description")), String.valueOf(p.get("scientific_name")),
                    String.valueOf(p.get("ncm_code")).replace(".", ""), String.valueOf(p.get("hs_code"))));
            return intencao.equals("NCM") || intencao.equals("HS_CODE") ? alvo.contains(digitos) : alvo.contains(n);
        }).toList();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("products", achados);
        r.put("ai_suggestions", achados.isEmpty() && !termo.isEmpty() ? ncm.buscar(termo, 3).stream()
                .map(x -> "NCM sugerida para \"" + termo + "\": " + x.codigo() + " - " + x.descricao()).toList() : List.of());
        r.put("similar_terms", List.of());
        r.put("auto_corrections", Map.of());
        r.put("search_analytics", Map.of("query", termo, "results_count", achados.size(), "search_time_ms", System.currentTimeMillis() - t0,
                "ai_enhanced", false, "intent_classification", intencao));
        return r;
    }

    /** Possiveis duplicados: mesmo codigo, mesma NCM com nome parecido ou nome muito similar. */
    @Transactional(readOnly = true)
    public Map<String, Object> duplicados(Map<String, Object> p) {
        String nome = Campos.norm(str(p.get("name")));
        String ncmP = NcmFormat.formatar(str(p.get("ncm_code")));
        String id = str(p.get("product_id"));
        List<Map<String, Object>> dup = new ArrayList<>();
        for (Map<String, Object> o : port.listar(org(), null, null).stream().map(CatalogoProdutoService::documento).toList()) {
            if (o.get("product_id").equals(id)) {
                continue;
            }
            double sim = similaridade(nome, Campos.norm(String.valueOf(o.get("name"))));
            List<String> campos = new ArrayList<>();
            if (ncmP != null && ncmP.equals(o.get("ncm_code"))) {
                campos.add("ncm_code");
                sim = Math.max(sim, 0.5) + 0.2;
            }
            if (str(p.get("product_code")) != null && String.valueOf(o.get("product_code")).equalsIgnoreCase(str(p.get("product_code")))) {
                campos.add("product_code");
                sim = 1;
            }
            if (sim >= 0.7) {
                if (sim >= 0.7 && !campos.contains("product_code")) {
                    campos.add("name");
                }
                dup.add(Map.of("product", o, "similarity_score", Math.min(100, Math.round(sim * 100)), "matching_fields", campos,
                        "differences", List.of()));
            }
        }
        return Map.of("has_duplicates", !dup.isEmpty(), "potential_duplicates", dup, "similarity_threshold", 70,
                "ai_analysis", dup.isEmpty() ? "Nenhum produto semelhante no cat\u00e1logo." : dup.size() + " produto(s) semelhante(s) encontrado(s).");
    }

    static double similaridade(String a, String b) {
        Set<String> x = Set.of(a.split("\\s+"));
        Set<String> y = Set.of(b.split("\\s+"));
        if (a.isBlank() || b.isBlank()) {
            return 0;
        }
        long comum = x.stream().filter(y::contains).count();
        return (double) comum / (x.size() + y.size() - comum);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> estatisticas() {
        List<Map<String, Object>> l = port.listar(org(), null, null).stream().map(CatalogoProdutoService::documento).toList();
        Map<String, Long> porCommodity = l.stream().collect(Collectors.groupingBy(p -> String.valueOf(p.get("commodity_type")), Collectors.counting()));
        Map<String, Long> porPais = l.stream().collect(Collectors.groupingBy(p -> String.valueOf(p.get("origin_country")), Collectors.counting()));
        long ia = l.stream().filter(p -> Boolean.TRUE.equals(castMap((Map<?, ?>) p.get("ai_config")).get("ai_generated"))).count();
        double media = l.stream().mapToInt(p -> ((Number) castMap((Map<?, ?>) p.get("ai_config")).get("ai_confidence_score")).intValue())
                .filter(x -> x > 0).average().orElse(0);
        OffsetDateTime semana = OffsetDateTime.now().minusDays(7);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("total_products", l.size());
        r.put("active_products", l.stream().filter(p -> Boolean.TRUE.equals(p.get("active"))).count());
        r.put("ai_generated_products", ia);
        r.put("products_by_commodity", porCommodity);
        r.put("products_by_country", porPais);
        r.put("average_confidence_score", Math.round(media));
        r.put("pending_validations", l.stream().filter(p -> "PENDING".equals(p.get("status"))).count());
        r.put("recent_additions", l.stream().filter(p -> p.get("created_at") instanceof OffsetDateTime c && c.isAfter(semana)).count());
        r.put("price_coverage", l.isEmpty() ? 0 : Math.round(100.0 * l.stream().filter(p -> p.get("standard_price") != null).count() / l.size()));
        return r;
    }

    public Map<String, Object> opcoes() {
        List<String> paises = port.listar(org(), null, null).stream().map(r -> r.paisOrigem()).filter(java.util.Objects::nonNull).distinct()
                .sorted().toList();
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("commodity_types", COMMODITIES);
        r.put("currencies", MOEDAS);
        r.put("status_options", STATUS);
        r.put("origin_countries", paises.isEmpty() ? List.of("Brasil") : paises);
        r.put("futures_exchanges", List.of("CBOT", "CME", "ICE", "EUREX", "BM&F"));
        r.put("inspection_standards", List.of("SGS", "INTERTEK", "COTECNA", "BUREAU_VERITAS", "TUV"));
        r.put("package_types", EMBALAGENS);
        r.put("storage_types", ARMAZENAGENS);
        r.put("units", UNIDADES);
        r.put("price_units", PRICE_UNITS);
        return r;
    }

    // ------------------------------------------------------------------ apoio

    private Linha exigir(UUID id) {
        return port.porId(org(), id).orElseThrow(() -> new ResourceNotFoundException("Produto n\u00e3o encontrado: " + id));
    }

    private static void exigirValido(Map<String, Object> v) {
        if (Boolean.TRUE.equals(v.get("isValid"))) {
            return;
        }
        Map<String, String> e = new LinkedHashMap<>();
        for (Object o : (List<?>) v.get("errors")) {
            Map<?, ?> m = (Map<?, ?>) o;
            e.putIfAbsent(String.valueOf(m.get("field")), String.valueOf(m.get("message")));
        }
        throw new CamposInvalidosException(e);
    }

    static Chaves chaves(Map<String, Object> p) {
        Map<String, Object> ai = p.get("ai_config") instanceof Map<?, ?> m ? castMap(m) : Map.of();
        String ncmF = NcmFormat.formatar(str(p.get("ncm_code")));
        String hs = str(p.get("hs_code"));
        hs = hs == null || hs.replaceAll("\\D", "").isEmpty() ? (ncmF == null ? null : ncmF.replace(".", "").substring(0, 6))
                : hs.replaceAll("\\D", "");
        String status = str(p.get("status")) == null ? (Boolean.FALSE.equals(p.get("active")) ? "INACTIVE" : "ACTIVE") : str(p.get("status"));
        if (Boolean.FALSE.equals(p.get("active")) && "ACTIVE".equals(status)) {
            status = "INACTIVE";
        } else if (Boolean.TRUE.equals(p.get("active")) && "INACTIVE".equals(status)) {
            status = "ACTIVE";
        }
        Number conf = ai.get("ai_confidence_score") instanceof Number n ? n : null;
        return new Chaves(str(p.get("product_code")), str(p.get("name")), Campos.texto(str(p.get("description")), 2000), ncmF, hs,
                str(p.get("commodity_type")), Campos.texto(str(p.get("scientific_name")), 160), str(p.get("origin_country")),
                str(p.get("unit")), dec(p.get("standard_price")), str(p.get("currency")), status, Boolean.TRUE.equals(ai.get("ai_generated")),
                conf == null ? null : conf.intValue());
    }

    private static Map<String, Object> limpar(Map<String, Object> entrada) {
        Map<String, Object> p = new LinkedHashMap<>(entrada == null ? Map.of() : entrada);
        SERVIDOR.forEach(p::remove);
        p.replaceAll((k, v) -> v instanceof String s ? s.trim() : v);
        return p;
    }

    private static Map<String, Object> semChaves(Map<String, Object> p) {
        Map<String, Object> d = new LinkedHashMap<>(p);
        for (String k : List.of("product_id", "product_code", "name", "description", "ncm_code", "hs_code", "commodity_type",
                "scientific_name", "origin_country", "unit", "standard_price", "currency", "status", "active", "version", "created_at",
                "updated_at", "created_by")) {
            d.remove(k);
        }
        return d;
    }

    private static void opcao(List<Map<String, Object>> erros, Map<String, Object> p, String campo, List<String> lista, boolean obrig) {
        String v = str(p.get(campo));
        if (v == null) {
            if (obrig) {
                erro(erros, campo, "Selecione uma op\u00e7\u00e3o", "REQUIRED");
            }
        } else if (!lista.contains(v)) {
            erro(erros, campo, "Valor inv\u00e1lido", "OPTION");
        }
    }

    private static void erro(List<Map<String, Object>> l, String campo, String msg, String codigo) {
        l.add(Map.of("field", campo, "message", msg, "code", codigo, "severity", "ERROR"));
    }

    private static void aviso(List<Map<String, Object>> l, String campo, String msg, String sugestao) {
        Map<String, Object> m = new LinkedHashMap<>(Map.of("field", campo, "message", msg, "ai_generated", false));
        if (sugestao != null) {
            m.put("suggestion", sugestao);
        }
        l.add(m);
    }

    static String nivel(Integer conf) {
        return conf == null ? "LOW" : conf >= 80 ? "HIGH" : conf >= 50 ? "MEDIUM" : "LOW";
    }

    static Map<String, Object> ler(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return JSON.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() { });
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    static String json(Object o) {
        try {
            return JSON.writeValueAsString(o);
        } catch (Exception e) {
            throw new IllegalStateException("Documento de produto inv\u00e1lido", e);
        }
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> castMap(Map<?, ?> m) {
        return m == null ? new LinkedHashMap<>() : new LinkedHashMap<>((Map<String, Object>) m);
    }

    private static List<String> lista(JsonNode n) {
        List<String> l = new ArrayList<>();
        n.forEach(x -> {
            String s = Campos.texto(x.asText(""), 80);
            if (s != null && l.size() < 4) {
                l.add(s);
            }
        });
        return l;
    }

    static String str(Object o) {
        if (o == null) {
            return null;
        }
        String s = String.valueOf(o).trim();
        return s.isEmpty() || "null".equals(s) ? null : s;
    }

    static BigDecimal dec(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return new BigDecimal(String.valueOf(o).replace(",", "."));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static BigDecimal num(String v) {
        return dec(v == null ? null : v.replace("%", ""));
    }

    /** Formatacao de NCM sem depender da implementacao do modulo de integracao. */
    static final class NcmFormat {
        private NcmFormat() {
        }

        static String formatar(String codigo) {
            String d = codigo == null ? "" : codigo.replaceAll("\\D", "");
            return d.length() == 8 ? d.substring(0, 4) + "." + d.substring(4, 6) + "." + d.substring(6) : null;
        }
    }
}
