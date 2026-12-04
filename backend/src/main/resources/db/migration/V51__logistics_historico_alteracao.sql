-- V51__logistics_historico_alteracao.sql
-- Historico de alteracoes (append-only) de embarques, portos e transportadoras do modulo logistics.
-- Tabela tenant-scoped com RLS ENABLE + FORCE (mesmo padrao da V47/V48). eip_app so recebe SELECT/INSERT.
CREATE TABLE IF NOT EXISTS logistics_historico_alteracao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  entity_type text NOT NULL,
  entity_id uuid NOT NULL,
  user_id uuid,
  action text NOT NULL,
  changed_fields jsonb NOT NULL DEFAULT '{}'::jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_logistics_historico_entity_type CHECK (entity_type IN ('EMBARQUE','PORTO','TRANSPORTADORA'))
);
CREATE INDEX IF NOT EXISTS idx_logistics_historico_entity
  ON logistics_historico_alteracao (organization_id, entity_type, entity_id, created_at DESC);

ALTER TABLE logistics_historico_alteracao ENABLE ROW LEVEL SECURITY;
ALTER TABLE logistics_historico_alteracao FORCE ROW LEVEL SECURITY;
CREATE POLICY logistics_historico_alteracao_isolation ON logistics_historico_alteracao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT ON logistics_historico_alteracao TO eip_app;
  END IF;
END $$;
