-- Rodada 7: parametros financeiros do SaaS (Super Admin), suspensao administrativa de assinatura,
-- agendamento no CMS Intelligence e grants de leitura do papel de relatorios (eip_report).

-- Parametros globais do Command Center (sem RLS: plataforma, editados apenas por Super Admin).
CREATE TABLE IF NOT EXISTS saas_parametro (
    chave          text PRIMARY KEY,
    valor          numeric(18,4) NOT NULL,
    atualizado_em  timestamptz NOT NULL DEFAULT now(),
    atualizado_por uuid
);

INSERT INTO saas_parametro (chave, valor) VALUES
    ('aliquota_impostos_pct', 0),
    ('custos_fixos_mensais', 0),
    ('custo_cloud_mensal', 0),
    ('custo_storage_gb_mes', 0),
    ('cotacao_usd_brl_reserva', 0)
ON CONFLICT (chave) DO NOTHING;

-- Suspensao administrativa: guarda o status anterior para a reativacao.
ALTER TABLE subscription ADD COLUMN IF NOT EXISTS suspended_from_status text;
ALTER TABLE subscription ADD COLUMN IF NOT EXISTS suspension_reason text;
ALTER TABLE subscription ADD COLUMN IF NOT EXISTS suspended_at timestamptz;

-- CMS Intelligence: agendamento de publicacao.
ALTER TABLE intelligence_item ADD COLUMN IF NOT EXISTS scheduled_at timestamptz;
CREATE INDEX IF NOT EXISTS idx_intelligence_item_scheduled ON intelligence_item (publication_status, scheduled_at);

-- Leitura cross-tenant do Command Center e dos Eventos de Produto (somente SELECT).
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_report') THEN
        GRANT SELECT ON invoice, plan, export, customer, product, document, demo_request, organization_membership,
            app_user, legal_entity, saas_parametro TO eip_report;
    END IF;
END $$;
