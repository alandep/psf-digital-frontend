package com.eip.modules.reference.domain.port.in;

import java.util.List;

/** Porta de entrada: cadastros de referência (portos, incoterms, modais, unidades, moedas). */
public interface ConsultarReferenciasUseCase {

    /**
     * Lista portos de referência (globais) unidos aos portos da organização atual.
     *
     * @param tipo ORIGEM ou DESTINO (opcional; AMBOS sempre entra)
     * @param pais ISO2 (opcional)
     * @param q    busca por nome/código, sem diferenciar acentos (opcional)
     */
    List<PortoView> portos(String tipo, String pais, String q);

    List<ItemView> incoterms();

    List<ItemView> modais();

    List<ItemView> unidades();

    List<ItemView> moedas();

    /** Orgaos reguladores (globais e do Tenant atual) no formato de combo. */
    List<RefOptionView> orgaosReguladores();

    /** Opcao de combo ({@code value} = id do orgao, {@code nome}, {@code codigo} = sigla). */
    /** {@code pais}: ISO alpha-2 do orgao, quando houver (filtro por pais no frontend). */
    record RefOptionView(String value, String nome, String codigo, String pais) {}

    /** Porto. {@code origem}: REFERENCIA ou EMPRESA. */
    record PortoView(String codigo, String nome, String pais, String modal, String origem) {}

    /** Item simples de combo. */
    record ItemView(String codigo, String descricao) {}
}
