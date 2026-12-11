package com.eip.modules.bi.application;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.eip.modules.bi.domain.model.CatalogoMetricas;
import com.eip.modules.bi.domain.model.Metrica;
import com.eip.modules.bi.domain.model.MetricaInvalidaException;
import com.eip.modules.bi.domain.model.ParametroMetrica;
import com.eip.modules.bi.domain.port.in.ConsultarMetricasUseCase;

/**
 * Fonte unica do Catalogo_Metricas fechado. Resolve codigos e valida parametros antes de
 * qualquer delegacao a uma Funcao_Canonica; nao executa consulta nem aceita SQL, expressao ou
 * nome de coluna do cliente.
 */
@Service
public class MetricaCatalogService implements ConsultarMetricasUseCase {

    /** Tamanho maximo do filtro de pais (codigo ou nome). */
    static final int PAIS_MAX = 60;

    @Override
    public List<Metrica> listar() {
        return CatalogoMetricas.METRICAS;
    }

    @Override
    public Metrica porCodigo(String metricCode) {
        return CatalogoMetricas.porCodigo(metricCode)
                .orElseThrow(() -> MetricaInvalidaException.metricaDesconhecida(metricCode));
    }

    @Override
    public Metrica validar(String metricCode, Map<String, String> parametros) {
        Metrica metrica = porCodigo(metricCode);
        if (parametros == null || parametros.isEmpty()) {
            return metrica;
        }
        LocalDate inicio = null;
        LocalDate fim = null;
        for (Map.Entry<String, String> e : parametros.entrySet()) {
            String chave = e.getKey();
            String valor = e.getValue() == null ? "" : e.getValue().strip();
            ParametroMetrica parametro = ParametroMetrica.porChave(chave)
                    .filter(metrica::aceita)
                    .orElseThrow(() -> MetricaInvalidaException.parametro(chave,
                            "parametro nao aceito pela metrica " + metrica.codigo()));
            if (valor.isEmpty()) {
                continue;
            }
            switch (parametro) {
                case PERIODO_INICIO -> inicio = data(chave, valor);
                case PERIODO_FIM -> fim = data(chave, valor);
                case PAIS -> pais(chave, valor);
                case PRODUTO_ID, CLIENTE_ID -> uuid(chave, valor);
            }
        }
        if (inicio != null && fim != null && fim.isBefore(inicio)) {
            throw MetricaInvalidaException.parametro(ParametroMetrica.PERIODO_FIM.chave(),
                    "fim do periodo anterior ao inicio");
        }
        return metrica;
    }

    private static LocalDate data(String chave, String valor) {
        try {
            return LocalDate.parse(valor);
        } catch (DateTimeParseException ex) {
            throw MetricaInvalidaException.parametro(chave, "data invalida, use aaaa-MM-dd");
        }
    }

    private static void uuid(String chave, String valor) {
        try {
            UUID.fromString(valor);
        } catch (IllegalArgumentException ex) {
            throw MetricaInvalidaException.parametro(chave, "identificador invalido");
        }
    }

    private static void pais(String chave, String valor) {
        if (valor.length() > PAIS_MAX || valor.chars().anyMatch(Character::isISOControl)) {
            throw MetricaInvalidaException.parametro(chave, "pais invalido");
        }
    }
}
