-- V87__compliance_verificacao_sancao.sql
-- Resultado do Motor_Correspondencia por entidade x entrada de lista. Cada (re)verificacao grava novas linhas
-- e mantem as anteriores como historico. O sistema so gera MATCH_POTENCIAL/SEM_MATCH; as demais decisoes
-- sao do analista (decidido_por + justificativa_decisao). entrada_lista_id e nulo apenas em SEM_MATCH.
CREATE TABLE IF NOT EXISTS verificacao_sancao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  entidade_nome text NOT NULL,
  entidade_documento text,
  entidade_pais text,
  entidade_tipo text NOT NULL,
  lista_id uuid REFERENCES lista_sancoes(id),
  entrada_lista_id uuid REFERENCES entrada_lista(id) ON DELETE SET NULL,
  screening_id uuid REFERENCES screening(id) ON DELETE SET NULL,
  similaridade numeric(5,4) NOT NULL DEFAULT 0,
  status text NOT NULL,
  verificado_em timestamptz NOT NULL DEFAULT now(),
  verificado_por uuid,
  decidido_por uuid,
  decidido_em timestamptz,
  justificativa_decisao text,
  version bigint NOT NULL DEFAULT 0,
  CONSTRAINT ck_verificacao_sancao_status CHECK (status IN ('MATCH_POTENCIAL','MATCH_CONFIRMADO','EM_ANALISE','FALSO_POSITIVO','SEM_MATCH')),
  CONSTRAINT ck_verificacao_sancao_entidade_tipo CHECK (entidade_tipo IN ('PESSOA_FISICA','PESSOA_JURIDICA','EMBARCACAO','AERONAVE')),
  CONSTRAINT ck_verificacao_sancao_similaridade CHECK (similaridade >= 0 AND similaridade <= 1)
);
CREATE INDEX IF NOT EXISTS idx_verificacao_sancao_org_status
  ON verificacao_sancao (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_verificacao_sancao_entidade
  ON verificacao_sancao (organization_id, entidade_nome, verificado_em DESC);
CREATE INDEX IF NOT EXISTS idx_verificacao_sancao_entrada
  ON verificacao_sancao (organization_id, entrada_lista_id);
CREATE INDEX IF NOT EXISTS idx_verificacao_sancao_screening
  ON verificacao_sancao (organization_id, screening_id);
ALTER TABLE verificacao_sancao ENABLE ROW LEVEL SECURITY;
ALTER TABLE verificacao_sancao FORCE ROW LEVEL SECURITY;
CREATE POLICY verificacao_sancao_isolation ON verificacao_sancao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE ON verificacao_sancao TO eip_app;
  END IF;
END $$;
