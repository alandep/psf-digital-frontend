-- V63: ETA original do embarque (primeiro ETA informado). Requisitos 3.4, 3.5.
-- Anulavel: sem historico fica nulo e a tela mostra Sem_Dados. O servico grava o valor uma unica vez.
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS eta_original date;

-- Carga retroativa: primeiro registro do historico (por data) que informa um ETA. O historico guarda o ETA como
-- valor simples (CRIACAO) ou como {"de":..., "para":...} (EDICAO).
UPDATE embarque e
   SET eta_original = h.valor
  FROM (
    SELECT DISTINCT ON (entity_id) entity_id,
           CASE WHEN jsonb_typeof(changed_fields -> 'eta') = 'object'
                THEN NULLIF(changed_fields -> 'eta' ->> 'para', '')
                ELSE NULLIF(changed_fields ->> 'eta', '') END::date AS valor
      FROM logistics_historico_alteracao
     WHERE entity_type = 'EMBARQUE'
       AND changed_fields ? 'eta'
       AND CASE WHEN jsonb_typeof(changed_fields -> 'eta') = 'object'
                THEN NULLIF(changed_fields -> 'eta' ->> 'para', '')
                ELSE NULLIF(changed_fields ->> 'eta', '') END ~ '^\d{4}-\d{2}-\d{2}$'
     ORDER BY entity_id, created_at ASC
  ) h
 WHERE e.id = h.entity_id AND e.eta_original IS NULL AND h.valor IS NOT NULL;
