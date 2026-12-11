-- V81__compliance_regulamentacao_arquivo.sql
-- Anexos da regulamentacao (PDF da norma) no Servico_Armazenamento, com estado e sugestoes de OCR.
-- Mesma forma de licenca_documento (V73 + V77).
CREATE TABLE IF NOT EXISTS regulamentacao_arquivo (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  regulamentacao_id uuid NOT NULL REFERENCES regulamentacao(id) ON DELETE CASCADE,
  storage_key text NOT NULL,
  storage_uri text,
  nome text NOT NULL,
  content_type text NOT NULL,
  tamanho_bytes bigint NOT NULL,
  ocr_status text NOT NULL DEFAULT 'NAO_EXECUTADO',
  ocr_sugestoes jsonb,
  enviado_por uuid,
  enviado_em timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_regulamentacao_arquivo_ocr_status CHECK (ocr_status IN ('NAO_EXECUTADO','CONCLUIDO','FALHA','SEM_FRANQUIA'))
);
CREATE INDEX IF NOT EXISTS idx_regulamentacao_arquivo_reg ON regulamentacao_arquivo (organization_id, regulamentacao_id);
ALTER TABLE regulamentacao_arquivo ENABLE ROW LEVEL SECURITY;
ALTER TABLE regulamentacao_arquivo FORCE ROW LEVEL SECURITY;
CREATE POLICY regulamentacao_arquivo_isolation ON regulamentacao_arquivo
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON regulamentacao_arquivo TO eip_app;
  END IF;
END $$;
