-- V64: cache de insight de IA do navio (mesma forma de embarque_ai_insight, V54). Requisito 3.13.
CREATE TABLE IF NOT EXISTS navio_ai_insight (
  navio_id uuid PRIMARY KEY REFERENCES navio(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_navio_ai_insight_org ON navio_ai_insight (organization_id);

ALTER TABLE navio_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE navio_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY navio_ai_insight_isolation ON navio_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON navio_ai_insight TO eip_app;
  END IF;
END $$;
