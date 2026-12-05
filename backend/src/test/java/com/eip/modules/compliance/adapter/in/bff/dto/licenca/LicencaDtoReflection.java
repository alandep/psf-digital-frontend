package com.eip.modules.compliance.adapter.in.bff.dto.licenca;

import java.io.IOException;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.UUID;

/** Apoio de teste: descobre os records do pacote {@code dto.licenca} e os instancia por reflexao. */
final class LicencaDtoReflection {

    static final String PACKAGE_DIR = "src/main/java/com/eip/modules/compliance/adapter/in/bff/dto/licenca";

    private LicencaDtoReflection() {
    }

    /** Todos os records do pacote (nome simples -> classe), ordenados por nome. */
    static Map<String, Class<?>> records() throws IOException, ClassNotFoundException {
        Map<String, Class<?>> out = new TreeMap<>();
        try (var files = Files.list(Path.of(PACKAGE_DIR))) {
            for (Path p : (Iterable<Path>) files::iterator) {
                String nome = p.getFileName().toString();
                if (!nome.endsWith(".java")) {
                    continue;
                }
                String simples = nome.substring(0, nome.length() - 5);
                Class<?> tipo = Class.forName(LicencaDtoReflection.class.getPackageName() + "." + simples);
                if (tipo.isRecord()) {
                    out.put(simples, tipo);
                }
            }
        }
        return out;
    }

    /**
     * Instancia o record com valores aleatorios determinados pela semente. Com {@code tudoPreenchido} todos os
     * campos opcionais recebem valor; senao ~30% dos campos de referencia ficam nulos.
     */
    static Object criar(Class<?> raw, Type generico, Random r, boolean tudoPreenchido, int profundidade) {
        if (profundidade > 6) {
            throw new IllegalStateException("recursao em " + generico);
        }
        if (raw == String.class) {
            return texto(r);
        }
        if (raw == int.class || raw == Integer.class) {
            return r.nextInt(100_000);
        }
        if (raw == long.class || raw == Long.class) {
            return (long) r.nextInt(100_000);
        }
        if (raw == boolean.class || raw == Boolean.class) {
            return r.nextBoolean();
        }
        if (raw == UUID.class) {
            return new UUID(r.nextLong(), r.nextLong());
        }
        if (raw == BigDecimal.class) {
            return BigDecimal.valueOf(r.nextInt(1000), 1);
        }
        if (raw == Instant.class) {
            return Instant.ofEpochMilli(1_500_000_000_000L + (long) r.nextInt(1_000_000_000) * 7L);
        }
        if (raw == LocalDate.class) {
            return LocalDate.of(2000, 1, 1).plusDays(r.nextInt(12_000));
        }
        if (raw.isEnum()) {
            Object[] valores = raw.getEnumConstants();
            return valores[r.nextInt(valores.length)];
        }
        if (List.class.isAssignableFrom(raw)) {
            Type elemento = ((ParameterizedType) generico).getActualTypeArguments()[0];
            int n = tudoPreenchido ? 1 : r.nextInt(4);
            List<Object> itens = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                itens.add(criar((Class<?>) elemento, elemento, r, tudoPreenchido, profundidade + 1));
            }
            return itens;
        }
        if (raw.isRecord()) {
            RecordComponent[] comps = raw.getRecordComponents();
            Class<?>[] tipos = new Class<?>[comps.length];
            Object[] valores = new Object[comps.length];
            for (int i = 0; i < comps.length; i++) {
                tipos[i] = comps[i].getType();
                boolean nulo = !tudoPreenchido && !tipos[i].isPrimitive() && r.nextInt(10) < 3;
                valores[i] = nulo ? null
                        : criar(tipos[i], comps[i].getGenericType(), r, tudoPreenchido, profundidade + 1);
            }
            try {
                var ctor = raw.getDeclaredConstructor(tipos);
                ctor.setAccessible(true);
                return ctor.newInstance(valores);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("nao foi possivel instanciar " + raw, e);
            }
        }
        throw new IllegalStateException("tipo nao suportado: " + generico);
    }

    private static String texto(Random r) {
        String alfabeto = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_ ";
        int n = 1 + r.nextInt(12);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(alfabeto.charAt(r.nextInt(alfabeto.length())));
        }
        return sb.toString();
    }
}
