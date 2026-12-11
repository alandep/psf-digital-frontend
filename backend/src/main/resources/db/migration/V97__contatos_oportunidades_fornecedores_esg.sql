-- V97: Contatos de clientes, campos extras de oportunidades, Fornecedores (supply chain) e certificacoes ESG.
-- Todas as tabelas sao tenant-scoped com RLS ENABLE + FORCE (modelo da V4).

-- Contatos vinculados ao cadastro canonico de clientes (customer).
CREATE TABLE IF NOT EXISTS cliente_contato (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  customer_id uuid NOT NULL REFERENCES customer(id) ON DELETE CASCADE,
  nome text NOT NULL,
  email text,
  telefone text,
  cargo text,
  departamento text,
  principal boolean NOT NULL DEFAULT false,
  status text NOT NULL DEFAULT 'ATIVO',
  observacoes text,
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_cliente_contato_status CHECK (status IN ('ATIVO','INATIVO'))
);
CREATE INDEX IF NOT EXISTS idx_cliente_contato_cliente ON cliente_contato (organization_id, customer_id);
CREATE UNIQUE INDEX IF NOT EXISTS ux_cliente_contato_email ON cliente_contato (organization_id, customer_id, lower(email))
  WHERE email IS NOT NULL;

-- Oportunidades: responsavel, descricao, motivo de perda e produto de interesse.
ALTER TABLE oportunidade ADD COLUMN IF NOT EXISTS responsavel_id uuid;
ALTER TABLE oportunidade ADD COLUMN IF NOT EXISTS descricao text;
ALTER TABLE oportunidade ADD COLUMN IF NOT EXISTS motivo_perda text;
ALTER TABLE oportunidade ADD COLUMN IF NOT EXISTS produto_id uuid;
ALTER TABLE oportunidade ADD COLUMN IF NOT EXISTS created_by uuid;

-- Fornecedores e suas avaliacoes (auditorias e desempenho de entrega).
CREATE TABLE IF NOT EXISTS fornecedor (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  razao_social text NOT NULL,
  nome_fantasia text,
  documento text NOT NULL,
  documento_chave text NOT NULL,
  pais text NOT NULL,
  cidade text,
  categoria text NOT NULL,
  status text NOT NULL DEFAULT 'PENDENTE',
  contato_nome text,
  email text,
  telefone text,
  website text,
  contratos_ativos integer NOT NULL DEFAULT 0,
  observacoes text,
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ux_fornecedor_documento UNIQUE (organization_id, documento_chave),
  CONSTRAINT ck_fornecedor_categoria CHECK (categoria IN ('MATERIA_PRIMA','EMBALAGEM','LOGISTICA','EQUIPAMENTOS','SERVICOS','INSUMOS_AGRICOLAS','OUTRO')),
  CONSTRAINT ck_fornecedor_status CHECK (status IN ('PENDENTE','QUALIFICADO','CONDICIONAL','REPROVADO','BLOQUEADO')),
  CONSTRAINT ck_fornecedor_contratos CHECK (contratos_ativos >= 0)
);
CREATE INDEX IF NOT EXISTS idx_fornecedor_org_status ON fornecedor (organization_id, status);

CREATE TABLE IF NOT EXISTS fornecedor_avaliacao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  fornecedor_id uuid NOT NULL REFERENCES fornecedor(id) ON DELETE CASCADE,
  data_auditoria date NOT NULL,
  nota integer NOT NULL,
  entregas_total integer NOT NULL DEFAULT 0,
  entregas_no_prazo integer NOT NULL DEFAULT 0,
  observacoes text,
  usuario_id uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_fornecedor_avaliacao_nota CHECK (nota BETWEEN 0 AND 100),
  CONSTRAINT ck_fornecedor_avaliacao_entregas CHECK (entregas_total >= 0 AND entregas_no_prazo BETWEEN 0 AND entregas_total)
);
CREATE INDEX IF NOT EXISTS idx_fornecedor_avaliacao ON fornecedor_avaliacao (organization_id, fornecedor_id, data_auditoria DESC);

-- Certificacoes ESG (organico, fair trade, rainforest, carbon neutral...) por exportacao e/ou produto.
CREATE TABLE IF NOT EXISTS esg_certificacao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  tipo text NOT NULL,
  emissor text NOT NULL,
  numero text NOT NULL,
  valido_de date NOT NULL,
  valido_ate date NOT NULL,
  export_id uuid REFERENCES export(id) ON DELETE SET NULL,
  product_id uuid REFERENCES product(id) ON DELETE SET NULL,
  observacoes text,
  storage_key text,
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ux_esg_certificacao_numero UNIQUE (organization_id, tipo, numero),
  CONSTRAINT ck_esg_certificacao_tipo CHECK (tipo IN ('ORGANICO','FAIR_TRADE','RAINFOREST','CARBON_NEUTRAL','ISO_14001','BONSUCRO','RTRS','UTZ','GLOBALGAP','OUTRA')),
  CONSTRAINT ck_esg_certificacao_validade CHECK (valido_ate >= valido_de)
);
CREATE INDEX IF NOT EXISTS idx_esg_certificacao_org ON esg_certificacao (organization_id, valido_ate);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['cliente_contato','fornecedor','fornecedor_avaliacao','esg_certificacao'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format('DROP POLICY IF EXISTS %I ON %I', t || '_isolation', t);
    EXECUTE format('CREATE POLICY %I ON %I USING (organization_id = NULLIF(current_setting(''app.current_organization'', true), '''')::uuid)'
      || ' WITH CHECK (organization_id = NULLIF(current_setting(''app.current_organization'', true), '''')::uuid)', t || '_isolation', t);
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
      EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO eip_app', t);
    END IF;
  END LOOP;
END $$;
