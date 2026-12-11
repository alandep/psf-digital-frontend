-- V80__compliance_regulamentacao_historico.sql
-- Historico_Alteracoes da regulamentacao: append-only (cadastro, edicao campo a campo, analise de impacto, anexos).
-- eip_app so recebe SELECT/INSERT. Mesmo padrao de licenca_timeline_evento (V74).
CREATE TABLE IF NOT EXISTS regulamentacao_historico (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  regulamentacao_id uuid NOT NULL REFERENCES regulamentacao(id) ON DELETE CASCADE,
  evento text NOT NULL,
  campo text,
  valor_anterior text,
  valor_novo text,
  usuario_id uuid,
  ocorrido_em timestamptz NOT NULL DEFAULT now(),
  detalhes jsonb NOT NULL DEFAULT '{}'::jsonb
);
CREATE INDEX IF NOT EXISTS idx_regulamentacao_historico_reg
  ON regulamentacao_historico (organization_id, regulamentacao_id, ocorrido_em DESC);
CREATE INDEX IF NOT EXISTS idx_regulamentacao_historico_org_data
  ON regulamentacao_historico (organization_id, ocorrido_em DESC);
ALTER TABLE regulamentacao_historico ENABLE ROW LEVEL SECURITY;
ALTER TABLE regulamentacao_historico FORCE ROW LEVEL SECURITY;
CREATE POLICY regulamentacao_historico_isolation ON regulamentacao_historico
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT ON regulamentacao_historico TO eip_app;
  END IF;
END $$;
