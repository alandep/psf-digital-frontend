-- V68__compliance_licenca_fields.sql
-- Tela Compliance & Licencas: estende a tabela licenca (V11) com numero oficial, vinculos, score, risco,
-- status oficial e metadados de auditoria. Todas as colunas novas sao anulaveis ou tem valor padrao;
-- nenhuma linha e apagada. A tabela ja tem RLS ENABLE + FORCE, politica e grants (V11), que cobrem as
-- novas colunas. created_by/updated_by/empresa_id/product_id/responsavel_id/export_id/contrato_id ficam
-- sem FK (modulos independentes; podem referenciar usuarios de plataforma/sistema).
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS numero_oficial text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS empresa_id uuid;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS product_id uuid;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS codigo_produto text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS pais_destino text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS orgao_regulador_id uuid REFERENCES orgao_regulador(id);
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS orgao_legado text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS responsavel_id uuid;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS export_id uuid;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS contrato_id uuid;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS observacoes text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS score_compliance integer;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS score_calculado_em timestamptz;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS risco text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS status_oficial text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS status_oficial_fonte text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS status_oficial_ambiente text;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS status_oficial_consultado_em timestamptz;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS created_by uuid;
ALTER TABLE licenca ADD COLUMN IF NOT EXISTS updated_by uuid;

-- Backfill de dados existentes: o dono da tabela precisa enxergar todas as linhas, entao o FORCE e
-- suspenso so durante a migracao de dados (como em V61).
ALTER TABLE licenca NO FORCE ROW LEVEL SECURITY;

-- Vocabulario de status: valores fora do vocabulario viram PENDENTE e o original e preservado em observacoes.
UPDATE licenca SET status = 'ATIVA' WHERE upper(btrim(status)) IN ('VALIDA', 'ATIVO');
UPDATE licenca SET status = upper(replace(btrim(status), ' ', '_'))
  WHERE upper(replace(btrim(status), ' ', '_')) IN ('ATIVA','PENDENTE','EM_RENOVACAO','SUSPENSA','VENCIDA','CANCELADA')
    AND status <> upper(replace(btrim(status), ' ', '_'));
UPDATE licenca SET observacoes = concat_ws(E'\n', observacoes, 'Status original: ' || status), status = 'PENDENTE'
  WHERE status NOT IN ('ATIVA','PENDENTE','EM_RENOVACAO','SUSPENSA','VENCIDA','CANCELADA');

-- Vocabulario de tipo: valores fora do vocabulario viram OUTRAS e o original e preservado em observacoes.
UPDATE licenca SET tipo = upper(replace(btrim(tipo), ' ', '_'))
  WHERE tipo IS NOT NULL
    AND upper(replace(btrim(tipo), ' ', '_')) IN ('EXPORTACAO','REGISTRO_ESPECIAL','SANITARIA','FITOSSANITARIA','AMBIENTAL','PRODUTOS_CONTROLADOS','OUTRAS')
    AND tipo <> upper(replace(btrim(tipo), ' ', '_'));
UPDATE licenca SET observacoes = concat_ws(E'\n', observacoes, 'Tipo original: ' || tipo), tipo = 'OUTRAS'
  WHERE tipo IS NOT NULL
    AND tipo NOT IN ('EXPORTACAO','REGISTRO_ESPECIAL','SANITARIA','FITOSSANITARIA','AMBIENTAL','PRODUTOS_CONTROLADOS','OUTRAS');

-- Orgao: correspondencia exata (sem diferenciar caixa) com sigla ou nome; o orgao do Tenant prevalece
-- sobre o global. Sem correspondencia, o texto original fica em orgao_legado.
UPDATE licenca l SET orgao_regulador_id = (
    SELECT o.id FROM orgao_regulador o
     WHERE (o.organization_id IS NULL OR o.organization_id = l.organization_id)
       AND (upper(o.sigla) = upper(btrim(l.orgao)) OR upper(o.nome) = upper(btrim(l.orgao)))
     ORDER BY (o.organization_id IS NULL), o.sigla
     LIMIT 1)
  WHERE l.orgao IS NOT NULL AND btrim(l.orgao) <> '' AND l.orgao_regulador_id IS NULL;
UPDATE licenca SET orgao_legado = orgao
  WHERE orgao IS NOT NULL AND btrim(orgao) <> '' AND orgao_regulador_id IS NULL AND orgao_legado IS NULL;

ALTER TABLE licenca FORCE ROW LEVEL SECURITY;

ALTER TABLE licenca DROP CONSTRAINT IF EXISTS ck_licenca_status;
ALTER TABLE licenca ADD CONSTRAINT ck_licenca_status
  CHECK (status IN ('ATIVA','PENDENTE','EM_RENOVACAO','SUSPENSA','VENCIDA','CANCELADA'));
ALTER TABLE licenca DROP CONSTRAINT IF EXISTS ck_licenca_tipo;
ALTER TABLE licenca ADD CONSTRAINT ck_licenca_tipo
  CHECK (tipo IS NULL OR tipo IN ('EXPORTACAO','REGISTRO_ESPECIAL','SANITARIA','FITOSSANITARIA','AMBIENTAL','PRODUTOS_CONTROLADOS','OUTRAS'));
ALTER TABLE licenca DROP CONSTRAINT IF EXISTS ck_licenca_risco;
ALTER TABLE licenca ADD CONSTRAINT ck_licenca_risco
  CHECK (risco IS NULL OR risco IN ('MUITO_BAIXO','BAIXO','MEDIO','ALTO','CRITICO'));
ALTER TABLE licenca DROP CONSTRAINT IF EXISTS ck_licenca_score;
ALTER TABLE licenca ADD CONSTRAINT ck_licenca_score
  CHECK (score_compliance IS NULL OR score_compliance BETWEEN 0 AND 100);

-- Numero oficial unico por orgao (somente quando ambos existem).
CREATE UNIQUE INDEX IF NOT EXISTS ux_licenca_numero_oficial_orgao
  ON licenca (organization_id, orgao_regulador_id, numero_oficial)
  WHERE numero_oficial IS NOT NULL AND orgao_regulador_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_licenca_org_orgao ON licenca (organization_id, orgao_regulador_id);
CREATE INDEX IF NOT EXISTS idx_licenca_org_export ON licenca (organization_id, export_id);
