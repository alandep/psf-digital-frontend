package com.eip.modules.logistics.adapter.in.bff;

import java.time.LocalDate;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.adapter.in.bff.dto.embarque.FinanceiroAtualizacaoInput;
import com.eip.modules.logistics.adapter.in.bff.dto.embarque.FinanceiroConvertidoDTO;
import com.eip.modules.logistics.application.EmbarqueFinanceiroService;
import com.eip.modules.logistics.application.EmbarqueFinanceiroService.Edicao;
import com.eip.modules.logistics.application.EmbarqueFinanceiroService.Visao;

import lombok.RequiredArgsConstructor;

/** Aba Financeiro do embarque: custos, total e conversao para BRL (PTAX). */
@RestController
@RequestMapping("/bff/logistica/embarques/{id}/financeiro")
@RequiredArgsConstructor
public class EmbarqueFinanceiroBffController {

    private final EmbarqueFinanceiroService service;

    @GetMapping
    @PreAuthorize("@rbac.can('logistica/embarque','view')")
    public FinanceiroConvertidoDTO obter(@PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate data) {
        return toDto(service.obter(id, data));
    }

    @PutMapping
    @PreAuthorize("@rbac.can('logistica/embarque','edit')")
    public FinanceiroConvertidoDTO atualizar(@PathVariable UUID id,
            @RequestBody FinanceiroAtualizacaoInput input) {
        return toDto(service.atualizar(id, new Edicao(input.freightCost(), input.insuranceCost(),
                input.portCharges(), input.currency(), input.version())));
    }

    private static FinanceiroConvertidoDTO toDto(Visao v) {
        return new FinanceiroConvertidoDTO(v.freightCost(), v.insuranceCost(), v.portCharges(), v.totalCost(),
                v.currency(), v.totalCostBrl(), v.ptaxRate(), v.ptaxDate(), v.requestedDate(), v.version());
    }
}
