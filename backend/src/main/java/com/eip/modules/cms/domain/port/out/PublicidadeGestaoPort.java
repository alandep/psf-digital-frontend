package com.eip.modules.cms.domain.port.out;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Anunciantes e campanhas (GLOBAL, sem RLS) com criativo, precificacao e contadores de entrega. */
public interface PublicidadeGestaoPort {

    record Anunciante(UUID id, String razaoSocial, String nomeFantasia, String cnpj, String site, String contatoNome,
            String contatoEmail, String contatoTelefone, String status, OffsetDateTime criadoEm) {
    }

    record Campanha(UUID id, UUID anuncianteId, String anunciante, String nome, String posicionamento, LocalDate inicio, LocalDate fim,
            String status, String urlDestino, String titulo, String descricao, String cta, String modelo, BigDecimal precoUnitario,
            long impressoes, long cliques, OffsetDateTime atualizadoEm) {
    }

    record DadosAnunciante(String razaoSocial, String nomeFantasia, String cnpj, String site, String contatoNome, String contatoEmail,
            String contatoTelefone) {
    }

    record DadosCampanha(UUID anuncianteId, String nome, String posicionamento, LocalDate inicio, LocalDate fim, String urlDestino,
            String titulo, String descricao, String cta, String modelo, BigDecimal precoUnitario) {
    }

    record Anuncio(UUID id, String anunciante, String titulo, String descricao, String cta) {
    }

    List<Anunciante> anunciantes();

    Optional<Anunciante> anunciante(UUID id);

    boolean cnpjEmUso(String cnpj, UUID ignorar);

    UUID inserirAnunciante(DadosAnunciante d);

    void atualizarAnunciante(UUID id, DadosAnunciante d);

    void statusAnunciante(UUID id, String status);

    List<Campanha> campanhas();

    Optional<Campanha> campanha(UUID id);

    UUID inserirCampanha(DadosCampanha d);

    void atualizarCampanha(UUID id, DadosCampanha d);

    /** Muda o status somente se o atual estiver entre {@code de}; devolve as linhas alteradas. */
    int transicao(UUID id, List<String> de, String para);

    /** Campanha ativa para o posicionamento hoje (menos impressoes primeiro). */
    Optional<Anuncio> proximoAnuncio(String posicionamento, LocalDate hoje);

    void registrarImpressao(UUID id);

    /** Incrementa cliques de campanha ativa e devolve a URL de destino. */
    Optional<String> registrarClique(UUID id);

    int encerrarVencidas(LocalDate hoje);
}
