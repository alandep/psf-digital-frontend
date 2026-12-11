package com.eip.modules.commandcenter.application;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.eip.modules.commandcenter.domain.CommandCenterPort.Operacao;

/** Acesso de teste as regras estaticas de {@link CommandCenterService}. */
public final class CommandCenterTestAccess {
    private CommandCenterTestAccess() {
    }

    public static String situacao(Operacao o, LocalDate hoje, Set<UUID> bloqueadas) {
        return CommandCenterService.avaliar(o, hoje, bloqueadas).situacao();
    }

    public static List<CommandCenterService.Marco> marcos(Operacao o, LocalDate hoje) {
        return CommandCenterService.marcos(o, hoje);
    }
}
