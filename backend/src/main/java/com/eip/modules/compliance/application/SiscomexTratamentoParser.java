package com.eip.modules.compliance.application;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Extrai o tratamento administrativo do JSON oficial da DU-E (Portal Unico). Procura qualquer campo cujo nome
 * contenha "tratamento" e "administrativ" (singular ou plural) e resume cada ocorrencia em texto. Sem o dado, devolve lista
 * vazia (nunca inventa).
 */
final class SiscomexTratamentoParser {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final List<String> CAMPOS_TEXTO = List.of("descricao", "descricaoTratamento", "orgao",
            "orgaoAnuente", "sigla", "codigo", "lpco", "numero", "situacao");

    private SiscomexTratamentoParser() {
    }

    static List<String> extrair(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        JsonNode raiz;
        try {
            raiz = MAPPER.readTree(json);
        } catch (Exception e) {
            return List.of();
        }
        Set<String> out = new LinkedHashSet<>();
        percorrer(raiz, out);
        return new ArrayList<>(out);
    }

    private static void percorrer(JsonNode no, Set<String> out) {
        if (no == null) {
            return;
        }
        if (no.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = no.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                String chave = e.getKey().toLowerCase(java.util.Locale.ROOT);
                if (chave.contains("tratamento") && chave.contains("administrativ")) {
                    resumir(e.getValue(), out);
                } else {
                    percorrer(e.getValue(), out);
                }
            }
        } else if (no.isArray()) {
            no.forEach(f -> percorrer(f, out));
        }
    }

    private static void resumir(JsonNode valor, Set<String> out) {
        if (valor == null || valor.isNull()) {
            return;
        }
        if (valor.isArray()) {
            valor.forEach(f -> resumir(f, out));
        } else if (valor.isObject()) {
            List<String> partes = new ArrayList<>();
            for (String campo : CAMPOS_TEXTO) {
                JsonNode f = valor.get(campo);
                if (f != null && f.isValueNode() && !f.asText().isBlank()) {
                    partes.add(f.asText().trim());
                }
            }
            if (!partes.isEmpty()) {
                out.add(String.join(" - ", partes));
            }
        } else if (valor.isValueNode() && !valor.asText().isBlank()) {
            out.add(valor.asText().trim());
        }
    }
}
