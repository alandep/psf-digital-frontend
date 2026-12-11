-- V85__compliance_lista_sancoes.sql
-- Listas de sancoes do Tenant (importadas, cadastradas ou lidas de Fonte_Oficial_Configurada).
-- Sem seed: nenhuma lista existe ate o Tenant importar ou configurar a fonte (Nao_Configurado).
CREATE TABLE IF NOT EXISTS lista_sancoes (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  codigo text NOT NULL,
  nome text NOT NULL,
  origem text NOT NULL,
  fonte_url text,
  ultima_atualizacao timestamptz,
  ativa boolean NOT NULL DEFAULT true,
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_lista_sancoes_codigo CHECK (codigo IN ('OFAC_SDN','UE','ONU','UK','OUTRA')),
  CONSTRAINT ck_lista_sancoes_origem CHECK (origem IN ('IMPORTADA','CADASTRADA','FONTE_OFICIAL'))
);
CREATE INDEX IF NOT EXISTS idx_lista_sancoes_org_ativa
  ON lista_sancoes (organization_id, ativa);
ALTER TABLE lista_sancoes ENABLE ROW LEVEL SECURITY;
ALTER TABLE lista_sancoes FORCE ROW LEVEL SECURITY;
CREATE POLICY lista_sancoes_isolation ON lista_sancoes
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON lista_sancoes TO eip_app;
  END IF;
END $$;
