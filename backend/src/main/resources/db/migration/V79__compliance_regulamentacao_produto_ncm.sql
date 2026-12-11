-- V79__compliance_regulamentacao_produto_ncm.sql
-- Produtos e prefixos de NCM afetados por uma Regulamentacao (base do Motor_Impacto e da Matriz Pais x Produto).
-- product_id sem FK, no mesmo padrao de restricao_regulatoria (V71).
CREATE TABLE IF NOT EXISTS regulamentacao_produto (
  organization_id uuid NOT NULL,
  regulamentacao_id uuid NOT NULL REFERENCES regulamentacao(id) ON DELETE CASCADE,
  product_id uuid NOT NULL,
  PRIMARY KEY (regulamentacao_id, product_id)
);
CREATE INDEX IF NOT EXISTS idx_regulamentacao_produto_org_produto
  ON regulamentacao_produto (organization_id, product_id);
ALTER TABLE regulamentacao_produto ENABLE ROW LEVEL SECURITY;
ALTER TABLE regulamentacao_produto FORCE ROW LEVEL SECURITY;
CREATE POLICY regulamentacao_produto_isolation ON regulamentacao_produto
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

CREATE TABLE IF NOT EXISTS regulamentacao_ncm (
  organization_id uuid NOT NULL,
  regulamentacao_id uuid NOT NULL REFERENCES regulamentacao(id) ON DELETE CASCADE,
  ncm_prefix text NOT NULL,
  PRIMARY KEY (regulamentacao_id, ncm_prefix),
  CONSTRAINT ck_regulamentacao_ncm_prefix CHECK (ncm_prefix ~ '^[0-9]{2,8}$')
);
CREATE INDEX IF NOT EXISTS idx_regulamentacao_ncm_org_prefix
  ON regulamentacao_ncm (organization_id, ncm_prefix);
ALTER TABLE regulamentacao_ncm ENABLE ROW LEVEL SECURITY;
ALTER TABLE regulamentacao_ncm FORCE ROW LEVEL SECURITY;
CREATE POLICY regulamentacao_ncm_isolation ON regulamentacao_ncm
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON regulamentacao_produto TO eip_app;
    GRANT SELECT, INSERT, UPDATE, DELETE ON regulamentacao_ncm TO eip_app;
  END IF;
END $$;
