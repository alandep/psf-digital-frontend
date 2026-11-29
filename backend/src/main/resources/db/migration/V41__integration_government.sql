-- V41__integration_government.sql
-- Integracoes governamentais (Siscomex, MAPA, Banco Central). Ver docs/integrations-government.md, secao 4.
-- Ambas as tabelas sao tenant-scoped (RLS ENABLE + FORCE, mesmo padrao da V40).
-- clientId/clientSecret ficam cifrados (AES-GCM, IntegrationSecretCipher); nunca em claro.
-- RBAC das telas integracoes/status|siscomex|mapa vive em codigo (AccessPolicyService), nao em tabela.

CREATE TABLE IF NOT EXISTS integration_credential (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  provider text NOT NULL DEFAULT 'SISCOMEX',
  environment text NOT NULL,                 -- PRODUCTION | VALIDATION
  role_type text NOT NULL,                   -- perfil do Portal Unico (Role-Type)
  client_id_enc text NOT NULL,
  client_secret_enc text NOT NULL,
  client_id_masked text NOT NULL,            -- ex.: ab••••yz (calculado ao salvar)
  key_version integer NOT NULL DEFAULT 1,    -- versao da chave de cifra
  version integer NOT NULL DEFAULT 1,        -- versao da credencial (+1 a cada PUT); chave do cache de sessao
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  updated_by uuid,
  CONSTRAINT ux_integration_credential_org_provider UNIQUE (organization_id, provider),
  CONSTRAINT ck_integration_credential_env CHECK (environment IN ('PRODUCTION', 'VALIDATION'))
);

CREATE TABLE IF NOT EXISTS integration_check_result (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  provider text NOT NULL,                    -- SISCOMEX | MAPA | BACEN
  status text NOT NULL,
  environment text,
  auth_method text,
  latency_ms integer,
  message text,                              -- sem dado sensivel
  layers jsonb NOT NULL DEFAULT '[]'::jsonb,
  capabilities jsonb NOT NULL DEFAULT '[]'::jsonb,
  credential_version integer,                -- versao da credencial testada (null p/ BACEN)
  tested_at timestamptz NOT NULL DEFAULT now(),
  tested_by uuid
);

CREATE INDEX IF NOT EXISTS idx_integration_check_org_provider
  ON integration_check_result (organization_id, provider, tested_at DESC);

ALTER TABLE integration_credential ENABLE ROW LEVEL SECURITY;
ALTER TABLE integration_credential FORCE ROW LEVEL SECURITY;
CREATE POLICY integration_credential_isolation ON integration_credential
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

ALTER TABLE integration_check_result ENABLE ROW LEVEL SECURITY;
ALTER TABLE integration_check_result FORCE ROW LEVEL SECURITY;
CREATE POLICY integration_check_result_isolation ON integration_check_result
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

-- Grants explicitos ao papel da aplicacao (quando existir; em dev o usuario do compose e dono das tabelas).
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON integration_credential, integration_check_result TO eip_app;
  END IF;
END $$;
