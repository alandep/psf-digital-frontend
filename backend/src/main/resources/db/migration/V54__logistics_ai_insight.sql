-- V54: cache de insights de IA (por hash dos indicadores) de embarques, portos e transportadoras.
-- Mesma forma de bill_of_lading_ai_insight (V48).

CREATE TABLE IF NOT EXISTS embarque_ai_insight (
  embarque_id uuid PRIMARY KEY REFERENCES embarque(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_embarque_ai_insight_org ON embarque_ai_insight (organization_id);

CREATE TABLE IF NOT EXISTS porto_ai_insight (
  porto_id uuid PRIMARY KEY REFERENCES porto(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_porto_ai_insight_org ON porto_ai_insight (organization_id);

CREATE TABLE IF NOT EXISTS transportadora_ai_insight (
  transportadora_id uuid PRIMARY KEY REFERENCES transportadora(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_transportadora_ai_insight_org ON transportadora_ai_insight (organization_id);

ALTER TABLE embarque_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE embarque_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY embarque_ai_insight_isolation ON embarque_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE porto_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE porto_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY porto_ai_insight_isolation ON porto_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE transportadora_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE transportadora_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY transportadora_ai_insight_isolation ON transportadora_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON embarque_ai_insight, porto_ai_insight,
      transportadora_ai_insight TO eip_app;
  END IF;
END $$;
