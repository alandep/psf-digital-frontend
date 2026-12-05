package com.eip.modules.compliance.adapter.in.bff;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.eip.modules.compliance.adapter.in.bff.dto.licenca.OpcaoDTO;
import com.eip.modules.compliance.application.LicencaApplicationService;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.Opcao;
import com.eip.modules.compliance.domain.port.out.LicencaGestaoPort.TipoOpcao;

class LicencaOpcoesBffControllerTest {

    private final LicencaApplicationService service = mock(LicencaApplicationService.class);
    private final LicencaOpcoesBffController controller = new LicencaOpcoesBffController(service);

    @Test
    void mapeiaCadaEndpointParaOTipoCorreto() {
        UUID id = UUID.randomUUID();
        for (TipoOpcao t : TipoOpcao.values()) {
            when(service.opcoes(t)).thenReturn(List.of(new Opcao(id, t.name())));
        }
        assertThat(controller.empresas()).containsExactly(new OpcaoDTO(id, "EMPRESA"));
        assertThat(controller.produtos()).containsExactly(new OpcaoDTO(id, "PRODUTO"));
        assertThat(controller.responsaveis()).containsExactly(new OpcaoDTO(id, "RESPONSAVEL"));
        assertThat(controller.exportacoes()).containsExactly(new OpcaoDTO(id, "EXPORTACAO"));
        assertThat(controller.contratos()).containsExactly(new OpcaoDTO(id, "EXPORTACAO"));
    }
}
