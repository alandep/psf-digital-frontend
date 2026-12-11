package com.eip.modules.intelligence.domain.port.out;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Leitura e operacoes de curadoria do CMS Intelligence (conteudo GLOBAL, sem RLS). */
public interface CmsCuradoriaPort {

    record Item(UUID id, String type, String title, String summary, String content, String sourceName, String sourceUrl,
            String country, String sector, String commodity, String impactLevel, boolean aiGenerated, String aiAnalysis,
            String reviewStatus, String publicationStatus, OffsetDateTime publishedAt, OffsetDateTime scheduledAt,
            OffsetDateTime createdAt, OffsetDateTime updatedAt) {
    }

    record Contagens(long coletados, long agrupados, long analisados, long publicados, long aguardandoRevisao, long agendados) {
    }

    List<Item> listar();

    Optional<Item> porId(UUID id);

    Contagens contagens();

    /** Agenda a publicacao (somente itens aprovados). */
    int agendar(UUID id, OffsetDateTime quando);

    int registrarAnalise(UUID id, String analise, String impacto);

    /** Publica os itens aprovados cujo agendamento venceu. */
    int publicarAgendados(OffsetDateTime agora);

    /** Remove da vitrine um item rejeitado que estava publicado ou agendado. */
    int retirarDaVitrine(UUID id);
}
