package com.eip.modules.superadmin.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Leituras cross-tenant (papel de relatorios, somente SELECT) do Command Center e dos Eventos de Produto. */
public interface SaasPainelPort {

    record Tenant(UUID orgId, String empresa, String cnpj, String planCode, String planName, String status, BigDecimal valor,
            BigDecimal valorCupom, Integer ciclosCupom, String intervalo, OffsetDateTime fimTrial, LocalDate proximaCobranca,
            boolean gateway, long usuarios) {
    }

    record CustoIa(UUID orgId, BigDecimal iaUsd, BigDecimal ocrUsd) {
    }

    record Financeiro(BigDecimal receitaBruta, BigDecimal taxas, long faturasComFalha) {
    }

    record Funil(long demonstracoes, long cadastros, long trials, long pagantes, long ativados, long primeiraExportacao) {
    }

    record Evento(OffsetDateTime quando, UUID orgId, String empresa, String evento, String detalhe, String usuario) {
    }

    List<Tenant> tenants();

    List<CustoIa> custosIa(OffsetDateTime desde);

    Financeiro financeiro(OffsetDateTime desde);

    long empresasComExportacao(OffsetDateTime de, OffsetDateTime ate);

    long cancelamentos(OffsetDateTime desde);

    Funil funil(OffsetDateTime desde);

    Map<String, BigDecimal> parametros();

    void salvarParametros(Map<String, BigDecimal> valores, UUID usuario);

    List<Evento> eventos(OffsetDateTime desde, String tipo, String q, int limite);

    Map<String, Long> contagemEventos(OffsetDateTime desde);

    long tenantsComEventos(OffsetDateTime desde);
}
