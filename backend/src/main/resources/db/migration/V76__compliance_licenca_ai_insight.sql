-- V76__compliance_licenca_ai_insight.sql
-- Cache de insights de IA (por hash dos indicadores calculados) da licenca. Mesma forma de V54.
CREATE TABLE IF NOT EXISTS licenca_ai_insight (
  licenca_id uuid PRIMARY KEY REFERENCES licenca(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_licenca_ai_insight_org ON licenca_ai_insight (organization_id);
ALTER TABLE licenca_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE licenca_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY licenca_ai_insight_isolation ON licenca_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON licenca_ai_insight TO eip_app;
  END IF;
END $$;
