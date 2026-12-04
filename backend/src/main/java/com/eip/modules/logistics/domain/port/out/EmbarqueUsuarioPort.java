package com.eip.modules.logistics.domain.port.out;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Outbound port: nomes reais dos usuarios da plataforma (cadastro de usuarios), usados na auditoria. */
public interface EmbarqueUsuarioPort {

    /** Nome por id de usuario; ids desconhecidos ou sem nome ficam fora do mapa. */
    Map<UUID, String> nomes(Collection<UUID> userIds);
}
