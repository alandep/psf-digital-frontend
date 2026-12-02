-- V48__customs_bill_of_lading.sql
-- Bill of Lading (conhecimento de embarque maritimo) do modulo customs. Ver docs/bill-of-lading-contract.md, secao 2.
-- Tabelas tenant-scoped com RLS ENABLE + FORCE (mesmo padrao da V47).
CREATE TABLE IF NOT EXISTS bill_of_lading (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  bl_number text NOT NULL,
  type text NOT NULL DEFAULT 'OBL',
  status text NOT NULL DEFAULT 'DRAFT',
  shipper text,
  consignee_id uuid REFERENCES customer(id) ON DELETE SET NULL,
  consignee text,
  notify_party_id uuid REFERENCES customer(id) ON DELETE SET NULL,
  notify_party text,
  vessel_id uuid REFERENCES navio(id) ON DELETE SET NULL,
  vessel text,
  voyage text,
  carrier_id uuid REFERENCES transportadora(id) ON DELETE SET NULL,
  port_loading text,
  port_discharge text,
  place_delivery text,
  containers text[] NOT NULL DEFAULT '{}',
  description text,
  gross_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  measurement_m3 numeric(18,3) NOT NULL DEFAULT 0,
  freight_terms text,
  issue_date date,
  shipped_on_board date,
  export_id uuid REFERENCES export(id) ON DELETE SET NULL,
  invoice_id uuid REFERENCES commercial_invoice(id) ON DELETE SET NULL,
  due_id uuid REFERENCES due_declaration(id) ON DELETE SET NULL,
  embarque_id uuid REFERENCES embarque(id) ON DELETE SET NULL,
  observations text,
  compliance_score integer NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ux_bill_of_lading_number UNIQUE (organization_id, bl_number),
  CONSTRAINT ck_bill_of_lading_type CHECK (type IN ('OBL','SWB','TBL')),
  CONSTRAINT ck_bill_of_lading_status CHECK (status IN ('DRAFT','ISSUED','SURRENDERED','RELEASED')),
  CONSTRAINT ck_bill_of_lading_freight CHECK (freight_terms IS NULL OR freight_terms IN ('PREPAID','COLLECT')),
  CONSTRAINT ck_bill_of_lading_score CHECK (compliance_score BETWEEN 0 AND 100)
);
CREATE INDEX IF NOT EXISTS idx_bill_of_lading_org_status ON bill_of_lading (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_bill_of_lading_org_issue ON bill_of_lading (organization_id, issue_date);
CREATE INDEX IF NOT EXISTS idx_bill_of_lading_org_invoice ON bill_of_lading (organization_id, invoice_id);

CREATE TABLE IF NOT EXISTS bill_of_lading_document (
  id uuid PRIMARY KEY,
  bill_of_lading_id uuid NOT NULL REFERENCES bill_of_lading(id) ON DELETE CASCADE,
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
  CONSTRAINT ck_bill_of_lading_document_kind CHECK (kind IN ('ARQUIVO','RELACIONADO'))
);
CREATE INDEX IF NOT EXISTS idx_bill_of_lading_document_bl ON bill_of_lading_document (organization_id, bill_of_lading_id);

CREATE TABLE IF NOT EXISTS bill_of_lading_event (
  id uuid PRIMARY KEY,
  bill_of_lading_id uuid NOT NULL REFERENCES bill_of_lading(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  event text NOT NULL,
  details text,
  origin text NOT NULL DEFAULT 'EIP',
  user_id uuid,
  user_name text,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_bill_of_lading_event_bl ON bill_of_lading_event (organization_id, bill_of_lading_id, created_at);

CREATE TABLE IF NOT EXISTS bill_of_lading_ai_insight (
  bill_of_lading_id uuid PRIMARY KEY REFERENCES bill_of_lading(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_bill_of_lading_ai_insight_org ON bill_of_lading_ai_insight (organization_id);

CREATE TABLE IF NOT EXISTS bill_of_lading_number_sequence (
  organization_id uuid NOT NULL,
  year integer NOT NULL,
  last_value bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (organization_id, year)
);

ALTER TABLE bill_of_lading ENABLE ROW LEVEL SECURITY;
ALTER TABLE bill_of_lading FORCE ROW LEVEL SECURITY;
CREATE POLICY bill_of_lading_isolation ON bill_of_lading
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE bill_of_lading_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE bill_of_lading_document FORCE ROW LEVEL SECURITY;
CREATE POLICY bill_of_lading_document_isolation ON bill_of_lading_document
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE bill_of_lading_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE bill_of_lading_event FORCE ROW LEVEL SECURITY;
CREATE POLICY bill_of_lading_event_isolation ON bill_of_lading_event
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE bill_of_lading_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE bill_of_lading_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY bill_of_lading_ai_insight_isolation ON bill_of_lading_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE bill_of_lading_number_sequence ENABLE ROW LEVEL SECURITY;
ALTER TABLE bill_of_lading_number_sequence FORCE ROW LEVEL SECURITY;
CREATE POLICY bill_of_lading_number_sequence_isolation ON bill_of_lading_number_sequence
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON bill_of_lading, bill_of_lading_document,
      bill_of_lading_event, bill_of_lading_ai_insight, bill_of_lading_number_sequence TO eip_app;
  END IF;
END $$;
