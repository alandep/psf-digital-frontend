-- V75__compliance_licenca_consulta_oficial.sql
-- Cache da consulta oficial somente leitura (LPCO) por licenca; TTL de 5 minutos aplicado pela aplicacao.
-- Mesmo padrao de embarque_regulatory_status (V55).
CREATE TABLE IF NOT EXISTS licenca_consulta_oficial (
  licenca_id uuid PRIMARY KEY REFERENCES licenca(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  fonte text,
  ambiente text,
  queried_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_licenca_consulta_oficial_org ON licenca_consulta_oficial (organization_id);
ALTER TABLE licenca_consulta_oficial ENABLE ROW LEVEL SECURITY;
ALTER TABLE licenca_consulta_oficial FORCE ROW LEVEL SECURITY;
CREATE POLICY licenca_consulta_oficial_isolation ON licenca_consulta_oficial
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON licenca_consulta_oficial TO eip_app;
  END IF;
END $$;
