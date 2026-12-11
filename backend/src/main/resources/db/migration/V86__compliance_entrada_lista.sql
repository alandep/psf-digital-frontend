-- V86__compliance_entrada_lista.sql
-- Entradas (entidades sancionadas) de cada lista de sancoes.
-- nome_normalizado e gravado pelo Motor_Correspondencia (normalizacao com remocao de acentos e formas
-- juridicas nao e IMMUTABLE no PostgreSQL, logo nao pode ser coluna gerada). A UNIQUE impede duplicar
-- (mesma lista, nome normalizado, tipo e identificadores): a reimportacao atualiza a entrada existente.
CREATE TABLE IF NOT EXISTS entrada_lista (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  lista_id uuid NOT NULL REFERENCES lista_sancoes(id) ON DELETE CASCADE,
  nome text NOT NULL,
  nome_normalizado text NOT NULL,
  aliases text[] NOT NULL DEFAULT '{}',
  tipo text NOT NULL,
  pais_codigo text,
  identificadores text[] NOT NULL DEFAULT '{}',
  motivo text,
  data_inclusao date,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_entrada_lista_tipo CHECK (tipo IN ('PESSOA_FISICA','PESSOA_JURIDICA','EMBARCACAO','AERONAVE')),
  CONSTRAINT ck_entrada_lista_nome CHECK (length(btrim(nome)) > 0 AND length(btrim(nome_normalizado)) > 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_entrada_lista_dedup
  ON entrada_lista (organization_id, lista_id, nome_normalizado, tipo, identificadores);
CREATE INDEX IF NOT EXISTS idx_entrada_lista_lista
  ON entrada_lista (organization_id, lista_id);
CREATE INDEX IF NOT EXISTS idx_entrada_lista_nome_normalizado
  ON entrada_lista (organization_id, nome_normalizado);
CREATE INDEX IF NOT EXISTS idx_entrada_lista_identificadores
  ON entrada_lista USING gin (identificadores);
ALTER TABLE entrada_lista ENABLE ROW LEVEL SECURITY;
ALTER TABLE entrada_lista FORCE ROW LEVEL SECURITY;
CREATE POLICY entrada_lista_isolation ON entrada_lista
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON entrada_lista TO eip_app;
  END IF;
END $$;
