-- V47__customs_packing_list.sql
-- Packing List do modulo customs. Ver docs/packing-list-contract.md, secao 2.
-- Tabelas tenant-scoped com RLS ENABLE + FORCE (mesmo padrao da V46).
CREATE TABLE IF NOT EXISTS packing_list (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  packing_list_number text NOT NULL,
  status text NOT NULL DEFAULT 'RASCUNHO',
  invoice_id uuid REFERENCES commercial_invoice(id) ON DELETE SET NULL,
  exporter_name text,
  exporter_cnpj text,
  buyer_id uuid REFERENCES customer(id) ON DELETE SET NULL,
  buyer_name text,
  buyer_country text,
  port_origin text,
  port_destination text,
  embarque_id uuid REFERENCES embarque(id) ON DELETE SET NULL,
  issue_date date,
  observations text,
  total_packages integer NOT NULL DEFAULT 0,
  total_gross_weight numeric(18,3) NOT NULL DEFAULT 0,
  total_net_weight numeric(18,3) NOT NULL DEFAULT 0,
  total_volume_m3 numeric(18,3) NOT NULL DEFAULT 0,
  invoice_gross_weight numeric(18,3) NOT NULL DEFAULT 0,
  invoice_net_weight numeric(18,3) NOT NULL DEFAULT 0,
  weight_discrepancy_percent numeric(9,2) NOT NULL DEFAULT 0,
  completeness_score integer NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ux_packing_list_number UNIQUE (organization_id, packing_list_number),
  CONSTRAINT ck_packing_list_status CHECK (status IN ('RASCUNHO','PENDENTE_VALIDACAO','VALIDADO','APROVADO','VINCULADO_EMBARQUE','FINALIZADO')),
  CONSTRAINT ck_packing_list_score CHECK (completeness_score BETWEEN 0 AND 100)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_packing_list_invoice ON packing_list (organization_id, invoice_id) WHERE invoice_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_packing_list_org_status ON packing_list (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_packing_list_org_issue ON packing_list (organization_id, issue_date);
CREATE INDEX IF NOT EXISTS idx_packing_list_org_embarque ON packing_list (organization_id, embarque_id);

CREATE TABLE IF NOT EXISTS packing_list_item (
  id uuid PRIMARY KEY,
  packing_list_id uuid NOT NULL REFERENCES packing_list(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  position integer NOT NULL DEFAULT 0,
  product_id uuid REFERENCES product(id) ON DELETE SET NULL,
  product_name text,
  description text,
  ncm text,
  quantity numeric(18,3) NOT NULL DEFAULT 0,
  unit text,
  net_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  gross_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  package_type text,
  package_count integer NOT NULL DEFAULT 0,
  dimensions text,
  marks text,
  volume_m3 numeric(18,3) NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS idx_packing_list_item_pl ON packing_list_item (organization_id, packing_list_id, position);

CREATE TABLE IF NOT EXISTS packing_list_document (
  id uuid PRIMARY KEY,
  packing_list_id uuid NOT NULL REFERENCES packing_list(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  kind text NOT NULL DEFAULT 'RELACIONADO',
  document_type text,
  document_number text,
  status text,
  storage_key text,
  mime_type text,
  size_bytes bigint,
  file_name text,
  ocr_summary jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_packing_list_document_kind CHECK (kind IN ('ARQUIVO','RELACIONADO'))
);
CREATE INDEX IF NOT EXISTS idx_packing_list_document_pl ON packing_list_document (organization_id, packing_list_id);

CREATE TABLE IF NOT EXISTS packing_list_event (
  id uuid PRIMARY KEY,
  packing_list_id uuid NOT NULL REFERENCES packing_list(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  event text NOT NULL,
  details text,
  origin text NOT NULL DEFAULT 'EIP',
  user_id uuid,
  user_name text,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_packing_list_event_pl ON packing_list_event (organization_id, packing_list_id, created_at);

CREATE TABLE IF NOT EXISTS packing_list_ai_insight (
  packing_list_id uuid PRIMARY KEY REFERENCES packing_list(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_packing_list_ai_insight_org ON packing_list_ai_insight (organization_id);

CREATE TABLE IF NOT EXISTS packing_list_number_sequence (
  organization_id uuid NOT NULL,
  year integer NOT NULL,
  last_value bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (organization_id, year)
);

ALTER TABLE packing_list ENABLE ROW LEVEL SECURITY;
ALTER TABLE packing_list FORCE ROW LEVEL SECURITY;
CREATE POLICY packing_list_isolation ON packing_list
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE packing_list_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE packing_list_item FORCE ROW LEVEL SECURITY;
CREATE POLICY packing_list_item_isolation ON packing_list_item
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE packing_list_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE packing_list_document FORCE ROW LEVEL SECURITY;
CREATE POLICY packing_list_document_isolation ON packing_list_document
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE packing_list_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE packing_list_event FORCE ROW LEVEL SECURITY;
CREATE POLICY packing_list_event_isolation ON packing_list_event
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE packing_list_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE packing_list_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY packing_list_ai_insight_isolation ON packing_list_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE packing_list_number_sequence ENABLE ROW LEVEL SECURITY;
ALTER TABLE packing_list_number_sequence FORCE ROW LEVEL SECURITY;
CREATE POLICY packing_list_number_sequence_isolation ON packing_list_number_sequence
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON packing_list, packing_list_item,
      packing_list_document, packing_list_event, packing_list_ai_insight,
      packing_list_number_sequence TO eip_app;
  END IF;
END $$;
