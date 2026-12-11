package com.eip.modules.marketplace.application;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.eip.modules.marketplace.domain.CatalogoConectores;
import com.eip.modules.marketplace.domain.CatalogoConectores.Conector;
import com.eip.modules.marketplace.domain.CatalogoConectores.Tipo;
import com.eip.modules.marketplace.domain.MarketplacePort;
import com.eip.modules.marketplace.domain.MarketplacePort.Avaliacao;
import com.eip.modules.marketplace.domain.MarketplacePort.StatusIntegracao;
import com.eip.platform.error.CamposInvalidosException;
import com.eip.platform.error.ResourceNotFoundException;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.validation.Campos;

/**
 * Marketplace de conectores (docs/marketplace-contract.md). Estado no Tenant:
 * ATIVO (recurso incluido, ou credencial configurada com ultimo teste sem erro), ERRO (ultimo teste falhou),
 * CONFIGURAR (exige credencial ainda nao cadastrada) ou EM_BREVE (conector parceiro, aceita registro de interesse).
 */
@Service
public class MarketplaceService {

    private final MarketplacePort port;
    private final Clock clock;

    @Autowired
    public MarketplaceService(MarketplacePort port) {
        this(port, Clock.systemUTC());
    }

    MarketplaceService(MarketplacePort port, Clock clock) {
        this.port = port;
        this.clock = clock;
    }

    public record Item(Conector conector, String estado, String mensagem, Instant testadoEm, double rating, long avaliacoes,
            Integer minhaNota, boolean interesse, boolean recomendado, String motivoRecomendacao, boolean novo) {
    }

    public record Kpis(long ativos, long disponiveis, long categorias, long recentes, long emBreve) {
    }

    @Transactional(readOnly = true)
    public List<Item> listar(String q, String categoria, String estado, String ordem) {
        UUID org = org();
        UUID usuario = usuario();
        Map<String, StatusIntegracao> integ = port.integracoes(org);
        Map<String, Avaliacao> aval = port.avaliacoes();
        Map<String, Integer> minhas = port.minhasNotas(org, usuario);
        Set<String> interesses = port.interesses(org);
        boolean temExport = port.temExportacoes(org);
        boolean agro = port.temProdutosAgro(org);
        LocalDate limiteNovo = LocalDate.now(clock).minusDays(90);
        String nq = Campos.norm(q);
        Comparator<Item> cmp = switch (ordem == null ? "" : ordem) {
            case "NOME" -> Comparator.comparing(i -> Campos.norm(i.conector().nome()));
            case "CATEGORIA" -> Comparator.<Item, String>comparing(i -> i.conector().categoria())
                    .thenComparing(i -> Campos.norm(i.conector().nome()));
            case "RECENTES" -> Comparator.<Item, LocalDate>comparing(i -> i.conector().lancadoEm(),
                    Comparator.nullsLast(Comparator.reverseOrder()));
            default -> Comparator.<Item>comparingInt(i -> ordemEstado(i.estado())).thenComparing(Item::rating,
                    Comparator.reverseOrder()).thenComparing(i -> Campos.norm(i.conector().nome()));
        };
        return CatalogoConectores.CONECTORES.stream().map(c -> {
            String[] e = estado(c, integ);
            Avaliacao a = aval.getOrDefault(c.codigo(), new Avaliacao(0, 0));
            String motivo = recomendacao(c, e[0], temExport, agro);
            boolean novo = c.lancadoEm() != null && c.lancadoEm().isAfter(limiteNovo);
            Instant testado = integ.containsKey(c.provedorIntegracao() == null ? "" : c.provedorIntegracao())
                    ? integ.get(c.provedorIntegracao()).testadoEm() : null;
            return new Item(c, e[0], e[1], testado, a.media(), a.total(), minhas.get(c.codigo()),
                    interesses.contains(c.codigo()), motivo != null, motivo, novo);
        })
                .filter(i -> Campos.vazio(categoria) || categoria.equals(i.conector().categoria()))
                .filter(i -> Campos.vazio(estado) || estado.equals(i.estado()))
                .filter(i -> nq.isEmpty() || Campos.norm(i.conector().nome()).contains(nq)
                        || Campos.norm(i.conector().descricao()).contains(nq))
                .sorted(cmp).toList();
    }

    @Transactional(readOnly = true)
    public Kpis kpis() {
        List<Item> l = listar(null, null, null, null);
        return new Kpis(l.stream().filter(i -> "ATIVO".equals(i.estado())).count(),
                l.stream().filter(i -> "CONFIGURAR".equals(i.estado()) || "ERRO".equals(i.estado())).count(),
                CatalogoConectores.CATEGORIAS.size(), l.stream().filter(Item::novo).count(),
                l.stream().filter(i -> "EM_BREVE".equals(i.estado())).count());
    }

