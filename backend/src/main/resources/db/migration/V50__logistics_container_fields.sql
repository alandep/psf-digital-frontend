-- V50__logistics_container_fields.sql
-- Campos adicionais do container (lacre, pesos, data de stuffing) e unicidade do numero por embarque.
-- A tara ja existe desde a V9 (coluna tara). Colunas novas anulaveis: linhas existentes permanecem validas.
-- RLS/policies do container ja estao definidas na V9 e nao mudam.
ALTER TABLE container ADD COLUMN IF NOT EXISTS seal_number   text;
ALTER TABLE container ADD COLUMN IF NOT EXISTS gross_weight  numeric(18,3);
ALTER TABLE container ADD COLUMN IF NOT EXISTS net_weight    numeric(18,3);
ALTER TABLE container ADD COLUMN IF NOT EXISTS stuffing_date date;

-- Dados pre-existentes (seed/dev) com numero repetido no mesmo embarque violariam a constraint:
-- mantem o primeiro e sufixa os demais, sem apagar linhas.
WITH dup AS (
  SELECT id,
         row_number() OVER (PARTITION BY embarque_id, numero ORDER BY created_at, id) AS rn
  FROM container
  WHERE embarque_id IS NOT NULL AND numero IS NOT NULL
)
UPDATE container c
SET numero = c.numero || '-DUP' || dup.rn
FROM dup
WHERE c.id = dup.id AND dup.rn > 1;

-- NULLs em numero/embarque_id nao colidem (semantica padrao do PostgreSQL).
ALTER TABLE container
  ADD CONSTRAINT uq_container_embarque_numero UNIQUE (embarque_id, numero);
