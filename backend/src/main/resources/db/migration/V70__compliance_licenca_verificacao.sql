-- V70__compliance_licenca_verificacao.sql
-- Historico append-only das verificacoes de compliance de uma licenca (Formula F8). A leitura pega a mais
-- recente por (licenca_id, tipo). eip_app so recebe SELECT/INSERT.
CREATE TABLE IF NOT EXISTS licenca_verificacao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  licenca_id uuid NOT NULL REFERENCES licenca(id) ON DELETE CASCADE,
  tipo text NOT NULL,
  status text NOT NULL,
  aplicavel boolean NOT NULL DEFAULT true,
  pontuacao_risco integer NOT NULL DEFAULT 0,
  origem jsonb NOT NULL DEFAULT '[]'::jsonb,
  observacoes text,
  verificado_em timestamptz NOT NULL DEFAULT now(),
  verificado_por uuid,
  CONSTRAINT ck_licenca_verificacao_tipo CHECK (tipo IN ('DOCUMENTACAO','VALIDADE','DADOS_OBRIGATORIOS','EXIGENCIAS_PAIS','RESTRICOES','STATUS_OFICIAL')),
  CONSTRAINT ck_licenca_verificacao_status CHECK (status IN ('CONFORME','NAO_CONFORME','PENDENTE','EM_ANALISE')),
  CONSTRAINT ck_licenca_verificacao_pontuacao CHECK (pontuacao_risco BETWEEN 0 AND 100)
);
CREATE INDEX IF NOT EXISTS idx_licenca_verificacao_recente
  ON licenca_verificacao (organization_id, licenca_id, tipo, verificado_em DESC);
ALTER TABLE licenca_verificacao ENABLE ROW LEVEL SECURITY;
ALTER TABLE licenca_verificacao FORCE ROW LEVEL SECURITY;
CREATE POLICY licenca_verificacao_isolation ON licenca_verificacao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT ON licenca_verificacao TO eip_app;
  END IF;
END $$;
