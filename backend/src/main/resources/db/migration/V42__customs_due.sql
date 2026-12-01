-- V42__customs_due.sql
-- DU-E (Declaracao Unica de Exportacao), modulo customs. Ver docs/due-contract.md, secao 3.
-- Todas as tabelas sao tenant-scoped (RLS ENABLE + FORCE, mesmo padrao da V41).
-- RBAC da tela documentos/due vive em codigo (AccessPolicyService, prefixo documentos/), nao em tabela.
CREATE TABLE IF NOT EXISTS due_reference_sequence (
  organization_id uuid NOT NULL,
  year integer NOT NULL,
  last_value bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (organization_id, year)
);
CREATE TABLE IF NOT EXISTS due_declaration (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  export_id uuid,
  reference text NOT NULL,
  numero_oficial text,
  status text NOT NULL DEFAULT 'RASCUNHO',
  exporter_name text,
  exporter_cnpj text,
  importer_name text,
  destination_country text,
  port_origin text,
  port_destination text,
  incoterm text,
  transport_mode text,
  contract_number text,
  invoice_number text,
  currency text NOT NULL DEFAULT 'USD',
  total_value numeric(18,2) NOT NULL DEFAULT 0,
  compliance_score integer NOT NULL DEFAULT 0,
  rejection_probability integer NOT NULL DEFAULT 100,
  completion_percentage integer NOT NULL DEFAULT 0,  -- completude calculada (secao 4)
  last_siscomex_sync timestamptz,
  siscomex_snapshot jsonb,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ux_due_reference UNIQUE (organization_id, reference),
  CONSTRAINT ck_due_status CHECK (status IN ('RASCUNHO','VALIDACAO','PRONTO_ENVIO','ENVIADO','RECEBIDO',
    'EM_ANALISE','LIBERADO','AVERBADO','CONCLUIDO','REJEITADO'))
);
CREATE INDEX IF NOT EXISTS idx_due_org_status ON due_declaration (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_due_org_created ON due_declaration (organization_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_due_org_export ON due_declaration (organization_id, export_id);
CREATE TABLE IF NOT EXISTS due_item (
  id uuid PRIMARY KEY,
  due_id uuid NOT NULL REFERENCES due_declaration(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  position integer NOT NULL DEFAULT 0,
  product_name text,
  ncm text,
  quantity numeric(18,3) NOT NULL DEFAULT 0,
  unit text,
  unit_price numeric(18,4) NOT NULL DEFAULT 0,
  total_value numeric(18,2) NOT NULL DEFAULT 0,
  net_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  gross_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  lots text[] NOT NULL DEFAULT '{}'
);
CREATE INDEX IF NOT EXISTS idx_due_item_due ON due_item (organization_id, due_id);
CREATE TABLE IF NOT EXISTS due_attribute (
  id uuid PRIMARY KEY,
  due_id uuid NOT NULL REFERENCES due_declaration(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  ncm text,
  name text NOT NULL,
  value text,
  required boolean NOT NULL DEFAULT false,
  ai_suggested boolean NOT NULL DEFAULT false,
  ai_confidence integer NOT NULL DEFAULT 0,
  source text NOT NULL DEFAULT 'USUARIO',
  CONSTRAINT ck_due_attribute_source CHECK (source IN ('USUARIO','IA','OCR','SISCOMEX')),
  CONSTRAINT ck_due_attribute_conf CHECK (ai_confidence BETWEEN 0 AND 100)
);
CREATE INDEX IF NOT EXISTS idx_due_attribute_due ON due_attribute (organization_id, due_id);
CREATE TABLE IF NOT EXISTS due_document (
  id uuid PRIMARY KEY,
  due_id uuid NOT NULL REFERENCES due_declaration(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  document_id uuid,                                   -- FK logica ao modulo document
  doc_type text NOT NULL,
  doc_number text,
  issue_date date,
  status text NOT NULL DEFAULT 'PENDING',
  ocr_score integer,
  ocr_summary jsonb,
  linked_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_due_document_type CHECK (doc_type IN ('COMMERCIAL_INVOICE','PACKING_LIST','CERTIFICADO_ORIGEM',
    'CERTIFICADO_FITOSSANITARIO','BL_AWB','CONTRATO','OUTRO')),
  CONSTRAINT ck_due_document_status CHECK (status IN ('VALID','EXPIRED','PENDING','MISSING'))
);
CREATE INDEX IF NOT EXISTS idx_due_document_due ON due_document (organization_id, due_id);
CREATE TABLE IF NOT EXISTS due_event (
  id uuid PRIMARY KEY,
  due_id uuid NOT NULL REFERENCES due_declaration(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  kind text NOT NULL,                                 -- STATUS (timeline) | AUDIT
  status text,
  action text NOT NULL,
  details text,
  integration text NOT NULL DEFAULT 'EIP',            -- EIP | IA | OCR | SISCOMEX
  user_id uuid,
  user_name text,
  ip text,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_due_event_kind CHECK (kind IN ('STATUS','AUDIT')),
  CONSTRAINT ck_due_event_integration CHECK (integration IN ('EIP','IA','OCR','SISCOMEX'))
);
CREATE INDEX IF NOT EXISTS idx_due_event_due ON due_event (organization_id, due_id, created_at);
CREATE TABLE IF NOT EXISTS due_ai_insight (
  due_id uuid PRIMARY KEY REFERENCES due_declaration(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_due_ai_insight_org ON due_ai_insight (organization_id);

ALTER TABLE due_reference_sequence ENABLE ROW LEVEL SECURITY;
ALTER TABLE due_reference_sequence FORCE ROW LEVEL SECURITY;
CREATE POLICY due_reference_sequence_isolation ON due_reference_sequence
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE due_declaration ENABLE ROW LEVEL SECURITY;
ALTER TABLE due_declaration FORCE ROW LEVEL SECURITY;
CREATE POLICY due_declaration_isolation ON due_declaration
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE due_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE due_item FORCE ROW LEVEL SECURITY;
CREATE POLICY due_item_isolation ON due_item
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE due_attribute ENABLE ROW LEVEL SECURITY;
ALTER TABLE due_attribute FORCE ROW LEVEL SECURITY;
CREATE POLICY due_attribute_isolation ON due_attribute
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE due_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE due_document FORCE ROW LEVEL SECURITY;
CREATE POLICY due_document_isolation ON due_document
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE due_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE due_event FORCE ROW LEVEL SECURITY;
CREATE POLICY due_event_isolation ON due_event
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE due_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE due_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY due_ai_insight_isolation ON due_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON due_reference_sequence, due_declaration, due_item, due_attribute,
      due_document, due_event, due_ai_insight TO eip_app;
  END IF;
END $$;
