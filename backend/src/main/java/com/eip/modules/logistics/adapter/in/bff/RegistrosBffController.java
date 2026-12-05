package com.eip.modules.logistics.adapter.in.bff;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.eip.modules.logistics.domain.port.in.RegistrosLogisticosUseCase;

import lombok.RequiredArgsConstructor;

/**
 * BFF base dos registros logisticos ({@code /bff/logistica}). Os combos de portos e navios foram para
 * {@code PortosBffController} ({@code /portos/opcoes}) e {@code NaviosBffController} ({@code /navios/opcoes});
 * o antigo {@code GET /bff/logistica/navios} cedeu o caminho a lista paginada da tela Navios.
 */
@RestController
@RequestMapping("/bff/logistica")
@RequiredArgsConstructor
public class RegistrosBffController {

    private final RegistrosLogisticosUseCase useCase;
}
