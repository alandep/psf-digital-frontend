-- V52__logistics_porto_infra.sql
-- Estende o cadastro de portos (porto, V9) com infraestrutura, operacao e servicos.
-- Todas as colunas novas sao anulaveis (o seed e os registros existentes continuam validos).
-- O porto de referencia global (porto_referencia, V43) e apenas referenciado, nunca duplicado.
-- RLS, FORCE RLS e grants da tabela porto ja existem (V4/V9) e cobrem as colunas novas.
ALTER TABLE porto
  ADD COLUMN IF NOT EXISTS porto_referencia_id text,
  ADD COLUMN IF NOT EXISTS unlocode text,
  ADD COLUMN IF NOT EXISTS city text,
  ADD COLUMN IF NOT EXISTS latitude numeric(9,6),
  ADD COLUMN IF NOT EXISTS longitude numeric(9,6),
  ADD COLUMN IF NOT EXISTS type text,
  ADD COLUMN IF NOT EXISTS operator text,
  ADD COLUMN IF NOT EXISTS annual_capacity bigint,
  ADD COLUMN IF NOT EXISTS operational_status text,
  ADD COLUMN IF NOT EXISTS operating_hours text,
  ADD COLUMN IF NOT EXISTS berths_count integer,
  ADD COLUMN IF NOT EXISTS max_draft numeric(6,2),
  ADD COLUMN IF NOT EXISTS storage_capacity bigint,
  ADD COLUMN IF NOT EXISTS silos_count integer,
  ADD COLUMN IF NOT EXISTS warehouses_count integer,
  ADD COLUMN IF NOT EXISTS container_yard_capacity integer,
  ADD COLUMN IF NOT EXISTS equipment jsonb,
  ADD COLUMN IF NOT EXISTS daily_throughput integer,
  ADD COLUMN IF NOT EXISTS modals_served text[],
  ADD COLUMN IF NOT EXISTS customs_services text[],
  ADD COLUMN IF NOT EXISTS created_by uuid,
  ADD COLUMN IF NOT EXISTS updated_by uuid,
  ADD COLUMN IF NOT EXISTS updated_at timestamptz;

DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_porto_porto_referencia') THEN
    ALTER TABLE porto
      ADD CONSTRAINT fk_porto_porto_referencia
      FOREIGN KEY (porto_referencia_id) REFERENCES porto_referencia (codigo) ON DELETE SET NULL;
  END IF;
END $$;

-- UN/LOCODE unico por tenant; portos sem UN/LOCODE (ex.: seed da V9) nao conflitam.
CREATE UNIQUE INDEX IF NOT EXISTS ux_porto_unlocode
  ON porto (organization_id, unlocode)
  WHERE unlocode IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_porto_referencia_id
  ON porto (porto_referencia_id)
  WHERE porto_referencia_id IS NOT NULL;
