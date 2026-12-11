-- Rodada 9: Catalogo de Produtos (extensao de product), Contratos e Templates, Lotes e Rastreabilidade.
-- Tabelas por Tenant com RLS. Campos de detalhe ficam em "dados" (jsonb) e os campos de filtro/regra em colunas.

-- ------------------------------------------------------------------ catalogo (mesma tabela usada pelas exportacoes)
ALTER TABLE product ADD COLUMN IF NOT EXISTS code text;
ALTER TABLE product ADD COLUMN IF NOT EXISTS commodity_type text;
ALTER TABLE product ADD COLUMN IF NOT EXISTS hs_code text;
ALTER TABLE product ADD COLUMN IF NOT EXISTS scientific_name text;
ALTER TABLE product ADD COLUMN IF NOT EXISTS status text NOT NULL DEFAULT 'ACTIVE';
ALTER TABLE product ADD COLUMN IF NOT EXISTS ai_generated boolean NOT NULL DEFAULT false;
ALTER TABLE product ADD COLUMN IF NOT EXISTS ai_confidence integer;
ALTER TABLE product ADD COLUMN IF NOT EXISTS dados jsonb NOT NULL DEFAULT '{}'::jsonb;
ALTER TABLE product ADD COLUMN IF NOT EXISTS version bigint NOT NULL DEFAULT 0;
ALTER TABLE product ADD COLUMN IF NOT EXISTS updated_at timestamptz NOT NULL DEFAULT now();
ALTER TABLE product ADD COLUMN IF NOT EXISTS created_by uuid;
ALTER TABLE product ADD COLUMN IF NOT EXISTS deleted_at timestamptz;
CREATE UNIQUE INDEX IF NOT EXISTS uq_product_org_code ON product (organization_id, lower(code)) WHERE code IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_product_org_status ON product (organization_id, status);

