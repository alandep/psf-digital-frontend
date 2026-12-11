-- V89__compliance_sancoes_arquivo.sql
-- CSV original importado para uma lista de sancoes, guardado no Servico_Armazenamento.
-- Mesmo padrao de licenca_documento (V73), sem estado de OCR (o arquivo e CSV).
CREATE TABLE IF NOT EXISTS sancoes_arquivo (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  lista_id uuid NOT NULL REFERENCES lista_sancoes(id) ON DELETE CASCADE,
  storage_key text NOT NULL,
  nome text NOT NULL,
  content_type text NOT NULL,
  tamanho_bytes bigint NOT NULL,
  hash_sha256 text NOT NULL,
  linhas_importadas integer NOT NULL DEFAULT 0,
  linhas_rejeitadas integer NOT NULL DEFAULT 0,
  enviado_por uuid,
  enviado_em timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_sancoes_arquivo_lista
  ON sancoes_arquivo (organization_id, lista_id, enviado_em DESC);
ALTER TABLE sancoes_arquivo ENABLE ROW LEVEL SECURITY;
ALTER TABLE sancoes_arquivo FORCE ROW LEVEL SECURITY;
CREATE POLICY sancoes_arquivo_isolation ON sancoes_arquivo
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON sancoes_arquivo TO eip_app;
  END IF;
END $$;
