package com.eip.modules.logistics.adapter.out.persistence;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.eip.modules.logistics.domain.port.out.EmbarqueUsuarioPort;

@Repository
class EmbarqueUsuarioJdbcAdapter implements EmbarqueUsuarioPort {

    private final JdbcTemplate jdbc;

    EmbarqueUsuarioJdbcAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Map<UUID, String> nomes(Collection<UUID> userIds) {
        List<UUID> ids = userIds == null ? List.of()
                : userIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        Map<UUID, String> out = new HashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        String marks = ids.stream().map(i -> "?").collect(Collectors.joining(","));
        jdbc.query("SELECT id, name FROM app_user WHERE id IN (" + marks + ")", rs -> {
            String nome = rs.getString("name");
            if (nome != null && !nome.isBlank()) {
                out.put(rs.getObject("id", UUID.class), nome);
            }
        }, ids.toArray());
        return out;
    }
}
