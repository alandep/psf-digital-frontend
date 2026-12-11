-- Rodada 10: Simulador de Rentabilidade, Cenarios e Trade Finance (por Tenant, RLS FORCE).

-- Simulacoes salvas (entrada + resultado calculado pelo servidor e a origem de cada custo).
CREATE TABLE IF NOT EXISTS rentabilidade_simulacao (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    product_id      uuid,
    produto         text NOT NULL,
    pais_destino    text NOT NULL,
    volume          numeric(18,3) NOT NULL,
    unidade         text NOT NULL,
    moeda           text NOT NULL,
    cambio          numeric(18,6) NOT NULL,
    receita_brl     numeric(18,2) NOT NULL,
    custo_total_brl numeric(18,2) NOT NULL,
    margem_brl      numeric(18,2) NOT NULL,
    margem_pct      numeric(9,2) NOT NULL,
    entrada         jsonb NOT NULL,
    resultado       jsonb NOT NULL,
    created_by      uuid,
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_rent_simulacao_org ON rentabilidade_simulacao (organization_id, created_at DESC);

-- Cenarios de rentabilidade (BASE/OTIMISTA/CONSERVADOR/ADVERSO) comparaveis por produto e destino.
CREATE TABLE IF NOT EXISTS rentabilidade_cenario (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    nome            text NOT NULL,
    tipo            text NOT NULL,
    descricao       text,
    product_id      uuid,
    produto         text NOT NULL,
    pais_destino    text NOT NULL,
    volume          numeric(18,3) NOT NULL,
    preco_unitario  numeric(18,4) NOT NULL,
    moeda           text NOT NULL DEFAULT 'USD',
    cambio          numeric(18,6) NOT NULL,
    frete           numeric(18,2) NOT NULL DEFAULT 0,
    custo_produto   numeric(18,2) NOT NULL DEFAULT 0,
    outros_custos   numeric(18,2) NOT NULL DEFAULT 0,
    receita         numeric(18,2) NOT NULL,
    custo_total     numeric(18,2) NOT NULL,
    margem          numeric(18,2) NOT NULL,
    margem_pct      numeric(9,2) NOT NULL,
    risco           text NOT NULL,
    version         bigint NOT NULL DEFAULT 0,
    created_by      uuid,
    created_by_nome text,
    created_at      timestamptz NOT NULL DEFAULT now(),
    updated_at      timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_rent_cenario_tipo CHECK (tipo IN ('BASE','OTIMISTA','CONSERVADOR','ADVERSO'))
);
CREATE INDEX IF NOT EXISTS idx_rent_cenario_org ON rentabilidade_cenario (organization_id, produto, pais_destino);

-- Instrumentos de Trade Finance (carta de credito, cobranca documentaria, garantias, SBLC, aval).
CREATE TABLE IF NOT EXISTS trade_finance_instrumento (
    id                  uuid PRIMARY KEY,
    organization_id     uuid NOT NULL,
    numero              text NOT NULL,
    tipo                text NOT NULL,
    status              text NOT NULL DEFAULT 'EM_NEGOCIACAO',
    banco               text NOT NULL,
    banco_avisador      text,
    banco_confirmador   text,
    legal_entity_id     uuid,
    beneficiario        text NOT NULL,
    customer_id         uuid,
    ordenante           text NOT NULL,
    valor               numeric(18,2) NOT NULL,
    moeda               text NOT NULL,
    data_emissao        date NOT NULL,
    data_vencimento     date NOT NULL,
    contrato_id         uuid,
    contrato_numero     text,
    export_id           uuid,
    incoterm            text,
    porto_embarque      text,
    porto_descarga      text,
    embarque_parcial    boolean NOT NULL DEFAULT false,
    transbordo          boolean NOT NULL DEFAULT false,
    documentos_exigidos jsonb NOT NULL DEFAULT '[]'::jsonb,
    descricao           text,
    emendas             int NOT NULL DEFAULT 0,
    ultima_emenda       date,
    version             bigint NOT NULL DEFAULT 0,
    created_by          uuid,
    created_at          timestamptz NOT NULL DEFAULT now(),
    updated_at          timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT ck_tf_tipo CHECK (tipo IN ('LC','COBRANCA_DOCUMENTARIA','GARANTIA_BANCARIA','SBLC','AVAL')),
    CONSTRAINT ck_tf_status CHECK (status IN ('EM_NEGOCIACAO','PENDENTE','ATIVA','UTILIZADA','CANCELADA')),
    CONSTRAINT ck_tf_valor CHECK (valor > 0),
    CONSTRAINT ck_tf_datas CHECK (data_vencimento >= data_emissao)
);
CREATE UNIQUE INDEX IF NOT EXISTS ux_tf_numero ON trade_finance_instrumento (organization_id, lower(numero));
CREATE INDEX IF NOT EXISTS idx_tf_org_venc ON trade_finance_instrumento (organization_id, data_vencimento);

CREATE TABLE IF NOT EXISTS trade_finance_evento (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL,
    instrumento_id  uuid NOT NULL REFERENCES trade_finance_instrumento(id) ON DELETE CASCADE,
    evento          text NOT NULL,
    detalhes        text,
    usuario_id      uuid,
    usuario_nome    text,
    created_at      timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_tf_evento ON trade_finance_evento (instrumento_id, created_at);

DO $$
DECLARE t text;
BEGIN
    FOREACH t IN ARRAY ARRAY['rentabilidade_simulacao','rentabilidade_cenario','trade_finance_instrumento','trade_finance_evento'] LOOP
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
