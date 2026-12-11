-- V96__automacao.sql
-- Regras de automacao por Tenant: gatilho (agendamento, evento, condicao, webhook), condicao do catalogo fechado de
-- fatos do EIP, acoes (notificacao, e-mail, webhook de saida) e historico de execucoes. Sem dados de exemplo.

CREATE TABLE IF NOT EXISTS automacao_regra (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  nome text NOT NULL,
  descricao text,
  categoria text NOT NULL,
  prioridade text NOT NULL,
  gatilho jsonb NOT NULL,
  condicao jsonb NOT NULL,
  acoes jsonb NOT NULL,
  status text NOT NULL DEFAULT 'ATIVA',
  falhas_consecutivas int NOT NULL DEFAULT 0,
  webhook_token_hash text,
  ultima_execucao timestamptz,
  total_execucoes bigint NOT NULL DEFAULT 0,
  total_sucessos bigint NOT NULL DEFAULT 0,
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_automacao_regra_categoria CHECK (categoria IN ('DOCUMENTOS','FINANCEIRO','COMPLIANCE','LOGISTICA','QUALIDADE','EXPORTACOES')),
  CONSTRAINT ck_automacao_regra_prioridade CHECK (prioridade IN ('BAIXA','MEDIA','ALTA','CRITICA')),
  CONSTRAINT ck_automacao_regra_status CHECK (status IN ('ATIVA','PAUSADA','ERRO'))
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_automacao_regra_nome ON automacao_regra (organization_id, lower(btrim(nome)));
ALTER TABLE automacao_regra ENABLE ROW LEVEL SECURITY;
ALTER TABLE automacao_regra FORCE ROW LEVEL SECURITY;
CREATE POLICY automacao_regra_isolation ON automacao_regra
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

CREATE TABLE IF NOT EXISTS automacao_execucao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  regra_id uuid NOT NULL REFERENCES automacao_regra(id) ON DELETE CASCADE,
  origem text NOT NULL,
  status text NOT NULL,
  iniciado_em timestamptz NOT NULL,
  duracao_ms bigint NOT NULL,
  entidades int NOT NULL DEFAULT 0,
  resultado text,
  erro text,
  detalhes jsonb NOT NULL DEFAULT '{}'::jsonb,
  CONSTRAINT ck_automacao_execucao_status CHECK (status IN ('SUCESSO','FALHA','PARCIAL','TIMEOUT','SEM_ALVOS')),
  CONSTRAINT ck_automacao_execucao_origem CHECK (origem IN ('AGENDADA','MONITOR','MANUAL','WEBHOOK'))
);
CREATE INDEX IF NOT EXISTS idx_automacao_execucao_org_data ON automacao_execucao (organization_id, iniciado_em DESC);
CREATE INDEX IF NOT EXISTS idx_automacao_execucao_regra ON automacao_execucao (organization_id, regra_id, iniciado_em DESC);
ALTER TABLE automacao_execucao ENABLE ROW LEVEL SECURITY;
ALTER TABLE automacao_execucao FORCE ROW LEVEL SECURITY;
CREATE POLICY automacao_execucao_isolation ON automacao_execucao
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

-- Entidades ja notificadas por regra (gatilho EVENTO dispara uma vez por entidade; CONDICAO respeita o intervalo).
CREATE TABLE IF NOT EXISTS automacao_alvo (
  organization_id uuid NOT NULL,
  regra_id uuid NOT NULL REFERENCES automacao_regra(id) ON DELETE CASCADE,
  entidade_chave text NOT NULL,
  disparado_em timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (regra_id, entidade_chave)
);
ALTER TABLE automacao_alvo ENABLE ROW LEVEL SECURITY;
ALTER TABLE automacao_alvo FORCE ROW LEVEL SECURITY;
CREATE POLICY automacao_alvo_isolation ON automacao_alvo
  USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid)
  WITH CHECK (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid);

-- Agenda do executor: somente ids e horarios, sem dado de negocio. Sem RLS de proposito: o worker precisa descobrir
-- quais Tenants tem regra vencida antes de abrir a transacao com o Tenant (como um indice de fila). O claim usa
-- UPDATE condicional em proxima_execucao, seguro com varias instancias do Cloud Run.
CREATE TABLE IF NOT EXISTS automacao_agenda (
  regra_id uuid PRIMARY KEY REFERENCES automacao_regra(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  proxima_execucao timestamptz NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_automacao_agenda_proxima ON automacao_agenda (proxima_execucao);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON automacao_regra TO eip_app;
    GRANT SELECT, INSERT ON automacao_execucao TO eip_app;
    GRANT SELECT, INSERT, UPDATE, DELETE ON automacao_alvo TO eip_app;
    GRANT SELECT, INSERT, UPDATE, DELETE ON automacao_agenda TO eip_app;
  END IF;
END $$;
