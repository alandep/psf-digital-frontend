package com.eip.modules.finance.adapter.in.bff;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.finance.application.CenariosRentabilidadeService;
import com.eip.modules.finance.application.SimuladorRentabilidadeService;

/** Simulador de Rentabilidade e Cenarios (docs/rodada10-contracts.md). */
@RestController
public class SimuladorRentabilidadeBffController {

    private final SimuladorRentabilidadeService simulador;
    private final CenariosRentabilidadeService cenarios;

    public SimuladorRentabilidadeBffController(SimuladorRentabilidadeService simulador, CenariosRentabilidadeService cenarios) {
        this.simulador = simulador;
        this.cenarios = cenarios;
    }

    // Simular grava o resultado no historico; o perfil de leitura do relatorio (view) basta, como na tela.
    @PostMapping("/bff/rentabilidade/simulacoes")
    @PreAuthorize("@rbac.can('rentabilidade/simulador','view')")
    public Map<String, Object> simular(@RequestBody SimuladorRentabilidadeService.Entrada e) {
        return simulador.simular(e);
    }

    @GetMapping("/bff/rentabilidade/simulacoes")
    @PreAuthorize("@rbac.can('rentabilidade/simulador','view')")
    public List<Map<String, Object>> historico() {
        return simulador.historico();
    }

    @PostMapping("/bff/rentabilidade/simulacoes/{id}/analise")
    @PreAuthorize("@rbac.can('rentabilidade/simulador','view')")
    public Map<String, Object> analisar(@PathVariable UUID id) {
        return simulador.analisar(id);
    }

    @GetMapping("/bff/rentabilidade/cenarios")
    @PreAuthorize("@rbac.can('rentabilidade/cenarios','view')")
    public List<Map<String, Object>> listar() {
        return cenarios.listar();
    }

    @GetMapping("/bff/rentabilidade/cenarios/painel")
    @PreAuthorize("@rbac.can('rentabilidade/cenarios','view')")
    public Map<String, Object> painel() {
        return cenarios.painel();
    }

    @PostMapping("/bff/rentabilidade/cenarios")
    @PreAuthorize("@rbac.can('rentabilidade/cenarios','create')")
    public Map<String, Object> criar(@RequestBody CenariosRentabilidadeService.Entrada e) {
        return cenarios.salvar(null, e);
    }

    @PutMapping("/bff/rentabilidade/cenarios/{id}")
    @PreAuthorize("@rbac.can('rentabilidade/cenarios','edit')")
    public Map<String, Object> atualizar(@PathVariable UUID id, @RequestBody CenariosRentabilidadeService.Entrada e) {
        return cenarios.salvar(id, e);
    }

    @DeleteMapping("/bff/rentabilidade/cenarios/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("@rbac.can('rentabilidade/cenarios','delete')")
    public void excluir(@PathVariable UUID id) {
        cenarios.excluir(id);
    }
}
