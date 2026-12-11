-- V78__compliance_regulamentacao.sql
-- Regulamentacoes cadastradas pelo Tenant (tela Regulamentacoes). Sem dados de exemplo.
-- Vocabularios fechados por CHECK; o status gravado e ajustado para EXPIRADA so no calculo (status efetivo).
CREATE TABLE IF NOT EXISTS regulamentacao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  numero_oficial text NOT NULL,
  titulo text NOT NULL,
  descricao text,
  pais_codigo text NOT NULL,
  orgao_regulador_id uuid NOT NULL REFERENCES orgao_regulador(id),
  categoria text NOT NULL,
  tipo text NOT NULL,
  status text NOT NULL,
  criticidade text NOT NULL,
  data_publicacao date,
  vigencia_inicio date NOT NULL,
  vigencia_fim date,
  fonte_oficial text NOT NULL,
  url_oficial text NOT NULL,
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_regulamentacao_categoria CHECK (categoria IN ('ADUANEIRA','FISCAL','SANITARIA','FITOSSANITARIA','AMBIENTAL','CAMBIAL','SEGURANCA_ALIMENTAR','QUALIDADE','ESG','CERTIFICACOES','ROTULAGEM','EMBALAGEM')),
  CONSTRAINT ck_regulamentacao_tipo CHECK (tipo IN ('LEI','DECRETO','RESOLUCAO','PORTARIA','INSTRUCAO_NORMATIVA','NORMA_TECNICA','ACORDO_COMERCIAL','POLITICA_INTERNA','EXIGENCIA_CLIENTE','OUTRO')),
  CONSTRAINT ck_regulamentacao_status CHECK (status IN ('RASCUNHO','EM_REVISAO','ATIVA','SUSPENSA','REVOGADA','EXPIRADA','SUBSTITUIDA','ARQUIVADA')),
  CONSTRAINT ck_regulamentacao_criticidade CHECK (criticidade IN ('BAIXA','MEDIA','ALTA','CRITICA')),
  CONSTRAINT ck_regulamentacao_vigencia CHECK (vigencia_fim IS NULL OR vigencia_fim >= vigencia_inicio),
  CONSTRAINT ux_regulamentacao_numero UNIQUE (organization_id, pais_codigo, orgao_regulador_id, numero_oficial)
);
CREATE INDEX IF NOT EXISTS idx_regulamentacao_org_vigencia
  ON regulamentacao (organization_id, vigencia_inicio DESC);
CREATE INDEX IF NOT EXISTS idx_regulamentacao_org_pais
  ON regulamentacao (organization_id, pais_codigo);
CREATE INDEX IF NOT EXISTS idx_regulamentacao_org_status
  ON regulamentacao (organization_id, status);
ALTER TABLE regulamentacao ENABLE ROW LEVEL SECURITY;
ALTER TABLE regulamentacao FORCE ROW LEVEL SECURITY;
CREATE POLICY regulamentacao_isolation ON regulamentacao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON regulamentacao TO eip_app;
  END IF;
END $$;
