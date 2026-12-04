package com.eip.modules.logistics.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.eip.modules.compliance.api.AuditEventPublisherPort;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Pagina;
import com.eip.modules.logistics.domain.model.HistoricoAlteracao.Tipo;
import com.eip.modules.logistics.domain.model.LogisticsException;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort;
import com.eip.modules.logistics.domain.port.out.EmbarqueConsultaPort.EmbarqueLinha;
import com.eip.modules.logistics.domain.port.out.EmbarqueUsuarioPort;
import com.eip.platform.tenant.OrganizationContext;
import com.eip.platform.tenant.OrganizationContextHolder;
import com.eip.platform.tenant.OrganizationId;
import com.fasterxml.jackson.databind.ObjectMapper;

class EmbarqueAuditoriaServiceTest {

    private static final UUID ORG = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();
    private static final UUID OUTRO = UUID.randomUUID();
    private static final UUID EMB = UUID.randomUUID();

    private HistoricoAlteracoesService historico;
    private EmbarqueConsultaPort consulta;
    private EmbarqueUsuarioPort usuarios;
    private AuditEventPublisherPort auditoria;
    private EmbarqueAuditoriaService service;

    @BeforeEach
    void setUp() {
        OrganizationContextHolder.set(OrganizationContext.authenticated(OrganizationId.of(ORG), USER));
        historico = mock(HistoricoAlteracoesService.class);
        consulta = mock(EmbarqueConsultaPort.class);
        usuarios = mock(EmbarqueUsuarioPort.class);
        auditoria = mock(AuditEventPublisherPort.class);
        when(consulta.porId(ORG, EMB)).thenReturn(Optional.of(mock(EmbarqueLinha.class)));
        service = new EmbarqueAuditoriaService(historico, consulta, usuarios, auditoria, new ObjectMapper());
    }

    @AfterEach
    void tearDown() {
        OrganizationContextHolder.clear();
    }

    private static HistoricoAlteracao reg(UUID user, String action, String json) {
        return new HistoricoAlteracao(UUID.randomUUID(), ORG, Tipo.EMBARQUE, EMB, user, action, json,
                OffsetDateTime.parse("2025-01-02T10:00:00Z"));
    }

    @Test
    void listaComNomeRealENuloParaDesconhecido() {
        when(historico.listar(Tipo.EMBARQUE, EMB, 0, 50)).thenReturn(new Pagina(List.of(
                reg(USER, "ATUALIZADO", "{\"status\":{\"de\":\"A\",\"para\":\"B\"}}"),
                reg(OUTRO, "CRIADO", "{}")), 2, 0, 50));
        when(usuarios.nomes(any())).thenReturn(Map.of(USER, "Maria Silva"));

        var p = service.listar(EMB, null, null);

        assertEquals(2, p.total());
        assertEquals("Maria Silva", p.items().get(0).userName());
        assertEquals(Map.of("de", "A", "para", "B"), p.items().get(0).changedFields().get("status"));
        assertNull(p.items().get(1).userName());
    }

    @Test
    void estadoVazioDevolveListaVazia() {
        when(historico.listar(Tipo.EMBARQUE, EMB, 0, 50)).thenReturn(new Pagina(List.of(), 0, 0, 50));
        when(usuarios.nomes(any())).thenReturn(Map.of());

        assertTrue(service.listar(EMB, 0, 50).items().isEmpty());
    }

    @Test
    void embarqueInexistenteGera404() {
        when(consulta.porId(eq(ORG), any())).thenReturn(Optional.empty());
        assertThrows(LogisticsException.class, () -> service.listar(UUID.randomUUID(), 0, 50));
    }

    @Test
    void csvTemBomNeutralizaFormulaERegistraExportacao() {
        when(historico.listar(Tipo.EMBARQUE, EMB, 0, 500)).thenReturn(new Pagina(List.of(
                reg(USER, "ATUALIZADO", "{\"a\":1}")), 1, 0, 500));
        when(usuarios.nomes(any())).thenReturn(Map.of(USER, "=cmd"));

        String csv = new String(service.csv(EMB), StandardCharsets.UTF_8);

        assertTrue(csv.startsWith("\uFEFFData/hora;Usuário;Ação;Campos alterados\r\n"));
        assertTrue(csv.contains(";'=cmd;ATUALIZADO;"));
        verify(auditoria).publicar(ORG, USER, "EMBARQUE_EXPORT_AUDITORIA_CSV", "EMBARQUE", EMB.toString());
    }
}
