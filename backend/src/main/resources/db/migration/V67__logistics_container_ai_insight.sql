-- V67: cache de insight de IA do container (por hash dos indicadores). Mesma forma de V54/V64.
CREATE TABLE IF NOT EXISTS container_ai_insight (
  container_id uuid PRIMARY KEY REFERENCES container(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_container_ai_insight_org ON container_ai_insight (organization_id);
ALTER TABLE container_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE container_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY container_ai_insight_isolation ON container_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON container_ai_insight TO eip_app;
  END IF;
END $$;
