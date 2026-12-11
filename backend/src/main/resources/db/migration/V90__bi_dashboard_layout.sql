-- V90__bi_dashboard_layout.sql
-- BI domain. Extends dashboard (V14) with the column count and the sharing flag.
-- V14 is not edited. Both columns have defaults, so existing rows stay valid.
-- RLS, policy and grants of dashboard are inherited from V14 (ALTER TABLE keeps them).

ALTER TABLE dashboard
    ADD COLUMN IF NOT EXISTS colunas       smallint NOT NULL DEFAULT 2,
    ADD COLUMN IF NOT EXISTS compartilhado boolean  NOT NULL DEFAULT false;

ALTER TABLE dashboard
    DROP CONSTRAINT IF EXISTS ck_dashboard_colunas;
ALTER TABLE dashboard
    ADD CONSTRAINT ck_dashboard_colunas CHECK (colunas IN (1, 2, 3));

COMMENT ON COLUMN dashboard.colunas IS 'Numero de colunas do layout: 1, 2 ou 3 (padrao 2).';
COMMENT ON COLUMN dashboard.compartilhado IS 'true: visivel em leitura para os usuarios do mesmo Tenant.';
