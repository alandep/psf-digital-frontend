-- V93__construtor_tela_gerada.sql
-- Gerador de telas por tenant (Requisito 32): a definicao declarativa (JSON validado contra esquema fechado) e os
-- registros preenchidos pelos usuarios. Cada cliente so le, lista e grava as proprias telas (RLS FORCE). Sem dados
-- de exemplo: os modelos didaticos ficam no codigo e so viram linhas quando o usuario salva.

CREATE TABLE IF NOT EXISTS tela_gerada (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  nome text NOT NULL,
  descricao text,
  icone text NOT NULL DEFAULT 'web',
  definicao jsonb NOT NULL,
  status text NOT NULL DEFAULT 'RASCUNHO',
  origem text NOT NULL DEFAULT 'MANUAL',
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_tela_gerada_status CHECK (status IN ('RASCUNHO', 'PUBLICADA', 'ARQUIVADA')),
  CONSTRAINT ck_tela_gerada_origem CHECK (origem IN ('MANUAL', 'IA', 'MODELO')),
  CONSTRAINT ck_tela_gerada_nome CHECK (length(btrim(nome)) BETWEEN 1 AND 80)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tela_gerada_nome ON tela_gerada (organization_id, lower(btrim(nome)));
CREATE INDEX IF NOT EXISTS idx_tela_gerada_org ON tela_gerada (organization_id, updated_at DESC);
ALTER TABLE tela_gerada ENABLE ROW LEVEL SECURITY;
ALTER TABLE tela_gerada FORCE ROW LEVEL SECURITY;
CREATE POLICY tela_gerada_isolation ON tela_gerada
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

CREATE TABLE IF NOT EXISTS tela_gerada_registro (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  tela_id uuid NOT NULL REFERENCES tela_gerada(id) ON DELETE CASCADE,
  dados jsonb NOT NULL,
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  updated_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_tela_gerada_registro_tela
  ON tela_gerada_registro (organization_id, tela_id, created_at DESC);
ALTER TABLE tela_gerada_registro ENABLE ROW LEVEL SECURITY;
ALTER TABLE tela_gerada_registro FORCE ROW LEVEL SECURITY;
CREATE POLICY tela_gerada_registro_isolation ON tela_gerada_registro
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON tela_gerada TO eip_app;
    GRANT SELECT, INSERT, UPDATE, DELETE ON tela_gerada_registro TO eip_app;
  END IF;
END $$;
