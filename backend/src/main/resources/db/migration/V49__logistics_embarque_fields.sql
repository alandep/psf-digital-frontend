-- V49__logistics_embarque_fields.sql
-- Campos completos do embarque (modulo logistics). Apenas ALTER TABLE ADD COLUMN IF NOT EXISTS sobre a
-- tabela embarque (V9); RLS ENABLE + FORCE, politica e grants ja existem e se aplicam as novas colunas.
-- Todas as colunas novas sao anulaveis, para nao quebrar linhas existentes nem o mapeamento atual.
-- FKs usam ON DELETE SET NULL; a validacao de tenant dos identificadores e feita na camada de aplicacao.
-- created_by/updated_by ficam sem FK (podem referenciar usuarios de plataforma/sistema).

ALTER TABLE embarque ADD COLUMN IF NOT EXISTS shipment_number text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS exporter_id uuid REFERENCES customer(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS importer_id uuid REFERENCES customer(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS commodity_id uuid REFERENCES product(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS commodity text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS quantity numeric(18,3);
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS unit text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS incoterm text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS shipping_company text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS booking_number text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS bill_of_lading_id uuid REFERENCES bill_of_lading(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS freight_type text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS transshipment_port_id uuid REFERENCES porto(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS route_description text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS ata date;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS tracking_url text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS delay_risk_score integer;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS freight_cost numeric(18,2);
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS insurance_cost numeric(18,2);
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS port_charges numeric(18,2);
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS currency text;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS due_id uuid REFERENCES due_declaration(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS re_id uuid REFERENCES re_record(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS invoice_id uuid REFERENCES commercial_invoice(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS packing_list_id uuid REFERENCES packing_list(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS certificate_id uuid REFERENCES export_certificate(id) ON DELETE SET NULL;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS created_by uuid;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS updated_by uuid;
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS created_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE embarque ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE embarque DROP CONSTRAINT IF EXISTS ck_embarque_delay_risk_score;
ALTER TABLE embarque ADD CONSTRAINT ck_embarque_delay_risk_score
  CHECK (delay_risk_score IS NULL OR delay_risk_score BETWEEN 0 AND 100);
ALTER TABLE embarque DROP CONSTRAINT IF EXISTS ck_embarque_quantity_positive;
ALTER TABLE embarque ADD CONSTRAINT ck_embarque_quantity_positive
  CHECK (quantity IS NULL OR quantity > 0);

-- Numero de embarque unico por tenant (somente quando informado).
CREATE UNIQUE INDEX IF NOT EXISTS ux_embarque_org_shipment_number
  ON embarque (organization_id, shipment_number) WHERE shipment_number IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_embarque_org_exporter ON embarque (organization_id, exporter_id);
CREATE INDEX IF NOT EXISTS idx_embarque_org_importer ON embarque (organization_id, importer_id);
CREATE INDEX IF NOT EXISTS idx_embarque_org_commodity ON embarque (organization_id, commodity_id);
CREATE INDEX IF NOT EXISTS idx_embarque_org_bl ON embarque (organization_id, bill_of_lading_id);
