-- V74__compliance_licenca_timeline_evento.sql
-- Timeline_Licenca: eventos append-only (cadastro, renovacao, verificacoes, anexos, divergencia oficial...).
-- origem = 'EIP' ou o nome do orgao regulador. eip_app so recebe SELECT/INSERT.
CREATE TABLE IF NOT EXISTS licenca_timeline_evento (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  licenca_id uuid NOT NULL REFERENCES licenca(id) ON DELETE CASCADE,
  evento text NOT NULL,
  ocorrido_em timestamptz NOT NULL DEFAULT now(),
  usuario_id uuid,
  origem text NOT NULL DEFAULT 'EIP',
  detalhes jsonb NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX IF NOT EXISTS idx_licenca_timeline_evento_licenca
  ON licenca_timeline_evento (organization_id, licenca_id, ocorrido_em DESC);
ALTER TABLE licenca_timeline_evento ENABLE ROW LEVEL SECURITY;
ALTER TABLE licenca_timeline_evento FORCE ROW LEVEL SECURITY;
CREATE POLICY licenca_timeline_evento_isolation ON licenca_timeline_evento
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT ON licenca_timeline_evento TO eip_app;
  END IF;
END $$;
