-- V53__logistics_transportadora_cadastro.sql
-- Estende a tabela transportadora (V9: id, organization_id, name, tipo, contato, created_at) com o
-- cadastro completo da transportadora. Reaproveita a tabela existente (sem duplicar cadastro); RLS, FORCE
-- e grants de V4/V9 continuam valendo. Todas as colunas novas sao anulaveis (linhas existentes permanecem validas).
-- CNPJ e persistido somente com digitos (validado no backend).
ALTER TABLE transportadora
  ADD COLUMN IF NOT EXISTS legal_name   text,
  ADD COLUMN IF NOT EXISTS trade_name   text,
  ADD COLUMN IF NOT EXISTS cnpj         text,
  ADD COLUMN IF NOT EXISTS primary_modal text,
  ADD COLUMN IF NOT EXISTS country      text,
  ADD COLUMN IF NOT EXISTS state        text,
  ADD COLUMN IF NOT EXISTS city         text,
  ADD COLUMN IF NOT EXISTS address      text,
  ADD COLUMN IF NOT EXISTS contact_name text,
  ADD COLUMN IF NOT EXISTS phone        text,
  ADD COLUMN IF NOT EXISTS email        text,
  ADD COLUMN IF NOT EXISTS website      text,
  ADD COLUMN IF NOT EXISTS status       text,
  ADD COLUMN IF NOT EXISTS created_by   uuid,
  ADD COLUMN IF NOT EXISTS updated_by   uuid,
  ADD COLUMN IF NOT EXISTS updated_at   timestamptz;

-- CNPJ somente com 14 digitos quando informado.
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ck_transportadora_cnpj_digits') THEN
    ALTER TABLE transportadora
      ADD CONSTRAINT ck_transportadora_cnpj_digits CHECK (cnpj IS NULL OR cnpj ~ '^[0-9]{14}$');
  END IF;
END $$;

-- Unicidade de CNPJ por Tenant; parcial para ignorar registros sem CNPJ.
CREATE UNIQUE INDEX IF NOT EXISTS ux_transportadora_cnpj
  ON transportadora (organization_id, cnpj)
  WHERE cnpj IS NOT NULL;
