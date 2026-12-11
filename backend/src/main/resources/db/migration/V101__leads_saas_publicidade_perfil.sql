-- Rodada 8: leads comerciais do SaaS (Super Admin), precificacao/criativo de campanhas, UTM do formulario de
-- demonstracao e perfil do usuario (cargo, foto no Cloud Storage e preferencias).

-- Leads comerciais da plataforma (GLOBAL, sem RLS: pertencem ao EIP, nao a um Tenant).
CREATE TABLE IF NOT EXISTS saas_lead (
    id              uuid PRIMARY KEY,
    nome            text NOT NULL,
    empresa         text,
    email           text NOT NULL,
    telefone        text,
    cnpj            text,
    -- HOME/DEMO/PRICING/INTELLIGENCE/EVENT/REFERRAL/NEWSLETTER/SIGNUP/OUTRO
    canal           text NOT NULL DEFAULT 'HOME',
    -- utm_source normalizado (GOOGLE, LINKEDIN, ...); DIRECT quando ausente
    origem          text NOT NULL DEFAULT 'DIRECT',
    campanha        text,
    mensagem        text,
    -- NEW/CONTACTED/QUALIFIED/TRIAL/CUSTOMER/LOST
    status          text NOT NULL DEFAULT 'NEW',
    motivo_perda    text,
    notas           text,
    organization_id uuid,
    demo_request_id uuid,
    trial_em        timestamptz,
    cliente_em      timestamptz,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    updated_by      uuid,
    CONSTRAINT ck_saas_lead_status CHECK (status IN ('NEW','CONTACTED','QUALIFIED','TRIAL','CUSTOMER','LOST'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_saas_lead_email ON saas_lead (lower(email));
CREATE INDEX IF NOT EXISTS idx_saas_lead_status ON saas_lead (status, created_at DESC);

-- UTM capturada no formulario publico de demonstracao.
ALTER TABLE demo_request ADD COLUMN IF NOT EXISTS utm_source text;
ALTER TABLE demo_request ADD COLUMN IF NOT EXISTS utm_campaign text;

-- Publicidade: modelo de cobranca e criativo exibido como PATROCINADO.
ALTER TABLE ad_campaign ADD COLUMN IF NOT EXISTS pricing_model text NOT NULL DEFAULT 'FIXO';
ALTER TABLE ad_campaign ADD COLUMN IF NOT EXISTS unit_price numeric(18,2) NOT NULL DEFAULT 0;
ALTER TABLE ad_campaign ADD COLUMN IF NOT EXISTS headline text;
ALTER TABLE ad_campaign ADD COLUMN IF NOT EXISTS description text;
ALTER TABLE ad_campaign ADD COLUMN IF NOT EXISTS cta_label text;
ALTER TABLE ad_campaign ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE advertiser ADD COLUMN IF NOT EXISTS contact_name text;
ALTER TABLE advertiser ADD COLUMN IF NOT EXISTS contact_email text;
ALTER TABLE advertiser ADD COLUMN IF NOT EXISTS contact_phone text;

-- Perfil do usuario.
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS job_title text;
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS avatar_key text;
ALTER TABLE app_user ADD COLUMN IF NOT EXISTS theme text NOT NULL DEFAULT 'LIGHT';
