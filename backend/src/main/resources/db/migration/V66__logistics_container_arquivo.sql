-- V66: anexos do container (PDF/PNG/JPEG no object storage) e o resultado do OCR por arquivo.
-- Requisito 22.1. Mesmo padrao de RLS e grants da V59 (embarque_arquivo).
CREATE TABLE IF NOT EXISTS container_arquivo (
  id uuid PRIMARY KEY,
  container_id uuid NOT NULL REFERENCES container(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  doc_kind varchar(40) NOT NULL,
  file_name varchar(200) NOT NULL,
  mime varchar(100) NOT NULL,
  size_bytes bigint NOT NULL CHECK (size_bytes >= 0),
  storage_key text NOT NULL,
  storage_uri text,  -- URI devolvida pelo upload (gs://bucket/key); o OCR le o binario por ela
  ocr_json jsonb,
  uploaded_by uuid,
  uploaded_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_container_arquivo_container ON container_arquivo (organization_id, container_id, uploaded_at);
ALTER TABLE container_arquivo ENABLE ROW LEVEL SECURITY;
ALTER TABLE container_arquivo FORCE ROW LEVEL SECURITY;
CREATE POLICY container_arquivo_isolation ON container_arquivo
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON container_arquivo TO eip_app;
  END IF;
END $$;
