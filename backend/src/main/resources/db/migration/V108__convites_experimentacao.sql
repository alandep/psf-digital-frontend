-- Convites de Experimentação (Super Admin): degustação do EIP para potenciais clientes, sem CPF prévio e sem
-- senha definida por terceiros. Suporte a empresas e pessoas estrangeiras.

-- Empresa estrangeira: CNPJ deixa de ser obrigatório; documento fiscal local (VAT, NIF, EIN...) opcional.
-- A regra "empresa brasileira exige CNPJ válido e único" continua na aplicação.
ALTER TABLE legal_entity ALTER COLUMN cnpj DROP NOT NULL;
ALTER TABLE legal_entity ADD COLUMN IF NOT EXISTS tax_id_type text;
ALTER TABLE legal_entity ADD COLUMN IF NOT EXISTS tax_id text;

-- Pessoa estrangeira: documento (passaporte, NIF, documento nacional) no lugar do CPF. Nunca CPF fictício.
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS doc_tipo text;
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS doc_numero text;
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS doc_pais text;

-- Convite (tabela da plataforma, sem tenant: acessada só pelo Super Admin e pelo link de ativação).
CREATE TABLE IF NOT EXISTS trial_invitation (
  id                uuid PRIMARY KEY,
  nome              text NOT NULL,
  email             text NOT NULL,
  telefone          text,
  empresa           text NOT NULL,
  pais              text NOT NULL DEFAULT 'BR',
  cnpj              text,
  tax_id_type       text,
  tax_id            text,
  segmento          text,
  dias_teste        integer NOT NULL DEFAULT 30,
  modulos           text NOT NULL,
  limite_ia         numeric(18,2),
  limite_ocr        numeric(18,2),
  dados_demo        boolean NOT NULL DEFAULT false,
  observacoes       text,
  status            text NOT NULL DEFAULT 'RASCUNHO',
  token_hash        text,
  token_expira_em   timestamptz,
  enviado_em        timestamptz,
  envios            integer NOT NULL DEFAULT 0,
  ativado_em        timestamptz,
  trial_fim         timestamptz,
  organization_id   uuid,
  user_id           uuid,
  lead_id           uuid,
  revogado_em       timestamptz,
  motivo_revogacao  text,
  convertido_em     timestamptz,
  pendencia         text,
  created_by        uuid,
  created_at        timestamptz NOT NULL DEFAULT now(),
  updated_at        timestamptz NOT NULL DEFAULT now(),
  version           bigint NOT NULL DEFAULT 0,
  CONSTRAINT ck_trial_invitation_status CHECK (status IN ('RASCUNHO','PENDENTE','ATIVADO','EXPIRADO','REVOGADO','CONVERTIDO')),
  CONSTRAINT ck_trial_invitation_dias CHECK (dias_teste IN (7,14,30,60,90))
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_trial_invitation_token ON trial_invitation (token_hash) WHERE token_hash IS NOT NULL;
-- Um único convite em aberto por e-mail (evita duplicidade).
CREATE UNIQUE INDEX IF NOT EXISTS ux_trial_invitation_email_aberto ON trial_invitation (lower(email))
  WHERE status IN ('RASCUNHO','PENDENTE');
CREATE INDEX IF NOT EXISTS idx_trial_invitation_status ON trial_invitation (status, created_at DESC);

-- Histórico das operações (auditoria funcional do convite; o AuditoriaInterceptor registra as chamadas HTTP).
CREATE TABLE IF NOT EXISTS trial_invitation_event (
  id             uuid PRIMARY KEY,
  invitation_id  uuid NOT NULL REFERENCES trial_invitation(id) ON DELETE CASCADE,
  tipo           text NOT NULL,
  detalhe        text,
  user_id        uuid,
  created_at     timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_trial_invitation_event ON trial_invitation_event (invitation_id, created_at DESC);

-- Registros fictícios criados para o convite (permite remover os dados demonstrativos depois).
CREATE TABLE IF NOT EXISTS trial_invitation_demo (
  organization_id  uuid NOT NULL,
  tabela           text NOT NULL,
  registro_id      uuid NOT NULL,
  created_at       timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, tabela, registro_id),
  CONSTRAINT ck_trial_invitation_demo_tabela CHECK (tabela IN ('customer','product','export','export_item','embarque'))
);

DO $$
BEGIN
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON trial_invitation, trial_invitation_event, trial_invitation_demo TO eip_app;
  END IF;
END $$;