    @Transactional
    public void avaliar(String codigo, Integer nota) {
        Conector c = exigir(codigo);
        if (nota == null || nota < 1 || nota > 5) {
            throw new CamposInvalidosException(Map.of("nota", "Informe uma nota de 1 a 5"));
        }
        if (c.tipo() != Tipo.NATIVO) {
            throw new CamposInvalidosException(Map.of("nota", "S\u00f3 \u00e9 poss\u00edvel avaliar conectores dispon\u00edveis"));
        }
        port.avaliar(org(), usuario(), c.codigo(), nota);
    }

    @Transactional
    public void interesse(String codigo, boolean interesse) {
        Conector c = exigir(codigo);
        if (c.tipo() != Tipo.PARCEIRO) {
            throw new CamposInvalidosException(Map.of("conector", "Este conector j\u00e1 est\u00e1 dispon\u00edvel"));
        }
        port.registrarInteresse(org(), usuario(), c.codigo(), interesse);
    }

    /** [estado, mensagem]. */
    static String[] estado(Conector c, Map<String, StatusIntegracao> integ) {
        if (c.tipo() == Tipo.PARCEIRO) {
            return new String[] {"EM_BREVE", null};
        }
        if (c.provedorIntegracao() == null) {
            return new String[] {"ATIVO", "Inclu\u00eddo no EIP"};
        }
        StatusIntegracao s = integ.get(c.provedorIntegracao());
        if ("MAPA".equals(c.provedorIntegracao()) && (s == null || !s.credencial())) {
            StatusIntegracao sis = integ.get("SISCOMEX");
            s = sis == null ? null : new StatusIntegracao("MAPA", sis.credencial(), s == null ? null : s.status(),
                    s == null ? null : s.testadoEm(), s == null ? null : s.mensagem());
        }
        if (c.exigeCredencial() && (s == null || !s.credencial())) {
            return new String[] {"CONFIGURAR", "Cadastre a credencial para ativar"};
        }
        if (s != null && s.status() != null && falhou(s.status())) {
            return new String[] {"ERRO", s.mensagem() == null ? "\u00daltimo teste falhou" : s.mensagem()};
        }
        if (!c.exigeCredencial() && (s == null || s.status() == null)) {
            return new String[] {"ATIVO", "Servi\u00e7o p\u00fablico, sem credencial"};
        }
        String msg = s == null || s.status() == null || "NOT_TESTED".equals(s.status()) ? "Configurado, ainda n\u00e3o testado"
                : "CONNECTED".equals(s.status()) ? "Conectado no \u00faltimo teste" : "Suporte parcial no \u00faltimo teste";
        return new String[] {"ATIVO", msg};
    }

    /** Status do modulo integration que indicam falha (IntegrationStatus). */
    private static boolean falhou(String status) {
        return Set.of("INVALID_CREDENTIALS", "UNAUTHORIZED", "EXPIRED", "UNAVAILABLE", "TIMEOUT", "RATE_LIMITED")
                .contains(status);
    }

    static String recomendacao(Conector c, String estado, boolean temExport, boolean agro) {
        if (!"CONFIGURAR".equals(estado) && !"ERRO".equals(estado)) {
            return null;
        }
        if ("SISCOMEX".equals(c.codigo()) && temExport) {
            return "Voc\u00ea tem exporta\u00e7\u00f5es: acompanhe as DU-E direto no Portal \u00danico.";
        }
        if ("MAPA".equals(c.codigo()) && agro) {
            return "Seus produtos t\u00eam NCM agropecu\u00e1rio (cap. 01-24): LPCO do MAPA \u00e9 exigido.";
        }
        return null;
    }

    private static int ordemEstado(String e) {
        return switch (e) {
            case "ATIVO" -> 0;
            case "ERRO" -> 1;
            case "CONFIGURAR" -> 2;
            default -> 3;
        };
    }

    private static Conector exigir(String codigo) {
        return CatalogoConectores.porCodigo(codigo).orElseThrow(() -> new ResourceNotFoundException("CONNECTOR_NOT_FOUND",
                "Conector n\u00e3o encontrado"));
    }

    private static UUID org() {
        return OrganizationContextHolder.current().organizationId().value();
    }

    private static UUID usuario() {
        return OrganizationContextHolder.current().userId();
    }
}
