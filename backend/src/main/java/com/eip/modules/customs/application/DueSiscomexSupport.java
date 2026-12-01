package com.eip.modules.customs.application;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import com.eip.modules.customs.domain.model.DueStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Mapeia a situacao do JSON oficial da DU-E (Portal Unico) para o status do EIP; sem situacao reconhecida, vazio. */
final class DueSiscomexSupport {

    private static final Set<String> KEYS = Set.of("situacaodue", "situacao", "situacaoatual", "situacaodaadue",
            "descricaosituacao", "situacaodescricao");

    private DueSiscomexSupport() {
    }

    static Optional<DueStatus> status(String json, ObjectMapper mapper) {
        if (json == null || json.isBlank()) {
            return Optional.empty();
        }
        try {
            return status(mapper.readTree(json), 0);
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static Optional<DueStatus> status(JsonNode n, int depth) {
        if (n == null || depth > 3) {
            return Optional.empty();
        }
        if (n.isObject()) {
            var it = n.fields();
            while (it.hasNext()) {
                var f = it.next();
                if (KEYS.contains(f.getKey().toLowerCase(Locale.ROOT))) {
                    String text = textOf(f.getValue());
                    Optional<DueStatus> s = map(text);
                    if (s.isPresent()) {
                        return s;
                    }
                }
            }
            it = n.fields();
            while (it.hasNext()) {
                var f = it.next();
                if (f.getValue().isContainerNode()) {
                    Optional<DueStatus> s = status(f.getValue(), depth + 1);
                    if (s.isPresent()) {
                        return s;
                    }
                }
            }
        } else if (n.isArray() && n.size() > 0) {
            return status(n.get(0), depth + 1);
        }
        return Optional.empty();
    }

    private static String textOf(JsonNode v) {
        if (v.isValueNode()) {
            return v.asText();
        }
        for (String k : new String[] {"descricao", "nome", "situacao", "codigo"}) {
            JsonNode c = v.get(k);
            if (c != null && c.isValueNode()) {
                return c.asText();
            }
        }
        return null;
    }

    static Optional<DueStatus> map(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String s = Normalizer.normalize(raw, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toUpperCase(Locale.ROOT);
        if (s.contains("AVERBAD")) {
            return Optional.of(DueStatus.AVERBADO);
        }
        if (s.contains("CONCLU") || s.contains("ENCERRAD") || s.contains("FINALIZAD")) {
            return Optional.of(DueStatus.CONCLUIDO);
        }
        if (s.contains("REJEIT") || s.contains("CANCELAD") || s.contains("INDEFERID")) {
            return Optional.of(DueStatus.REJEITADO);
        }
        if (s.contains("LIBERAD") || s.contains("DESEMBARAC") || s.contains("AUTORIZAD")) {
            return Optional.of(DueStatus.LIBERADO);
        }
        if (s.contains("ANALISE") || s.contains("ANALISAD") || s.contains("PARAMETRIZ")) {
            return Optional.of(DueStatus.EM_ANALISE);
        }
        if (s.contains("REGISTRAD") || s.contains("RECEBID") || s.contains("RECEPCION")) {
            return Optional.of(DueStatus.RECEBIDO);
        }
        return Optional.empty();
    }
}
