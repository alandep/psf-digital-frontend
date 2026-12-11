-- V91__bi_dashboard_widget_metrica.sql
-- BI domain. Extends dashboard_widget (V14) so each Widget points to a metric of the
-- closed Catalogo_Metricas, with position, width and parameters.
-- V14 is not edited. RLS, policy and grants are inherited from V14.

ALTER TABLE dashboard_widget
    ADD COLUMN IF NOT EXISTS metric_code text,
    ADD COLUMN IF NOT EXISTS posicao      int,
    ADD COLUMN IF NOT EXISTS largura      smallint NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS parametros   jsonb    NOT NULL DEFAULT '{}'::jsonb;

ALTER TABLE dashboard_widget
    DROP CONSTRAINT IF EXISTS ck_dashboard_widget_largura;
ALTER TABLE dashboard_widget
    ADD CONSTRAINT ck_dashboard_widget_largura CHECK (largura IN (1, 2, 3));

-- Closed vocabulary of Widget types. V14 had no CHECK on tipo, and its dev seed
-- (dashboard "Visao Geral") has a widget with the legacy value 'CHART'. The seed is not
-- altered, so the constraint is NOT VALID: it is enforced for every new or updated row
-- but does not re-validate rows that already exist.
ALTER TABLE dashboard_widget
    DROP CONSTRAINT IF EXISTS ck_dashboard_widget_tipo;
ALTER TABLE dashboard_widget
    ADD CONSTRAINT ck_dashboard_widget_tipo
    CHECK (tipo IN ('GRAFICO_LINHA', 'GRAFICO_BARRA', 'GRAFICO_PIZZA', 'KPI', 'TABELA', 'MAPA'))
    NOT VALID;

CREATE INDEX IF NOT EXISTS idx_dashboard_widget_metric ON dashboard_widget (metric_code);

COMMENT ON COLUMN dashboard_widget.metric_code IS 'Codigo da metrica do Catalogo_Metricas (fechado).';
COMMENT ON COLUMN dashboard_widget.parametros IS 'Periodo, pais, produto e cliente da metrica.';
