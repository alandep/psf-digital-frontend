-- V95__bi_dashboard_compartilhamento.sql
-- Dashboards Compartilhados: permissao do compartilhamento (LEITURA ou EDICAO) e data em que foi compartilhado.
ALTER TABLE dashboard ADD COLUMN IF NOT EXISTS permissao_compartilhamento text NOT NULL DEFAULT 'LEITURA';
ALTER TABLE dashboard ADD COLUMN IF NOT EXISTS compartilhado_em timestamptz;
ALTER TABLE dashboard DROP CONSTRAINT IF EXISTS ck_dashboard_permissao;
ALTER TABLE dashboard ADD CONSTRAINT ck_dashboard_permissao CHECK (permissao_compartilhamento IN ('LEITURA','EDICAO'));
UPDATE dashboard SET compartilhado_em = updated_at WHERE compartilhado AND compartilhado_em IS NULL;
