-- V59: anexos do embarque (PDF/PNG/JPEG no object storage) e o resultado do OCR por arquivo.
-- Requisitos 8.11 e 23.x. Mesmo padrao de RLS e grants da V54.

CREATE TABLE IF NOT EXISTS embarque_arquivo (
  id uuid PRIMARY KEY,
  embarque_id uuid NOT NULL REFERENCES embarque(id) ON DELETE CASCADE,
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
CREATE INDEX IF NOT EXISTS idx_embarque_arquivo_embarque ON embarque_arquivo (organization_id, embarque_id, uploaded_at);

ALTER TABLE embarque_arquivo ENABLE ROW LEVEL SECURITY;
ALTER TABLE embarque_arquivo FORCE ROW LEVEL SECURITY;
CREATE POLICY embarque_arquivo_isolation ON embarque_arquivo
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON embarque_arquivo TO eip_app;
  END IF;
END $$;
