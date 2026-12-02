-- V46__customs_invoice.sql
-- Commercial Invoice do modulo customs. Ver docs/invoice-contract.md, secao 2.
-- Tabelas tenant-scoped com RLS ENABLE + FORCE (mesmo padrao da V45).
CREATE TABLE IF NOT EXISTS commercial_invoice (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  invoice_number text NOT NULL,
  status text NOT NULL DEFAULT 'RASCUNHO',
  exporter_name text,
  exporter_cnpj text,
  buyer_id uuid,
  buyer_name text,
  buyer_address text,
  buyer_country text,
  port_origin text,
  port_destination text,
  incoterm text,
  payment_method text,
  sale_condition text,
  currency text NOT NULL DEFAULT 'USD',
  exchange_rate numeric(18,6),
  exchange_rate_date date,
  exchange_rate_source text,
  issue_date date,
  subtotal numeric(18,2) NOT NULL DEFAULT 0,
  freight numeric(18,2) NOT NULL DEFAULT 0,
  insurance numeric(18,2) NOT NULL DEFAULT 0,
  discount numeric(18,2) NOT NULL DEFAULT 0,
  other_expenses numeric(18,2) NOT NULL DEFAULT 0,
  total_value numeric(18,2) NOT NULL DEFAULT 0,
  total_net_weight numeric(18,3) NOT NULL DEFAULT 0,
  total_gross_weight numeric(18,3) NOT NULL DEFAULT 0,
  total_quantity numeric(18,3) NOT NULL DEFAULT 0,
  contract_number text,
  export_id uuid,
  due_id uuid,
  packing_list_number text,
  completion_percentage integer NOT NULL DEFAULT 0,
  doc_score integer,
  rejection_probability integer,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ux_commercial_invoice_number UNIQUE (organization_id, invoice_number),
  CONSTRAINT ck_commercial_invoice_status CHECK (status IN ('RASCUNHO','GERADA','EDITADA','VALIDADA','APROVADA','ENVIADA','UTILIZADA','ARQUIVADA')),
  CONSTRAINT ck_commercial_invoice_payment CHECK (payment_method IS NULL OR payment_method IN ('CARTA_CREDITO','PAGAMENTO_ANTECIPADO','COBRANCA_DOCUMENTARIA','REMESSA_SEM_SAQUE','CONSIGNACAO')),
  CONSTRAINT ck_commercial_invoice_sale CHECK (sale_condition IS NULL OR sale_condition IN ('A_VISTA','A_PRAZO_30','A_PRAZO_60','A_PRAZO_90','A_PRAZO_120')),
  CONSTRAINT ck_commercial_invoice_rate_source CHECK (exchange_rate_source IS NULL OR exchange_rate_source IN ('BCB_PTAX','MANUAL')),
  CONSTRAINT ck_commercial_invoice_score CHECK (doc_score IS NULL OR doc_score BETWEEN 0 AND 100)
);
CREATE INDEX IF NOT EXISTS idx_commercial_invoice_org_status ON commercial_invoice (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_commercial_invoice_org_issue ON commercial_invoice (organization_id, issue_date);
CREATE INDEX IF NOT EXISTS idx_commercial_invoice_org_export ON commercial_invoice (organization_id, export_id);
CREATE INDEX IF NOT EXISTS idx_commercial_invoice_org_due ON commercial_invoice (organization_id, due_id);

CREATE TABLE IF NOT EXISTS commercial_invoice_item (
  id uuid PRIMARY KEY,
  invoice_id uuid NOT NULL REFERENCES commercial_invoice(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  position integer NOT NULL DEFAULT 0,
  product_id uuid,
  product_name text,
  commercial_description text,
  technical_description text,
  ncm text,
  quantity numeric(18,3) NOT NULL DEFAULT 0,
  unit text,
  net_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  gross_weight_kg numeric(18,3) NOT NULL DEFAULT 0,
  unit_price numeric(18,4) NOT NULL DEFAULT 0,
  total_value numeric(18,2) NOT NULL DEFAULT 0,
  country_origin text NOT NULL DEFAULT 'BR',
  lot text
);
CREATE INDEX IF NOT EXISTS idx_commercial_invoice_item_inv ON commercial_invoice_item (organization_id, invoice_id, position);

CREATE TABLE IF NOT EXISTS commercial_invoice_document (
  id uuid PRIMARY KEY,
  invoice_id uuid NOT NULL REFERENCES commercial_invoice(id) ON DELETE CASCADE,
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
  CONSTRAINT ck_commercial_invoice_document_kind CHECK (kind IN ('ARQUIVO','RELACIONADO'))
);
CREATE INDEX IF NOT EXISTS idx_commercial_invoice_document_inv ON commercial_invoice_document (organization_id, invoice_id);

CREATE TABLE IF NOT EXISTS commercial_invoice_event (
  id uuid PRIMARY KEY,
  invoice_id uuid NOT NULL REFERENCES commercial_invoice(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  event text NOT NULL,
  details text,
  origin text NOT NULL DEFAULT 'EIP',
  user_id uuid,
  user_name text,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_commercial_invoice_event_inv ON commercial_invoice_event (organization_id, invoice_id, created_at);

CREATE TABLE IF NOT EXISTS commercial_invoice_ai_insight (
  invoice_id uuid PRIMARY KEY REFERENCES commercial_invoice(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_commercial_invoice_ai_insight_org ON commercial_invoice_ai_insight (organization_id);

CREATE TABLE IF NOT EXISTS commercial_invoice_number_sequence (
  organization_id uuid NOT NULL,
  year integer NOT NULL,
  last_value bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (organization_id, year)
);

ALTER TABLE commercial_invoice ENABLE ROW LEVEL SECURITY;
ALTER TABLE commercial_invoice FORCE ROW LEVEL SECURITY;
CREATE POLICY commercial_invoice_isolation ON commercial_invoice
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE commercial_invoice_item ENABLE ROW LEVEL SECURITY;
ALTER TABLE commercial_invoice_item FORCE ROW LEVEL SECURITY;
CREATE POLICY commercial_invoice_item_isolation ON commercial_invoice_item
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE commercial_invoice_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE commercial_invoice_document FORCE ROW LEVEL SECURITY;
CREATE POLICY commercial_invoice_document_isolation ON commercial_invoice_document
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE commercial_invoice_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE commercial_invoice_event FORCE ROW LEVEL SECURITY;
CREATE POLICY commercial_invoice_event_isolation ON commercial_invoice_event
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE commercial_invoice_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE commercial_invoice_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY commercial_invoice_ai_insight_isolation ON commercial_invoice_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE commercial_invoice_number_sequence ENABLE ROW LEVEL SECURITY;
ALTER TABLE commercial_invoice_number_sequence FORCE ROW LEVEL SECURITY;
CREATE POLICY commercial_invoice_number_sequence_isolation ON commercial_invoice_number_sequence
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON commercial_invoice, commercial_invoice_item,
      commercial_invoice_document, commercial_invoice_event, commercial_invoice_ai_insight,
      commercial_invoice_number_sequence TO eip_app;
  END IF;
END $$;
