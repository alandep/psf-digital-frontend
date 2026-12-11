-- V84__compliance_screening_verificacao.sql
-- Historico append-only das verificacoes executadas para um screening (PEP, KYC, AML, SANCOES). A leitura
-- pega a mais recente por (screening_id, tipo_verificacao). eip_app so recebe SELECT/INSERT.
CREATE TABLE IF NOT EXISTS screening_verificacao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  screening_id uuid NOT NULL REFERENCES screening(id) ON DELETE CASCADE,
  tipo_verificacao text NOT NULL,
  status text NOT NULL,
  motivo text,
  verificado_em timestamptz NOT NULL DEFAULT now(),
  verificado_por uuid,
  CONSTRAINT ck_screening_verificacao_tipo CHECK (tipo_verificacao IN ('PEP','KYC','AML','SANCOES')),
  CONSTRAINT ck_screening_verificacao_status CHECK (status IN ('CONFORME','NAO_CONFORME','PENDENTE','EM_ANALISE','SINALIZADO','NAO_CONFIGURADO'))
);
CREATE INDEX IF NOT EXISTS idx_screening_verificacao_recente
  ON screening_verificacao (organization_id, screening_id, tipo_verificacao, verificado_em DESC);

ALTER TABLE screening_verificacao ENABLE ROW LEVEL SECURITY;
ALTER TABLE screening_verificacao FORCE ROW LEVEL SECURITY;
CREATE POLICY screening_verificacao_isolation ON screening_verificacao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT ON screening_verificacao TO eip_app;
  END IF;
END $$;
