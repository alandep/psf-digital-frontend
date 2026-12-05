-- V71__compliance_restricao_regulatoria.sql
-- Restricoes e embargos regulatorios por pais e produto (painel "Restricoes e Embargos Ativos", Formula F12).
-- Encerrar uma restricao grava data_fim (UPDATE); o CHECK impede data_fim anterior a data_inicio.
CREATE TABLE IF NOT EXISTS restricao_regulatoria (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  pais_codigo text NOT NULL,
  product_id uuid NOT NULL,
  tipo text NOT NULL,
  severidade text NOT NULL,
  descricao text NOT NULL,
  data_inicio date NOT NULL,
  data_fim date,
  fonte text NOT NULL,
  fonte_url text,
  version bigint NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL DEFAULT now(),
  created_by uuid,
  CONSTRAINT ck_restricao_regulatoria_tipo CHECK (tipo IN ('EMBARGO','PROIBICAO','RESTRICAO_SANITARIA','RESTRICAO_FITOSSANITARIA','SANCAO','OUTRA')),
  CONSTRAINT ck_restricao_regulatoria_severidade CHECK (severidade IN ('BAIXA','MEDIA','ALTA','CRITICA')),
  CONSTRAINT ck_restricao_regulatoria_datas CHECK (data_fim IS NULL OR data_fim >= data_inicio)
);
CREATE INDEX IF NOT EXISTS idx_restricao_regulatoria_pais_produto
  ON restricao_regulatoria (organization_id, pais_codigo, product_id);
CREATE INDEX IF NOT EXISTS idx_restricao_regulatoria_vigencia
  ON restricao_regulatoria (organization_id, data_inicio, data_fim);
ALTER TABLE restricao_regulatoria ENABLE ROW LEVEL SECURITY;
ALTER TABLE restricao_regulatoria FORCE ROW LEVEL SECURITY;
CREATE POLICY restricao_regulatoria_isolation ON restricao_regulatoria
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON restricao_regulatoria TO eip_app;
  END IF;
END $$;
