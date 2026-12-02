package com.eip.modules.customs.domain.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** Tipos de embalagem da Packing List (codigo, rotulo). */
public final class PackCodes {

    public static final Map<String, String> PACKAGE_TYPES = new LinkedHashMap<>();

    static {
        PACKAGE_TYPES.put("SACARIA", "Sacaria");
        PACKAGE_TYPES.put("BIG_BAG", "Big bag");
        PACKAGE_TYPES.put("CAIXA", "Caixa");
        PACKAGE_TYPES.put("PALETE", "Palete");
        PACKAGE_TYPES.put("FARDO", "Fardo");
        PACKAGE_TYPES.put("TAMBOR", "Tambor");
        PACKAGE_TYPES.put("CONTEINER_GRANEL", "Granel em contêiner");
        PACKAGE_TYPES.put("OUTRO", "Outro");
    }

    private PackCodes() {
    }

    public static String packageLabel(String code) {
        return code == null ? "" : PACKAGE_TYPES.getOrDefault(code, code);
    }
}
