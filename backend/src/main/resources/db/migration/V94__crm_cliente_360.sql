-- V94__crm_cliente_360.sql
-- Clientes — Visao 360 sobre o cadastro canonico de clientes/importadores (customer, V3 + V26), o mesmo usado por
-- exportacoes, Due Diligence e construtor de telas. Colunas novas anulaveis ou com default; nenhuma linha apagada.
ALTER TABLE customer ADD COLUMN IF NOT EXISTS nome_fantasia    text;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS segmento         text;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS contato_nome     text;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS contato_email    text;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS contato_telefone text;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS cidade           text;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS website          text;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS observacoes      text;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS status           text NOT NULL DEFAULT 'ATIVO';
ALTER TABLE customer ADD COLUMN IF NOT EXISTS version          bigint NOT NULL DEFAULT 0;
ALTER TABLE customer ADD COLUMN IF NOT EXISTS updated_at       timestamptz NOT NULL DEFAULT now();
ALTER TABLE customer ADD COLUMN IF NOT EXISTS created_by       uuid;
ALTER TABLE customer DROP CONSTRAINT IF EXISTS ck_customer_segmento;
ALTER TABLE customer ADD CONSTRAINT ck_customer_segmento
  CHECK (segmento IS NULL OR segmento IN ('AGRO','TRADING','INDUSTRIA','VAREJO','SERVICOS','DISTRIBUIDOR','OUTRO'));
ALTER TABLE customer DROP CONSTRAINT IF EXISTS ck_customer_status;
ALTER TABLE customer ADD CONSTRAINT ck_customer_status CHECK (status IN ('ATIVO','INATIVO','PROSPECT'));
CREATE INDEX IF NOT EXISTS idx_customer_org_document ON customer (organization_id, document);

-- Interacoes com o cliente (reuniao, ligacao, e-mail, visita, proposta): base da "Ultima Interacao".
CREATE TABLE IF NOT EXISTS cliente_interacao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  customer_id uuid NOT NULL REFERENCES customer(id) ON DELETE CASCADE,
  tipo text NOT NULL,
  descricao text NOT NULL,
  ocorrido_em timestamptz NOT NULL,
  usuario_id uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_cliente_interacao_tipo CHECK (tipo IN ('REUNIAO','LIGACAO','EMAIL','VISITA','PROPOSTA','OUTRO'))
);
CREATE INDEX IF NOT EXISTS idx_cliente_interacao_cliente ON cliente_interacao (organization_id, customer_id, ocorrido_em DESC);
ALTER TABLE cliente_interacao ENABLE ROW LEVEL SECURITY;
ALTER TABLE cliente_interacao FORCE ROW LEVEL SECURITY;
CREATE POLICY cliente_interacao_isolation ON cliente_interacao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON cliente_interacao TO eip_app;
  END IF;
END $$;
