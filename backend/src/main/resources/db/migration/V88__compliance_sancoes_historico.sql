-- V88__compliance_sancoes_historico.sql
-- Historico_Alteracoes de Sancoes, append-only: importacoes (origem, numero de entradas, hash do arquivo),
-- ativacao/desativacao de lista e decisoes do analista. eip_app so recebe SELECT/INSERT.
CREATE TABLE IF NOT EXISTS sancoes_historico (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  lista_id uuid REFERENCES lista_sancoes(id) ON DELETE CASCADE,
  verificacao_id uuid REFERENCES verificacao_sancao(id) ON DELETE CASCADE,
  evento text NOT NULL,
  campo text,
  valor_anterior text,
  valor_novo text,
  origem text,
  numero_entradas integer,
  hash_arquivo text,
  detalhes jsonb NOT NULL DEFAULT '{}'::jsonb,
  usuario_id uuid,
  ocorrido_em timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_sancoes_historico_lista
  ON sancoes_historico (organization_id, lista_id, ocorrido_em DESC);
CREATE INDEX IF NOT EXISTS idx_sancoes_historico_verificacao
  ON sancoes_historico (organization_id, verificacao_id, ocorrido_em DESC);
ALTER TABLE sancoes_historico ENABLE ROW LEVEL SECURITY;
ALTER TABLE sancoes_historico FORCE ROW LEVEL SECURITY;
CREATE POLICY sancoes_historico_isolation ON sancoes_historico
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);
DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT ON sancoes_historico TO eip_app;
  END IF;
END $$;
