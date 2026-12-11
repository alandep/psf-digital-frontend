-- V99: Configuracoes do Sistema por Tenant e detalhes da Trilha de Auditoria (registro automatico de acoes do BFF).

CREATE TABLE IF NOT EXISTS tenant_configuracao (
  organization_id uuid NOT NULL,
  chave text NOT NULL,
  valor text NOT NULL,
  updated_by uuid,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, chave)
);
ALTER TABLE tenant_configuracao ENABLE ROW LEVEL SECURITY;
ALTER TABLE tenant_configuracao FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS tenant_configuracao_isolation ON tenant_configuracao;
CREATE POLICY tenant_configuracao_isolation ON tenant_configuracao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

-- Detalhes da auditoria: metodo/rota/status HTTP, modulo, descricao legivel e navegador.
ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS http_method text;
ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS http_path text;
ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS http_status integer;
ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS modulo text;
ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS descricao text;
ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS user_agent text;
ALTER TABLE audit_event ADD COLUMN IF NOT EXISTS duracao_ms integer;
CREATE INDEX IF NOT EXISTS idx_audit_event_org_actor ON audit_event (organization_id, actor_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_security_event_org ON security_event (organization_id, occurred_at DESC);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON tenant_configuracao TO eip_app;
  END IF;
END $$;