CREATE TABLE IF NOT EXISTS product_version (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    product_id      uuid NOT NULL REFERENCES product(id) ON DELETE CASCADE,
    version         bigint NOT NULL,
    resumo          text,
    campos          text,
    snapshot        jsonb NOT NULL,
    modificado_por  uuid,
    modificado_em   timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_product_version ON product_version (product_id, version DESC);

-- ------------------------------------------------------------------ contratos
CREATE TABLE IF NOT EXISTS contrato (
    id                uuid PRIMARY KEY,
    organization_id   uuid NOT NULL,
    numero            text NOT NULL,
    status            text NOT NULL DEFAULT 'DRAFT',
    exportador_id     uuid,
    exportador_nome   text,
    cliente_id        uuid,
    importador_nome   text NOT NULL,
    importador_pais   text,
    pais_destino      text NOT NULL,
    moeda             text NOT NULL,
    incoterm          text NOT NULL,
    valor_total       numeric(18,2) NOT NULL,
    porto_origem      text,
    porto_destino     text,
    data_contrato     date,
    data_embarque     date,
    frete             numeric(18,2),
    seguro            numeric(18,2),
    manuseio          numeric(18,2),
    template_id       uuid,
    texto             text,
    dados             jsonb NOT NULL DEFAULT '{}'::jsonb,
    version           bigint NOT NULL DEFAULT 0,
    created_by        uuid,
    created_at        timestamptz NOT NULL DEFAULT now(),
    updated_at        timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_contrato_status CHECK (status IN ('DRAFT','ACTIVE','CLOSED','CANCELLED')),
    CONSTRAINT uq_contrato_numero UNIQUE (organization_id, numero)
);
CREATE INDEX IF NOT EXISTS idx_contrato_org_status ON contrato (organization_id, status);

CREATE TABLE IF NOT EXISTS contrato_template (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    codigo          text NOT NULL,
    nome            text NOT NULL,
    commodity       text,
    contract_type   text,
    moeda           text,
    incoterm        text,
    padrao          text,
    ativo           boolean NOT NULL DEFAULT true,
    ia_habilitada   boolean NOT NULL DEFAULT false,
    versao          integer NOT NULL DEFAULT 1,
    dados           jsonb NOT NULL,
    created_by      uuid,
    updated_by      uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_contrato_template_codigo ON contrato_template (organization_id, lower(codigo));

CREATE TABLE IF NOT EXISTS contrato_template_versao (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    template_id     uuid NOT NULL REFERENCES contrato_template(id) ON DELETE CASCADE,
    versao          integer NOT NULL,
    dados           jsonb NOT NULL,
    criado_por      uuid,
    criado_em       timestamptz NOT NULL DEFAULT now()
);

-- ------------------------------------------------------------------ lotes e rastreabilidade
CREATE TABLE IF NOT EXISTS armazem (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    nome            text NOT NULL,
    cidade          text,
    uf              text,
    capacidade_t    numeric(18,3),
    ativo           boolean NOT NULL DEFAULT true,
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_armazem_nome ON armazem (organization_id, lower(nome));

CREATE TABLE IF NOT EXISTS lote (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    numero          text NOT NULL,
    product_id      uuid NOT NULL REFERENCES product(id),
    safra           text NOT NULL,
    armazem_id      uuid NOT NULL REFERENCES armazem(id),
    status          text NOT NULL DEFAULT 'DISPONIVEL',
    quantidade      numeric(18,3) NOT NULL,
    reservado       numeric(18,3) NOT NULL DEFAULT 0,
    exportado       numeric(18,3) NOT NULL DEFAULT 0,
    unidade         text NOT NULL DEFAULT 'kg',
    vencimento      date NOT NULL,
    pais_destino    text,
    secao           text,
    fileira         text,
    posicao         text,
    fazenda         text,
    talhao          text,
    produtor        text,
    data_producao   date,
    cliente_id      uuid,
    export_id       uuid,
    version         bigint NOT NULL DEFAULT 0,
    created_by      uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_lote_status CHECK (status IN ('DISPONIVEL','BLOQUEADO','QUARENTENA','EM_TRANSITO','RESERVADO','ESGOTADO')),
    CONSTRAINT ck_lote_qtd CHECK (quantidade > 0 AND reservado >= 0 AND exportado >= 0 AND reservado + exportado <= quantidade),
    CONSTRAINT uq_lote_numero UNIQUE (organization_id, numero)
);
CREATE INDEX IF NOT EXISTS idx_lote_org_status ON lote (organization_id, status);
CREATE INDEX IF NOT EXISTS idx_lote_export ON lote (export_id);

CREATE TABLE IF NOT EXISTS lote_movimento (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    lote_id         uuid NOT NULL REFERENCES lote(id) ON DELETE CASCADE,
    tipo            text NOT NULL,
    de_status       text,
    para_status     text NOT NULL,
    quantidade      numeric(18,3) NOT NULL DEFAULT 0,
    usuario_id      uuid,
    usuario_nome    text,
    notas           text,
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_lote_movimento ON lote_movimento (lote_id, created_at DESC);

CREATE TABLE IF NOT EXISTS lote_inspecao (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    lote_id         uuid NOT NULL REFERENCES lote(id) ON DELETE CASCADE,
    umidade         numeric(8,3),
    impureza        numeric(8,3),
    proteina        numeric(8,3),
    ph              numeric(6,3),
    peso_hl         numeric(10,3),
    temperatura     numeric(8,3),
    cor             text,
    odor            text,
    pragas          boolean NOT NULL DEFAULT false,
    laudo           text,
    inspetor        text NOT NULL,
    inspecionado_em timestamptz NOT NULL,
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_lote_inspecao ON lote_inspecao (lote_id, inspecionado_em DESC);

CREATE TABLE IF NOT EXISTS lote_evento (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    lote_id         uuid NOT NULL REFERENCES lote(id) ON DELETE CASCADE,
    tipo            text NOT NULL,
    titulo          text NOT NULL,
    descricao       text,
    data            timestamptz NOT NULL,
    local           text,
    responsavel     text,
    observacoes     text,
    created_by      uuid,
    created_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_lote_evento_tipo CHECK (tipo IN ('SAFRA','FAZENDA','COLHEITA','RECEBIMENTO','ARMAZEM','QUALIDADE','CONTAINER',
        'PORTO','NAVIO','EXPORTACAO','CLIENTE'))
);
CREATE INDEX IF NOT EXISTS idx_lote_evento ON lote_evento (lote_id, data);

-- ------------------------------------------------------------------ Detalhes da exportacao (stepper Nova Exportacao)
-- Campos da tela que nao fazem parte do agregado Exportacao (logistica, documentacao exigida, prioridade...).
-- origem: MANUAL | IA (rascunho por linguagem natural) | OCR (documento lido).
CREATE TABLE IF NOT EXISTS export_detalhe (
    export_id       uuid PRIMARY KEY REFERENCES export(id) ON DELETE CASCADE,
    organization_id uuid NOT NULL,
    dados           jsonb NOT NULL DEFAULT '{}'::jsonb,
    origem          text NOT NULL DEFAULT 'MANUAL',
    updated_by      uuid,
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_export_detalhe_origem CHECK (origem IN ('MANUAL','IA','OCR'))
);
CREATE INDEX IF NOT EXISTS idx_export_detalhe_org ON export_detalhe (organization_id, origem);
-- ------------------------------------------------------------------ RLS
DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['product_version','contrato','contrato_template','contrato_template_versao','armazem','lote',
                             'lote_movimento','lote_inspecao','lote_evento','export_detalhe'] LOOP
        EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
        EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
        EXECUTE format('DROP POLICY IF EXISTS %I ON %I', t || '_isolation', t);
        EXECUTE format('CREATE POLICY %I ON %I USING (organization_id = NULLIF(current_setting(''app.current_organization'', true), '''')::uuid) '
                       || 'WITH CHECK (organization_id = NULLIF(current_setting(''app.current_organization'', true), '''')::uuid)', t || '_isolation', t);
        IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
            EXECUTE format('GRANT SELECT, INSERT, UPDATE, DELETE ON %I TO eip_app', t);
        END IF;
    END LOOP;
END $$;
