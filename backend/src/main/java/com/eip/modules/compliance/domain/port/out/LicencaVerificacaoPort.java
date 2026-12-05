package com.eip.modules.compliance.domain.port.out;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.eip.modules.compliance.domain.model.VerificacaoStatus;
import com.eip.modules.compliance.domain.model.VerificacaoTipo;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Origem;
import com.eip.modules.compliance.domain.motor.MotorCompliance.RestricaoRegulatoria;
import com.eip.modules.compliance.domain.motor.MotorCompliance.Verificacao;

/**
 * Outbound port das entradas e do historico das verificacoes de uma licenca: documentos anexados,
 * restricoes regulatorias e {@code licenca_verificacao} (V70, append-only).
 */
public interface LicencaVerificacaoPort {

    /** Verificacao persistida (a mais recente de um tipo). */
    record Registro(VerificacaoTipo tipo, VerificacaoStatus status, boolean aplicavel, int pontuacaoRisco,
            List<Origem> origens, String observacoes, Instant verificadoEm, UUID verificadoPor) {
    }

    /** Quantidade de documentos anexados a licenca (V73). */
    int contarDocumentos(UUID organizationId, UUID licencaId);

    /**
     * Restricoes regulatorias do pais e do produto (qualquer vigencia; o Motor_Compliance filtra a
     * vigencia pela data de consulta).
     */
    List<RestricaoRegulatoria> restricoesPara(UUID organizationId, String paisCodigo, UUID productId);

    /** Verificacao mais recente por tipo. */
    Map<VerificacaoTipo, Registro> ultimasPorTipo(UUID organizationId, UUID licencaId);

    /** Acrescenta uma linha por verificacao (nunca atualiza nem apaga). */
    void inserir(UUID organizationId, UUID licencaId, UUID usuarioId, List<Verificacao> verificacoes, Instant em);
}