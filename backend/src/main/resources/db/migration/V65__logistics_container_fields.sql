-- V65__logistics_container_fields.sql
-- Tela Containers: estende a tabela container (a mesma usada pela aba Containers do embarque, sem duplicar o cadastro).
-- Todas as colunas novas sao anulaveis ou tem valor padrao; nenhuma linha e apagada. A coluna legada
-- `tipo` (20GP/40HC/40HQ/BULK) ja e anulavel desde a V9 e continua preenchida pela aba do embarque.
-- RLS/policies do container ja estao definidas na V9 e nao mudam.
ALTER TABLE container ADD COLUMN IF NOT EXISTS tamanho              varchar(10);
ALTER TABLE container ADD COLUMN IF NOT EXISTS tipo_equipamento     varchar(20);
ALTER TABLE container ADD COLUMN IF NOT EXISTS status               varchar(20) NOT NULL DEFAULT 'RESERVADO';
ALTER TABLE container ADD COLUMN IF NOT EXISTS navio_id             uuid;
ALTER TABLE container ADD COLUMN IF NOT EXISTS booking_number       text;
ALTER TABLE container ADD COLUMN IF NOT EXISTS bill_of_lading_id    uuid;
ALTER TABLE container ADD COLUMN IF NOT EXISTS commodity_id         uuid;
ALTER TABLE container ADD COLUMN IF NOT EXISTS shipper_id           uuid;
ALTER TABLE container ADD COLUMN IF NOT EXISTS consignee_id         uuid;
ALTER TABLE container ADD COLUMN IF NOT EXISTS porto_origem_id      uuid;
ALTER TABLE container ADD COLUMN IF NOT EXISTS porto_destino_id     uuid;
ALTER TABLE container ADD COLUMN IF NOT EXISTS free_days            integer NOT NULL DEFAULT 0;
ALTER TABLE container ADD COLUMN IF NOT EXISTS taxa_demurrage       numeric(18,2) NOT NULL DEFAULT 0;
ALTER TABLE container ADD COLUMN IF NOT EXISTS moeda                varchar(3) NOT NULL DEFAULT 'USD';
ALTER TABLE container ADD COLUMN IF NOT EXISTS free_days_detention  integer;
ALTER TABLE container ADD COLUMN IF NOT EXISTS taxa_detention       numeric(18,2);
ALTER TABLE container ADD COLUMN IF NOT EXISTS data_gate_in         date;
ALTER TABLE container ADD COLUMN IF NOT EXISTS data_embarque        date;
ALTER TABLE container ADD COLUMN IF NOT EXISTS data_descarga        date;
ALTER TABLE container ADD COLUMN IF NOT EXISTS data_gate_out        date;
ALTER TABLE container ADD COLUMN IF NOT EXISTS data_devolucao       date;
ALTER TABLE container ADD COLUMN IF NOT EXISTS version              bigint NOT NULL DEFAULT 0;
ALTER TABLE container ADD COLUMN IF NOT EXISTS updated_at           timestamptz NOT NULL DEFAULT now();
ALTER TABLE container ADD COLUMN IF NOT EXISTS created_by           uuid;

-- A tabela container deixa de exigir embarque na tela Containers (container sem embarque). A coluna ja era
-- anulavel desde a V9; o comando abaixo e idempotente.
ALTER TABLE container ALTER COLUMN embarque_id DROP NOT NULL;

-- Status das linhas existentes a partir do embarque (EM_TRANSITO->EM_TRANSITO, ENTREGUE->CHEGOU, demais RESERVADO).
UPDATE container c
SET status = CASE e.status
               WHEN 'EM_TRANSITO' THEN 'EM_TRANSITO'
               WHEN 'ENTREGUE' THEN 'CHEGOU'
               ELSE 'RESERVADO'
             END
FROM embarque e
WHERE e.id = c.embarque_id AND c.status = 'RESERVADO';

