package com.eip.modules.customs.api;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Leitura (somente consulta) do numero, do status e da vigencia dos documentos aduaneiros
 * vinculados a embarques. O chamador informa a chave de correlacao (normalmente o id do
 * embarque), o tipo e o id do documento; documentos de outro Tenant ou inexistentes nao retornam
 * (RLS + filtro de organizacao).
 */
public interface DocumentosEmbarquePort {

    /** Tipos de documento; os nomes sao os valores de fio de {@code PortoDocumento.kind}. */
    enum Tipo { DUE, RE, INVOICE, PACKING_LIST, BL, CERTIFICADO }

    /** Pedido: documento {@code documentoId} do tipo {@code tipo}, correlacionado por {@code chave}. */
    record Referencia(UUID chave, Tipo tipo, UUID documentoId) {
    }

    /**
     * Documento encontrado; {@code numero} e {@code status} sao os do modulo Customs e
     * {@code vigencia} e a data de validade quando o tipo tem uma (hoje so o certificado; nula nos
     * demais).
     */
    record Documento(UUID chave, Tipo tipo, String numero, String status, LocalDate vigencia) {

        public Documento(UUID chave, Tipo tipo, String numero, String status) {
            this(chave, tipo, numero, status, null);
        }
    }

    List<Documento> consultar(UUID org, Collection<Referencia> referencias);
}
