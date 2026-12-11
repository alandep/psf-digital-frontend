-- V83__compliance_screening_evolucao.sql
-- Evolui a tabela screening (V11) para a tela Due Diligence: tipo de screening, pais e tipo de pessoa da
-- entidade, analista, prazo de SLA e resolucao estruturada. Todas as colunas novas sao anulaveis (ou tem
-- default), nenhuma linha e apagada. O status legado APROVADO/REPROVADO migra para CONCLUIDO + resolucao;
-- PENDENTE e EM_ANALISE permanecem. SINALIZADO e EXPIRADO sao derivados pelo Motor_Screening, nao gravados.

ALTER TABLE screening ADD COLUMN IF NOT EXISTS tipo_screening       text;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS entidade_pais        text;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS entidade_tipo_pessoa text;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS analista_id          uuid;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS prazo_sla            date;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS resolucao            text;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS justificativa        text;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS resolvido_em         timestamptz;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS resolvido_por        uuid;

-- A tabela ja possui version (V11) e updated_at (V11); IF NOT EXISTS mantem a migration idempotente.
ALTER TABLE screening ADD COLUMN IF NOT EXISTS version    bigint      NOT NULL DEFAULT 0;
ALTER TABLE screening ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE screening DROP CONSTRAINT IF EXISTS ck_screening_tipo_screening;
ALTER TABLE screening ADD CONSTRAINT ck_screening_tipo_screening
  CHECK (tipo_screening IS NULL OR tipo_screening IN ('PEP','KYC','AML','SANCOES'));
ALTER TABLE screening DROP CONSTRAINT IF EXISTS ck_screening_entidade_tipo_pessoa;
ALTER TABLE screening ADD CONSTRAINT ck_screening_entidade_tipo_pessoa
  CHECK (entidade_tipo_pessoa IS NULL OR entidade_tipo_pessoa IN ('PESSOA','EMPRESA'));
ALTER TABLE screening DROP CONSTRAINT IF EXISTS ck_screening_resolucao;
ALTER TABLE screening ADD CONSTRAINT ck_screening_resolucao
  CHECK (resolucao IS NULL OR resolucao IN ('APROVAR','REJEITAR','ESCALAR'));

CREATE INDEX IF NOT EXISTS idx_screening_org_tipo   ON screening (organization_id, tipo_screening);
CREATE INDEX IF NOT EXISTS idx_screening_org_prazo  ON screening (organization_id, prazo_sla);

-- Migracao de status. screening tem RLS FORCE (V11) e a migration roda sem app.current_organization,
-- entao o dono da tabela precisa sair do FORCE apenas durante o UPDATE (mesma transacao do Flyway);
-- o FORCE e restaurado logo em seguida. O UPDATE e por linha, sem DELETE: a contagem nao muda.
ALTER TABLE screening NO FORCE ROW LEVEL SECURITY;

UPDATE screening
   SET status        = 'CONCLUIDO',
       resolucao     = 'APROVAR',
       resolvido_em  = COALESCE(resolvido_em, updated_at)
 WHERE status = 'APROVADO';

UPDATE screening
   SET status        = 'CONCLUIDO',
       resolucao     = 'REJEITAR',
       resolvido_em  = COALESCE(resolvido_em, updated_at)
 WHERE status = 'REPROVADO';

ALTER TABLE screening FORCE ROW LEVEL SECURITY;
