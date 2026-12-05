-- V62: campos do cadastro de navios (tela Navios). Todas as colunas novas sao anulaveis ou tem padrao; nenhuma
-- linha e removida. Requisitos 2.7, 3.2.
ALTER TABLE navio
  ADD COLUMN IF NOT EXISTS tipo text,
  ADD COLUMN IF NOT EXISTS capacidade numeric(18,2),
  ADD COLUMN IF NOT EXISTS unidade_capacidade text,
  ADD COLUMN IF NOT EXISTS transportadora_id uuid REFERENCES transportadora(id) ON DELETE SET NULL,
  ADD COLUMN IF NOT EXISTS proprietario text,
  ADD COLUMN IF NOT EXISTS ano_construcao integer,
  ADD COLUMN IF NOT EXISTS comprimento numeric(10,2),
  ADD COLUMN IF NOT EXISTS boca numeric(10,2),
  ADD COLUMN IF NOT EXISTS calado numeric(10,2),
  ADD COLUMN IF NOT EXISTS arqueacao_bruta numeric(14,2),
  ADD COLUMN IF NOT EXISTS porte_bruto numeric(14,2),
  ADD COLUMN IF NOT EXISTS numero_viagem text,
  ADD COLUMN IF NOT EXISTS bandeira_legado text,
  ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0,
  ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();

-- created_at ja existe desde a V9. `bandeira` passa a guardar o codigo ISO alpha-2 do pais (tabela country, V30).
-- Valor antigo sem correspondencia exata (codigo alpha-2/alpha-3 ou nome pt/en) vai para bandeira_legado.
UPDATE navio n
   SET bandeira_legado = n.bandeira,
       bandeira = NULL
 WHERE n.bandeira IS NOT NULL
   AND NOT EXISTS (
     SELECT 1 FROM country c
      WHERE c.alpha2 = upper(btrim(n.bandeira)) OR c.alpha3 = upper(btrim(n.bandeira))
         OR lower(c.name_pt) = lower(btrim(n.bandeira)) OR lower(c.name_en) = lower(btrim(n.bandeira)));

UPDATE navio n
   SET bandeira = (
     SELECT c.alpha2 FROM country c
      WHERE c.alpha2 = upper(btrim(n.bandeira)) OR c.alpha3 = upper(btrim(n.bandeira))
         OR lower(c.name_pt) = lower(btrim(n.bandeira)) OR lower(c.name_en) = lower(btrim(n.bandeira))
      ORDER BY (c.alpha2 = upper(btrim(n.bandeira))) DESC
      LIMIT 1)
 WHERE n.bandeira IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS ux_navio_org_imo ON navio (organization_id, imo) WHERE imo IS NOT NULL AND imo <> '';
CREATE INDEX IF NOT EXISTS idx_navio_org_name ON navio (organization_id, lower(name));

-- Historico de alteracoes passa a aceitar NAVIO e CONTAINER (o CHECK da V51 lista so tres tipos). Repetido na V65
-- para nao depender da ordem entre as telas.
ALTER TABLE logistics_historico_alteracao DROP CONSTRAINT IF EXISTS ck_logistics_historico_entity_type;
ALTER TABLE logistics_historico_alteracao ADD CONSTRAINT ck_logistics_historico_entity_type
  CHECK (entity_type IN ('EMBARQUE','PORTO','TRANSPORTADORA','NAVIO','CONTAINER'));
