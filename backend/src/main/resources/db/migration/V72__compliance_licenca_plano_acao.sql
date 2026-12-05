-- V72__compliance_licenca_plano_acao.sql
-- Planos de acao de uma licenca e suas evidencias (arquivos no Servico_Armazenamento, chave GCS).
CREATE TABLE IF NOT EXISTS licenca_plano_acao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  licenca_id uuid NOT NULL REFERENCES licenca(id) ON DELETE CASCADE,
  titulo text NOT NULL,
  descricao text,
  responsavel_id uuid NOT NULL,
  prazo date NOT NULL,
  prioridade text NOT NULL DEFAULT 'MEDIA',
  status text NOT NULL DEFAULT 'ABERTO',
  version bigint NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid,
  CONSTRAINT ck_licenca_plano_acao_prioridade CHECK (prioridade IN ('BAIXA','MEDIA','ALTA','CRITICA')),
  CONSTRAINT ck_licenca_plano_acao_status CHECK (status IN ('ABERTO','EM_ANDAMENTO','CONCLUIDO','CANCELADO'))
);
CREATE INDEX IF NOT EXISTS idx_licenca_plano_acao_licenca ON licenca_plano_acao (organization_id, licenca_id);
CREATE TABLE IF NOT EXISTS licenca_plano_acao_evidencia (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  plano_acao_id uuid NOT NULL REFERENCES licenca_plano_acao(id) ON DELETE CASCADE,
  storage_key text NOT NULL,
  nome text NOT NULL,
  content_type text NOT NULL,
  tamanho_bytes bigint NOT NULL,
  enviado_por uuid,
  enviado_em timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_licenca_plano_acao_evidencia_plano
  ON licenca_plano_acao_evidencia (organization_id, plano_acao_id);
ALTER TABLE licenca_plano_acao ENABLE ROW LEVEL SECURITY;
ALTER TABLE licenca_plano_acao FORCE ROW LEVEL SECURITY;
CREATE POLICY licenca_plano_acao_isolation ON licenca_plano_acao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE licenca_plano_acao_evidencia ENABLE ROW LEVEL SECURITY;
ALTER TABLE licenca_plano_acao_evidencia FORCE ROW LEVEL SECURITY;
CREATE POLICY licenca_plano_acao_evidencia_isolation ON licenca_plano_acao_evidencia
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON licenca_plano_acao, licenca_plano_acao_evidencia TO eip_app;
  END IF;
END $$;
