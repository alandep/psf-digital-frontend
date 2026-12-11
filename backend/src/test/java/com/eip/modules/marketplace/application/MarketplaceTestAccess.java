package com.eip.modules.marketplace.application;

import java.util.Map;

import com.eip.modules.marketplace.domain.CatalogoConectores.Conector;
import com.eip.modules.marketplace.domain.MarketplacePort.StatusIntegracao;

/** Acesso de teste ao estado dos conectores. */
public final class MarketplaceTestAccess {
    private MarketplaceTestAccess() {
    }

    public static String estado(Conector c, Map<String, StatusIntegracao> integ) {
        return MarketplaceService.estado(c, integ)[0];
    }
}
