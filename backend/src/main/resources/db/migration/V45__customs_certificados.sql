-- V45__customs_certificados.sql
-- Certificados de exportacao por operacao, modulo customs. Ver docs/certificados-contract.md, secao 2.
-- Tabelas tenant-scoped com RLS ENABLE + FORCE (mesmo padrao da V44). certificate_requirement tem linhas
-- globais (organization_id NULL, somente leitura) e proprias da empresa.
CREATE TABLE IF NOT EXISTS export_certificate (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  certificate_number text NOT NULL,
  tipo text NOT NULL,
  status text NOT NULL DEFAULT 'SOLICITADO',
  product_id uuid,
  product_name text,
  ncm text,
  destination_country text,
  exporter_name text,
  importer_id uuid,
  importer_name text,
  issuing_authority text,
  issue_date date,
  expiry_date date,
  export_id uuid,
  due_id uuid,
  lot_number text,
  compliance_score integer,
  rejection_risk text,
  notes text,
  renewed_from uuid,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ux_export_certificate_number UNIQUE (organization_id, certificate_number),
  CONSTRAINT ck_export_certificate_tipo CHECK (tipo IN ('FITOSSANITARIO','ORIGEM','QUALIDADE','ANALISE_LABORATORIAL','HALAL','KOSHER','ORGANICO','SANITARIO','FUMIGACAO')),
  CONSTRAINT ck_export_certificate_status CHECK (status IN ('SOLICITADO','PENDENTE','EMITIDO','VALIDO','VINCULADO','VENCIDO','ARQUIVADO')),
  CONSTRAINT ck_export_certificate_risk CHECK (rejection_risk IS NULL OR rejection_risk IN ('LOW','MEDIUM','HIGH')),
  CONSTRAINT ck_export_certificate_score CHECK (compliance_score IS NULL OR compliance_score BETWEEN 0 AND 100)
);
CREATE INDEX IF NOT EXISTS idx_export_certificate_org_status ON export_certificate (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_export_certificate_org_expiry ON export_certificate (organization_id, expiry_date);
CREATE INDEX IF NOT EXISTS idx_export_certificate_org_export ON export_certificate (organization_id, export_id);
CREATE INDEX IF NOT EXISTS idx_export_certificate_org_due ON export_certificate (organization_id, due_id);

CREATE TABLE IF NOT EXISTS export_certificate_document (
  id uuid PRIMARY KEY,
  certificate_id uuid NOT NULL REFERENCES export_certificate(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  kind text NOT NULL DEFAULT 'RELACIONADO',
  document_type text,
  document_number text,
  entity text,
  storage_key text,
  mime_type text,
  size_bytes bigint,
  file_name text,
  ocr_summary jsonb,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_export_certificate_document_kind CHECK (kind IN ('ARQUIVO','RELACIONADO'))
);
CREATE INDEX IF NOT EXISTS idx_export_certificate_document_cert ON export_certificate_document (organization_id, certificate_id);

CREATE TABLE IF NOT EXISTS export_certificate_event (
  id uuid PRIMARY KEY,
  certificate_id uuid NOT NULL REFERENCES export_certificate(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  event text NOT NULL,
  details text,
  origin text NOT NULL DEFAULT 'EIP',
  user_id uuid,
  user_name text,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_export_certificate_event_cert ON export_certificate_event (organization_id, certificate_id, created_at);

CREATE TABLE IF NOT EXISTS export_certificate_ai_insight (
  certificate_id uuid PRIMARY KEY REFERENCES export_certificate(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  payload jsonb NOT NULL,
  input_hash text NOT NULL,
  model text,
  generated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_export_certificate_ai_insight_org ON export_certificate_ai_insight (organization_id);

CREATE TABLE IF NOT EXISTS certificate_requirement (
  id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
  organization_id uuid,
  country text NOT NULL,
  ncm_prefix text NOT NULL,
  tipo text NOT NULL,
  level text NOT NULL,
  issuing_authority text,
  estimated_processing_days integer,
  validity_months integer,
  notes text,
  source text,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_cert_req_country CHECK (country = '*' OR country ~ '^[A-Z]{2}$'),
  CONSTRAINT ck_cert_req_ncm CHECK (ncm_prefix = '*' OR ncm_prefix ~ '^[0-9]{2,8}$'),
  CONSTRAINT ck_cert_req_tipo CHECK (tipo IN ('FITOSSANITARIO','ORIGEM','QUALIDADE','ANALISE_LABORATORIAL','HALAL','KOSHER','ORGANICO','SANITARIO','FUMIGACAO')),
  CONSTRAINT ck_cert_req_level CHECK (level IN ('OBRIGATORIO','RECOMENDADO','OPCIONAL'))
);
CREATE INDEX IF NOT EXISTS idx_certificate_requirement_org ON certificate_requirement (organization_id);

CREATE TABLE IF NOT EXISTS certificate_number_sequence (
  organization_id uuid NOT NULL,
  year integer NOT NULL,
  last_value bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (organization_id, year)
);

ALTER TABLE export_certificate ENABLE ROW LEVEL SECURITY;
ALTER TABLE export_certificate FORCE ROW LEVEL SECURITY;
CREATE POLICY export_certificate_isolation ON export_certificate
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE export_certificate_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE export_certificate_document FORCE ROW LEVEL SECURITY;
CREATE POLICY export_certificate_document_isolation ON export_certificate_document
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE export_certificate_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE export_certificate_event FORCE ROW LEVEL SECURITY;
CREATE POLICY export_certificate_event_isolation ON export_certificate_event
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE export_certificate_ai_insight ENABLE ROW LEVEL SECURITY;
ALTER TABLE export_certificate_ai_insight FORCE ROW LEVEL SECURITY;
CREATE POLICY export_certificate_ai_insight_isolation ON export_certificate_ai_insight
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
ALTER TABLE certificate_number_sequence ENABLE ROW LEVEL SECURITY;
ALTER TABLE certificate_number_sequence FORCE ROW LEVEL SECURITY;
CREATE POLICY certificate_number_sequence_isolation ON certificate_number_sequence
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

-- Exigencias: leitura das globais (organization_id NULL) + proprias; escrita somente da propria org.
ALTER TABLE certificate_requirement ENABLE ROW LEVEL SECURITY;
ALTER TABLE certificate_requirement FORCE ROW LEVEL SECURITY;
CREATE POLICY certificate_requirement_select ON certificate_requirement FOR SELECT
  USING (organization_id IS NULL OR organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
CREATE POLICY certificate_requirement_insert ON certificate_requirement FOR INSERT
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
CREATE POLICY certificate_requirement_update ON certificate_requirement FOR UPDATE
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
CREATE POLICY certificate_requirement_delete ON certificate_requirement FOR DELETE
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

-- Seed global conservador (somente regras gerais, fonte explicita). O dono da tabela precisa escrever
-- linhas com organization_id NULL, entao o FORCE e suspenso so durante o seed.
ALTER TABLE certificate_requirement NO FORCE ROW LEVEL SECURITY;
INSERT INTO certificate_requirement (organization_id, country, ncm_prefix, tipo, level, issuing_authority,
    estimated_processing_days, validity_months, notes, source)
SELECT NULL, '*', lpad(ch::text, 2, '0'), 'FITOSSANITARIO', 'OBRIGATORIO', 'MAPA', 5, NULL,
  'Produtos vegetais: o certificado fitossanitario costuma ser exigido pelo pais importador.',
  'Convenção Internacional de Proteção dos Vegetais (CIPV/IPPC) - exigência do país importador'
FROM unnest(ARRAY[6,7,8,9,10,11,12,13,14,44]) AS ch;

INSERT INTO certificate_requirement (organization_id, country, ncm_prefix, tipo, level, issuing_authority,
    estimated_processing_days, validity_months, notes, source)
SELECT NULL, '*', lpad(ch::text, 2, '0'), 'SANITARIO', 'OBRIGATORIO', 'MAPA', 7, NULL,
  'Produtos de origem animal: certificado sanitario internacional emitido pelo MAPA.',
  'MAPA - certificação sanitária de produtos de origem animal'
FROM unnest(ARRAY[2,3,4,5,16]) AS ch;

INSERT INTO certificate_requirement (organization_id, country, ncm_prefix, tipo, level, issuing_authority,
    estimated_processing_days, validity_months, notes, source)
VALUES (NULL, '*', '44', 'FUMIGACAO', 'RECOMENDADO', 'Empresa de fumigação credenciada', 3, NULL,
  'Madeira e embalagem de madeira: tratamento conforme NIMF 15.',
  'NIMF 15 (FAO/IPPC) - embalagens de madeira');

INSERT INTO certificate_requirement (organization_id, country, ncm_prefix, tipo, level, issuing_authority,
    estimated_processing_days, validity_months, notes, source)
SELECT NULL, c, '*', 'ORIGEM', 'RECOMENDADO', 'Câmaras de comércio/Federações', 2, NULL,
  'Comprova a origem para obter reducao tarifaria em acordo preferencial.',
  'Mercosul e acordos preferenciais (ALADI) - obtenção de redução tarifária'
FROM unnest(ARRAY['AR','PY','UY','BO','CL','PE','CO','EC','VE','MX']) AS c;
ALTER TABLE certificate_requirement FORCE ROW LEVEL SECURITY;

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON export_certificate, export_certificate_document,
      export_certificate_event, export_certificate_ai_insight, certificate_requirement,
      certificate_number_sequence TO eip_app;
  END IF;
END $$;
