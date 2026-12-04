-- V55: cache de consulta regulatoria (DUE/LPCO/PTAX) por embarque, TTL de 5 minutos aplicado pela aplicacao.

CREATE TABLE IF NOT EXISTS embarque_regulatory_status (
  embarque_id uuid NOT NULL REFERENCES embarque(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  kind text NOT NULL,
  payload jsonb NOT NULL,
  source text,
  queried_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (embarque_id, kind),
  CONSTRAINT ck_embarque_regulatory_status_kind CHECK (kind IN ('DUE', 'LPCO', 'PTAX'))
);
CREATE INDEX IF NOT EXISTS idx_embarque_regulatory_status_org ON embarque_regulatory_status (organization_id);

ALTER TABLE embarque_regulatory_status ENABLE ROW LEVEL SECURITY;
ALTER TABLE embarque_regulatory_status FORCE ROW LEVEL SECURITY;
CREATE POLICY embarque_regulatory_status_isolation ON embarque_regulatory_status
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON embarque_regulatory_status TO eip_app;
  END IF;
END $$;
