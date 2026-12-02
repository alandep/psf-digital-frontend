-- V44__customs_re.sql
-- RE (Registro de Exportacao legado), modulo customs. Ver docs/re-contract.md, secao B.
-- Todas as tabelas sao tenant-scoped (RLS ENABLE + FORCE, mesmo padrao da V42).
CREATE TABLE IF NOT EXISTS re_record (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  re_number text NOT NULL,
  status text NOT NULL DEFAULT 'PENDENTE',
  exporter_name text,
  exporter_cnpj text,
  client_name text,
  destination_country text,
  incoterm text,
  port_origin text,
  transport_mode text,
  operation_nature text,
  currency text NOT NULL DEFAULT 'USD',
  total_value numeric(18,2) NOT NULL DEFAULT 0,
  original_source text NOT NULL DEFAULT 'MANUAL',
  original_date date,
  migration_score integer,
  consistency_score integer,
  linked_due_id uuid,
  linked_export_id uuid,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  imported_at timestamptz,
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ux_re_number UNIQUE (organization_id, re_number),
  CONSTRAINT ck_re_status CHECK (status IN ('IMPORTADO','VALIDADO','DIVERGENTE','PENDENTE','CONVERTIDO','ARQUIVADO')),
  CONSTRAINT ck_re_source CHECK (original_source IN ('ARQUIVO_ERP','DOCUMENTO_OCR','MANUAL')),
  CONSTRAINT ck_re_migration_score CHECK (migration_score IS NULL OR migration_score BETWEEN 0 AND 100),
  CONSTRAINT ck_re_consistency_score CHECK (consistency_score IS NULL OR consistency_score BETWEEN 0 AND 100)
);
CREATE INDEX IF NOT EXISTS idx_re_org_status ON re_record (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_re_org_created ON re_record (organization_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_re_org_due ON re_record (organization_id, linked_due_id);

CREATE TABLE IF NOT EXISTS re_item (
  id uuid PRIMARY KEY,
  re_id uuid NOT NULL REFERENCES re_record(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  position integer NOT NULL DEFAULT 0,
  product_name text,
  ncm text,
  quantity numeric(18,3) NOT NULL DEFAULT 0,
  unit text,
  value numeric(18,2) NOT NULL DEFAULT 0,
  net_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  gross_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  lot text
);
CREATE INDEX IF NOT EXISTS idx_re_item_re ON re_item (organization_id, re_id);

CREATE TABLE IF NOT EXISTS re_document (
  id uuid PRIMARY KEY,
  re_id uuid NOT NULL REFERENCES re_record(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  doc_type text NOT NULL,
  doc_number text,
  status text NOT NULL DEFAULT 'PENDING',
  issue_date date,
  storage_key text,
  ocr_summary jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_re_document_status CHECK (status IN ('VALID','EXPIRED','PENDING','CONVERTED'))
);
CREATE INDEX IF NOT EXISTS idx_re_document_re ON re_document (organization_id, re_id);

CREATE TABLE IF NOT EXISTS re_event (
  id uuid PRIMARY KEY,
  re_id uuid NOT NULL REFERENCES re_record(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  event text NOT NULL,
  details text,
  integration text NOT NULL DEFAULT 'EIP',
  user_id uuid,
  user_name text,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_re_event_re ON re_event (organization_id, re_id, created_at);

CREATE TABLE IF NOT EXISTS re_ai_insight (
  re_id uuid PRIMARY KEY REFERENCES re_record(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_re_ai_insight_org ON re_ai_insight (organization_id);

ALTER TABLE re_record ENABLE ROW LEVEL SECURITY;
ALTER TABLE re_record FORCE ROW LEVEL SECURITY;
CREATE POLICY re_record_isolation ON re_record
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE re_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE re_item FORCE ROW LEVEL SECURITY;
CREATE POLICY re_item_isolation ON re_item
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE re_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE re_document FORCE ROW LEVEL SECURITY;
CREATE POLICY re_document_isolation ON re_document
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE re_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE re_event FORCE ROW LEVEL SECURITY;
CREATE POLICY re_event_isolation ON re_event
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE re_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE re_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY re_ai_insight_isolation ON re_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON re_record, re_item, re_document, re_event, re_ai_insight TO eip_app;
  END IF;
END $$;