-- Mapa legado -> tela (design, ponto de atencao A2): 20GP -> 20FT/DRY; 40HC e 40HQ -> 40HC/DRY; BULK -> sem dado.
UPDATE container SET tamanho = '20FT', tipo_equipamento = 'DRY' WHERE tipo = '20GP' AND tamanho IS NULL;
UPDATE container SET tamanho = '40HC', tipo_equipamento = 'DRY' WHERE tipo IN ('40HC', '40HQ') AND tamanho IS NULL;

-- Unicidade do numero por Tenant entre containers nao DEVOLVIDO. Linhas pre-existentes que repetem o numero em
-- embarques diferentes (seed/dev) mantem a primeira e sufixam as demais, sem apagar linhas (mesmo padrao da V50).
WITH dup AS (
  SELECT id,
         row_number() OVER (PARTITION BY organization_id, numero ORDER BY created_at, id) AS rn
  FROM container
  WHERE numero IS NOT NULL AND status <> 'DEVOLVIDO'
)
UPDATE container c
SET numero = c.numero || '-DUP' || dup.rn
FROM dup
WHERE c.id = dup.id AND dup.rn > 1;

ALTER TABLE container DROP CONSTRAINT IF EXISTS ck_container_status;
ALTER TABLE container ADD CONSTRAINT ck_container_status CHECK (status IN
  ('RESERVADO','GATE_IN','CARREGADO','EM_TRANSITO','CHEGOU','GATE_OUT','DEVOLVIDO','RETIDO'));
ALTER TABLE container DROP CONSTRAINT IF EXISTS ck_container_tamanho;
ALTER TABLE container ADD CONSTRAINT ck_container_tamanho CHECK (tamanho IS NULL OR tamanho IN
  ('20FT','40FT','40HC','45HC'));
ALTER TABLE container DROP CONSTRAINT IF EXISTS ck_container_tipo_equipamento;
ALTER TABLE container ADD CONSTRAINT ck_container_tipo_equipamento CHECK (tipo_equipamento IS NULL OR
  tipo_equipamento IN ('DRY','REEFER','OPEN_TOP','FLAT_RACK','TANK'));
ALTER TABLE container DROP CONSTRAINT IF EXISTS ck_container_valores_nao_negativos;
ALTER TABLE container ADD CONSTRAINT ck_container_valores_nao_negativos CHECK (free_days >= 0
  AND taxa_demurrage >= 0 AND (free_days_detention IS NULL OR free_days_detention >= 0)
  AND (taxa_detention IS NULL OR taxa_detention >= 0));

CREATE UNIQUE INDEX IF NOT EXISTS ux_container_org_numero_ativo
  ON container (organization_id, numero) WHERE numero IS NOT NULL AND status <> 'DEVOLVIDO';
CREATE INDEX IF NOT EXISTS idx_container_org_status ON container (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_container_org_navio ON container (organization_id, navio_id);

-- Controle otimista unico: toda alteracao da linha (tela Containers ou aba Containers do embarque, via JPA) incrementa
-- `version` e atualiza `updated_at`. A tela Containers atualiza com `WHERE version = ?` e compara o resultado.
CREATE OR REPLACE FUNCTION container_touch_version() RETURNS trigger AS $fn$
BEGIN
  NEW.version := OLD.version + 1;
  NEW.updated_at := now();
  RETURN NEW;
END;
$fn$ LANGUAGE plpgsql;
DROP TRIGGER IF EXISTS trg_container_touch_version ON container;
CREATE TRIGGER trg_container_touch_version BEFORE UPDATE ON container
  FOR EACH ROW EXECUTE FUNCTION container_touch_version();

-- Entidade de historico: aceita CONTAINER (a V51 limita entity_type por CHECK). NAVIO e adicionado pela V62; esta
-- migration inclui os dois valores para nao depender da ordem de aplicacao entre as telas.
ALTER TABLE logistics_historico_alteracao DROP CONSTRAINT IF EXISTS ck_logistics_historico_entity_type;
ALTER TABLE logistics_historico_alteracao ADD CONSTRAINT ck_logistics_historico_entity_type
  CHECK (entity_type IN ('EMBARQUE','PORTO','TRANSPORTADORA','NAVIO','CONTAINER'));
