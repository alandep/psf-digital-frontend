-- V92__compliance_screening_historico_sancao_insight.sql
-- Due Diligence: Historico_Alteracoes append-only do screening (criacao, verificacoes, resolucao, escalada) e
-- evidencias de resolucao no Servico_Armazenamento. Sancoes: cache de insight de IA por verificacao (mesma forma
-- de V76/V82). Sem dados de exemplo.

CREATE TABLE IF NOT EXISTS screening_historico (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  screening_id uuid NOT NULL REFERENCES screening(id) ON DELETE CASCADE,
  evento text NOT NULL,
  detalhes jsonb NOT NULL DEFAULT '{}'::jsonb,
  usuario_id uuid,
  ocorrido_em timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_screening_historico_scr
  ON screening_historico (organization_id, screening_id, ocorrido_em DESC);
ALTER TABLE screening_historico ENABLE ROW LEVEL SECURITY;
ALTER TABLE screening_historico FORCE ROW LEVEL SECURITY;
CREATE POLICY screening_historico_isolation ON screening_historico
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

CREATE TABLE IF NOT EXISTS screening_arquivo (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  screening_id uuid NOT NULL REFERENCES screening(id) ON DELETE CASCADE,
  storage_key text NOT NULL,
  storage_uri text,
  nome text NOT NULL,
  content_type text NOT NULL,
  tamanho_bytes bigint NOT NULL,
  enviado_por uuid,
  enviado_em timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_screening_arquivo_scr ON screening_arquivo (organization_id, screening_id);
ALTER TABLE screening_arquivo ENABLE ROW LEVEL SECURITY;
ALTER TABLE screening_arquivo FORCE ROW LEVEL SECURITY;
CREATE POLICY screening_arquivo_isolation ON screening_arquivo
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

CREATE TABLE IF NOT EXISTS verificacao_sancao_ai_insight (
  verificacao_sancao_id uuid PRIMARY KEY REFERENCES verificacao_sancao(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_verificacao_sancao_ai_insight_org ON verificacao_sancao_ai_insight (organization_id);
ALTER TABLE verificacao_sancao_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE verificacao_sancao_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY verificacao_sancao_ai_insight_isolation ON verificacao_sancao_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT ON screening_historico TO eip_app;
    GRANT SELECT, INSERT, UPDATE, DELETE ON screening_arquivo TO eip_app;
    GRANT SELECT, INSERT, UPDATE, DELETE ON verificacao_sancao_ai_insight TO eip_app;
  END IF;
END $$;
