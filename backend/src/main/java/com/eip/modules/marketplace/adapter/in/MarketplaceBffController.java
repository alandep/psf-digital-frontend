package com.eip.modules.marketplace.adapter.in;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.marketplace.application.MarketplaceService;
import com.eip.modules.marketplace.application.MarketplaceService.Item;
import com.eip.modules.marketplace.application.MarketplaceService.Kpis;
import com.eip.modules.marketplace.domain.CatalogoConectores;

import lombok.RequiredArgsConstructor;

/** Marketplace de conectores (docs/marketplace-contract.md). RBAC {@code marketplace}. */
@RestController
@RequestMapping("/bff/marketplace")
@RequiredArgsConstructor
public class MarketplaceBffController {

    static final String VIEW = "@rbac.can('marketplace','view')";
    static final String EDIT = "@rbac.can('marketplace','edit')";

    private final MarketplaceService service;

    public record ConectorDTO(String codigo, String nome, String categoria, String descricao, String tipo, String estado,
            String mensagem, Instant testadoEm, boolean exigeCredencial, String rota, String icone, LocalDate lancadoEm,
            List<String> recursos, double rating, long avaliacoes, Integer minhaNota, boolean interesse, boolean recomendado,
            String motivoRecomendacao, boolean novo) {
    }

    public record NotaDTO(Integer nota) {
    }

    public record InteresseDTO(boolean interesse) {
    }

    @GetMapping("/conectores")
    @PreAuthorize(VIEW)
    public List<ConectorDTO> listar(@RequestParam(required = false) String q, @RequestParam(required = false) String categoria,
            @RequestParam(required = false) String estado, @RequestParam(required = false) String ordem) {
        return service.listar(q, categoria, estado, ordem).stream().map(MarketplaceBffController::dto).toList();
    }

    @GetMapping("/kpis")
    @PreAuthorize(VIEW)
    public Kpis kpis() {
        return service.kpis();
    }

    @GetMapping("/categorias")
    @PreAuthorize(VIEW)
    public List<String> categorias() {
        return CatalogoConectores.CATEGORIAS;
    }

    @PostMapping("/conectores/{codigo}/avaliacao")
    @PreAuthorize(VIEW)
    public void avaliar(@PathVariable String codigo, @RequestBody NotaDTO body) {
        service.avaliar(codigo, body == null ? null : body.nota());
    }

    @PostMapping("/conectores/{codigo}/interesse")
    @PreAuthorize(VIEW)
    public void interesse(@PathVariable String codigo, @RequestBody InteresseDTO body) {
        service.interesse(codigo, body != null && body.interesse());
    }

    private static ConectorDTO dto(Item i) {
        var c = i.conector();
        return new ConectorDTO(c.codigo(), c.nome(), c.categoria(), c.descricao(), c.tipo().name(), i.estado(), i.mensagem(),
                i.testadoEm(), c.exigeCredencial(), c.rota(), c.icone(), c.lancadoEm(), c.recursos(), i.rating(),
                i.avaliacoes(), i.minhaNota(), i.interesse(), i.recomendado(), i.motivoRecomendacao(), i.novo());
    }
}
