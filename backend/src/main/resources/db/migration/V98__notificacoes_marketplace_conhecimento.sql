-- V98: Central de Notificacoes (prioridade, categoria, canal, leitura por usuario), Marketplace de conectores
-- (ativacao por Tenant, interesse e avaliacoes) e Central de Conhecimento (conteudo global + artigos do Tenant).

-- Notificacoes: classificacao e leitura individual das notificacoes enviadas a todo o Tenant (user_id NULL).
ALTER TABLE app_notification ADD COLUMN IF NOT EXISTS prioridade text;
ALTER TABLE app_notification ADD COLUMN IF NOT EXISTS categoria text;
ALTER TABLE app_notification ADD COLUMN IF NOT EXISTS canal text;
ALTER TABLE app_notification ADD COLUMN IF NOT EXISTS origem text;
ALTER TABLE app_notification ADD COLUMN IF NOT EXISTS link text;
CREATE INDEX IF NOT EXISTS idx_app_notification_org_user ON app_notification (organization_id, user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS app_notification_leitura (
  notification_id uuid NOT NULL REFERENCES app_notification(id) ON DELETE CASCADE,
  organization_id uuid NOT NULL,
  user_id uuid NOT NULL,
  lida_em timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (notification_id, user_id)
);
CREATE INDEX IF NOT EXISTS idx_app_notification_leitura_user ON app_notification_leitura (organization_id, user_id);

-- Marketplace: interesse por Tenant (RLS); avaliacoes agregadas entre Tenants (sem dados sensiveis).
CREATE TABLE IF NOT EXISTS marketplace_interesse (
  organization_id uuid NOT NULL,
  conector text NOT NULL,
  user_id uuid NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, conector, user_id)
);
CREATE TABLE IF NOT EXISTS marketplace_avaliacao (
  conector text NOT NULL,
  organization_id uuid NOT NULL,
  user_id uuid NOT NULL,
  nota integer NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (conector, organization_id, user_id),
  CONSTRAINT ck_marketplace_avaliacao_nota CHECK (nota BETWEEN 1 AND 5)
);

-- Central de Conhecimento: conteudo global da plataforma (somente leitura) + artigos proprios do Tenant (RLS).
CREATE TABLE IF NOT EXISTS conhecimento_artigo_global (
  id uuid PRIMARY KEY,
  tipo text NOT NULL,
  titulo text NOT NULL,
  resumo text NOT NULL,
  conteudo text NOT NULL,
  nivel text NOT NULL,
  autor text NOT NULL,
  tags text NOT NULL DEFAULT '',
  video_url text,
  rota text,
  updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS conhecimento_artigo (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  tipo text NOT NULL,
  titulo text NOT NULL,
  resumo text NOT NULL,
  conteudo text NOT NULL,
  nivel text NOT NULL,
  autor text NOT NULL,
  tags text NOT NULL DEFAULT '',
  video_url text,
  rota text,
  publicado boolean NOT NULL DEFAULT true,
  origem text NOT NULL DEFAULT 'MANUAL',
  version bigint NOT NULL DEFAULT 0,
  created_by uuid,
  created_at timestamptz NOT NULL DEFAULT now(),
  updated_at timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT ck_conhecimento_artigo_tipo CHECK (tipo IN ('DOCUMENTACAO','FAQ','VIDEO','BOAS_PRATICAS')),
  CONSTRAINT ck_conhecimento_artigo_nivel CHECK (nivel IN ('BASICO','INTERMEDIARIO','AVANCADO')),
  CONSTRAINT ck_conhecimento_artigo_origem CHECK (origem IN ('MANUAL','IA'))
);
CREATE TABLE IF NOT EXISTS conhecimento_visualizacao (
  id uuid PRIMARY KEY,
  organization_id uuid NOT NULL,
  artigo_id uuid NOT NULL,
  user_id uuid,
  visto_em timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_conhecimento_visualizacao ON conhecimento_visualizacao (organization_id, artigo_id);
CREATE TABLE IF NOT EXISTS conhecimento_avaliacao (
  organization_id uuid NOT NULL,
  artigo_id uuid NOT NULL,
  user_id uuid NOT NULL,
  nota integer NOT NULL,
  updated_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (organization_id, artigo_id, user_id),
  CONSTRAINT ck_conhecimento_avaliacao_nota CHECK (nota BETWEEN 1 AND 5)
);

DO $$
DECLARE t text;
BEGIN
  FOREACH t IN ARRAY ARRAY['app_notification_leitura','marketplace_interesse','conhecimento_artigo',
                           'conhecimento_visualizacao','conhecimento_avaliacao'] LOOP
    EXECUTE format('ALTER TABLE %I ENABLE ROW LEVEL SECURITY', t);
    EXECUTE format('ALTER TABLE %I FORCE ROW LEVEL SECURITY', t);
    EXECUTE format('DROP POLICY IF EXISTS %I ON %I', t || '_isolation', t);
    EXECUTE format('CREATE POLICY %I ON %I USING (organization_id = NULLIF(current_setting(''app.current_organization'', true), '''')::uuid)'
      || ' WITH CHECK (organization_id = NULLIF(current_setting(''app.current_organization'', true), '''')::uuid)', t || '_isolation', t);
  END LOOP;
  IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'eip_app') THEN
    GRANT SELECT, INSERT, UPDATE, DELETE ON app_notification_leitura, marketplace_interesse,
      marketplace_avaliacao, conhecimento_artigo, conhecimento_visualizacao, conhecimento_avaliacao TO eip_app;
    GRANT SELECT ON conhecimento_artigo_global TO eip_app;
  END IF;
END $$;

-- Conteudo global inicial (pt-BR). Mantido pela plataforma; os Tenants podem acrescentar os proprios artigos.
INSERT INTO conhecimento_artigo_global (id, tipo, titulo, resumo, conteudo, nivel, autor, tags, rota) VALUES
('00000000-0000-0000-0000-00000000a001', 'DOCUMENTACAO', 'Como criar uma nova exportação',
 'Passo a passo para registrar uma operação de exportação no EIP, do cliente ao embarque.',
 E'## Antes de começar\nCadastre o **cliente importador** (Clientes > Visão 360) e o **produto** com NCM (Produtos). Esses dados aparecem como combos na exportação.\n\n## Passo a passo\n1. Acesse **Exportações > Nova Exportação**.\n2. Selecione o cliente, o país de destino e o Incoterm.\n3. Inclua os itens: produto, quantidade, unidade e preço unitário. O valor total é calculado.\n4. Salve como **Rascunho** para revisar e depois **Confirme**.\n5. Crie o **embarque** (Logística > Embarques) com portos, navio e ETD/ETA.\n6. Gere os documentos: Commercial Invoice, Packing List, BL e certificados.\n\n## Dicas\n- Use **Preencher com IA** para ler uma proforma ou pedido e sugerir os campos.\n- O Command Center mostra a situação de cada exportação confirmada.',
 'BASICO', 'Equipe EIP', 'exportação,cadastro,primeiros passos', '/home-logged/exportacao/novo'),
('00000000-0000-0000-0000-00000000a002', 'FAQ', 'Perguntas frequentes sobre DU-E',
 'Respostas para as dúvidas mais comuns sobre a Declaração Única de Exportação.',
 E'**O que é a DU-E?** Documento eletrônico do Portal Único Siscomex que reúne as informações aduaneiras, administrativas, comerciais, fiscais e logísticas da exportação. Substituiu o RE e a DE.\n\n**Quando registrar?** Antes da presença de carga no recinto alfandegado. A DU-E pode ser registrada com base na NF-e de exportação.\n\n**Qual a relação com a NF-e?** Cada item da DU-E referencia itens da NF-e; divergências de NCM, quantidade ou valor geram exigências.\n\n**O que é o CCT?** Controle de Carga e Trânsito: registra a recepção e o embarque da carga vinculada à DU-E.\n\n**Como acompanhar no EIP?** Em Integrações > Siscomex, com a credencial do Portal Único, consulte a situação da DU-E pelo número.',
 'INTERMEDIARIO', 'Compliance Team', 'DU-E,Siscomex,Portal Único,aduana', '/home-logged/integracoes/siscomex'),
('00000000-0000-0000-0000-00000000a003', 'FAQ', 'FAQ: Classificação NCM',
 'Perguntas frequentes sobre classificação fiscal de mercadorias na NCM.',
 E'**O que é a NCM?** Nomenclatura Comum do Mercosul, com 8 dígitos, baseada no Sistema Harmonizado (SH) da OMA (6 primeiros dígitos).\n\n**Por que é importante?** Define tratamento administrativo (LPCO), benefícios fiscais e estatísticas. Erro de NCM gera exigência na DU-E e pode bloquear o embarque.\n\n**Como classificar?** Siga as Regras Gerais de Interpretação (RGI) do SH, as Notas de Seção e de Capítulo e as Notas Explicativas. Em caso de dúvida, consulte a Receita Federal (Solução de Consulta).\n\n**No EIP:** o NCM fica no cadastro do produto (máscara 0000.00.00) e é usado em exportações, certificados e no cálculo ESG.',
 'INTERMEDIARIO', 'Compliance Team', 'NCM,classificação fiscal,SH', '/home-logged/produtos/ncm'),
('00000000-0000-0000-0000-00000000a004', 'DOCUMENTACAO', 'Guia de Packing List',
 'Como preencher corretamente o Packing List e evitar divergências com a invoice.',
 E'O **Packing List** detalha como a mercadoria está embalada: volumes, tipo de embalagem, pesos líquido e bruto, dimensões e marcas.\n\n## Campos essenciais\n- Exportador, importador e referência da Commercial Invoice.\n- Número e tipo de volumes (sacas, pallets, big bags, containers).\n- Peso líquido e bruto por volume e total; cubagem (m³).\n- Container e lacre, quando houver.\n\n## Conferências\n- Os pesos devem bater com a invoice e o BL. O EIP calcula a **divergência de peso** entre packing list e invoice.\n- O peso líquido do packing list também alimenta a pegada de carbono no ESG.\n\nUse **Preencher com IA** para ler um packing list em PDF.',
 'BASICO', 'Equipe EIP', 'packing list,documentos,peso', '/home-logged/documentos/packing-list'),
('00000000-0000-0000-0000-00000000a005', 'DOCUMENTACAO', 'Entendendo câmbio e hedge',
 'Contratos de câmbio, ACC/ACE, PTAX e estratégias de proteção cambial para exportadores.',
 E'## Contrato de câmbio\nA receita de exportação em moeda estrangeira é convertida em reais por contrato de câmbio com banco autorizado.\n\n## ACC e ACE\n- **ACC** (Adiantamento sobre Contrato de Câmbio): antecipação antes do embarque, para financiar a produção.\n- **ACE** (Adiantamento sobre Cambiais Entregues): antecipação após o embarque, com os documentos entregues.\n\n## PTAX\nTaxa média calculada pelo Banco Central, usada como referência. O EIP consulta a PTAX oficial (Integrações > BACEN).\n\n## Hedge\nTravas com NDF, opções ou futuros reduzem o risco de variação. Defina a política de hedge pelo fluxo de recebimentos previstos.',
 'AVANCADO', 'Equipe Financeira', 'câmbio,ACC,ACE,PTAX,hedge', '/home-logged/financeiro/cambio'),
('00000000-0000-0000-0000-00000000a006', 'FAQ', 'FAQ: Pagamentos internacionais',
 'Modalidades de pagamento na exportação e seus riscos.',
 E'**Pagamento antecipado:** menor risco para o exportador; o importador paga antes do embarque.\n\n**Carta de Crédito (L/C):** o banco do importador garante o pagamento contra a apresentação dos documentos exigidos. Atenção às discrepâncias documentais.\n\n**Cobrança documentária:** os documentos são entregues ao importador contra pagamento (D/P) ou aceite de saque (D/A).\n\n**Remessa sem saque (open account):** maior risco; use com clientes de histórico e, se possível, seguro de crédito.\n\n**No EIP:** registre os recebimentos em Financeiro; os vencidos entram no score de risco do cliente (Visão 360).',
 'INTERMEDIARIO', 'Equipe Financeira', 'pagamento,carta de crédito,cobrança', '/home-logged/financeiro/contas-receber'),
('00000000-0000-0000-0000-00000000a007', 'BOAS_PRATICAS', 'Incoterms 2020 na prática',
 'Como escolher o Incoterm certo e o que muda em custo, risco e documentação.',
 E'Os **Incoterms 2020** (ICC) definem a divisão de custos e riscos entre vendedor e comprador.\n\n- **EXW**: comprador assume tudo a partir do estabelecimento do vendedor (pouco usado na exportação brasileira, pois o exportador precisa fazer o despacho).\n- **FCA**: entrega ao transportador indicado pelo comprador. Recomendado para carga conteinerizada.\n- **FOB**: entrega a bordo do navio no porto de embarque. Só para transporte marítimo/hidroviário.\n- **CFR / CIF**: vendedor paga o frete (e o seguro, no CIF) até o porto de destino; o risco passa no embarque.\n- **CPT / CIP**: equivalentes multimodais do CFR/CIF; no CIP o seguro mínimo é cobertura ampla (cláusula A).\n- **DAP / DPU / DDP**: entrega no destino; no DDP o vendedor paga também os tributos de importação.\n\nRegistre o Incoterm na exportação: ele aparece na invoice e nos relatórios.',
 'INTERMEDIARIO', 'Equipe EIP', 'Incoterms,FOB,CIF,FCA', NULL),
('00000000-0000-0000-0000-00000000a008', 'BOAS_PRATICAS', 'Boas práticas para gestão de compliance',
 'Due diligence, sanções e licenças: rotina mínima para exportar com segurança.',
 E'1. **Due diligence de contrapartes**: faça screening de clientes e fornecedores antes da primeira operação (Compliance > Due Diligence).\n2. **Listas de sanções**: repita a verificação periodicamente; um match bloqueia a exportação até a resolução.\n3. **Licenças e LPCO**: mantenha licenças regulatórias vigentes e acompanhe vencimentos (Compliance > Licenças).\n4. **Regulamentações**: acompanhe as normas dos países de destino (Compliance > Regulamentações).\n5. **Automação**: crie regras para avisar sobre licenças vencendo, screenings de alto risco e matches de sanção.\n6. **Evidências**: anexe documentos e registre decisões; o histórico vira trilha de auditoria.',
 'INTERMEDIARIO', 'Compliance Team', 'compliance,sanções,due diligence,licenças', '/home-logged/compliance/due-diligence'),
('00000000-0000-0000-0000-00000000a009', 'BOAS_PRATICAS', 'Otimizando custos logísticos',
 'Frete, armazenagem, demurrage e escolha de porto: onde está a economia.',
 E'- **Planeje o booking** com antecedência e compare armadores por rota e transit time.\n- **Evite demurrage e detention**: controle o free time dos containers e o deadline do terminal.\n- **Escolha do porto**: considere custo de frete interno, filas e janelas de atracação.\n- **Consolidação**: em volumes menores, avalie LCL ou consolidação com outros embarques.\n- **Documentação no prazo**: documentos incompletos a poucos dias do ETD são a principal causa de rolagem de carga. O Command Center sinaliza esses casos.\n- **Indicadores**: acompanhe OTIF e ciclo médio para negociar com transportadoras.',
 'INTERMEDIARIO', 'Equipe Logística', 'frete,demurrage,porto,logística', '/home-logged/command-center'),
('00000000-0000-0000-0000-00000000a010', 'DOCUMENTACAO', 'Certificados de origem e fitossanitários',
 'Quando cada certificado é exigido e como evitar rejeições no destino.',
 E'## Certificado de Origem\nComprova a origem da mercadoria para obter preferência tarifária em acordos (Mercosul, ALADI, Mercosul-UE quando vigente). Emitido por entidades habilitadas (federações e associações comerciais).\n\n## Certificado Fitossanitário\nEmitido pelo MAPA para produtos vegetais, atesta que a carga atende aos requisitos fitossanitários do país importador. Solicitado via Portal Único (LPCO).\n\n## Outros\nSanitário, Halal, Kosher, Orgânico, Análise Laboratorial e Fumigação, conforme o produto e o destino.\n\n**No EIP:** em Documentos > Certificados, acompanhe validade e vínculo com a exportação; o score de conformidade aponta risco de rejeição.',
 'INTERMEDIARIO', 'Compliance Team', 'certificado de origem,fitossanitário,MAPA,LPCO', '/home-logged/documentos/certificados'),
('00000000-0000-0000-0000-00000000a011', 'DOCUMENTACAO', 'Configuração inicial da plataforma',
 'Checklist para começar a usar o EIP: empresa, usuários, cadastros e integrações.',
 E'1. **Empresa**: complete os dados da pessoa jurídica (CNPJ, endereço, responsáveis).\n2. **Usuários e perfis**: convide a equipe e defina os perfis de acesso por tela.\n3. **Cadastros base**: clientes, produtos (com NCM), portos, transportadoras e navios.\n4. **Integrações**: configure a credencial do Portal Único Siscomex; a PTAX do BACEN funciona sem credencial.\n5. **Automação**: ative regras de exemplo (licenças vencendo, embarques atrasados, recebimentos vencidos).\n6. **Dashboards**: use o gerador com IA para montar o painel da diretoria.',
 'BASICO', 'Equipe EIP', 'configuração,onboarding,usuários', '/home-logged/integracoes/status'),
('00000000-0000-0000-0000-00000000a012', 'BOAS_PRATICAS', 'Drawback e benefícios fiscais na exportação',
 'Visão geral de drawback, imunidades e créditos tributários para exportadores.',
 E'- **Imunidade e não incidência**: exportações não sofrem incidência de ICMS, IPI, PIS e COFINS sobre a receita, mantendo-se o direito ao crédito dos insumos.\n- **Drawback suspensão**: suspende tributos na aquisição de insumos usados em produtos exportados; exige ato concessório e comprovação da exportação.\n- **Drawback isenção**: isenta a reposição de insumos usados em exportações já realizadas.\n- **Reintegra**: devolve parte do custo tributário residual, quando o percentual vigente for maior que zero.\n\nConsulte o contador: as regras mudam e dependem do regime tributário da empresa.',
 'AVANCADO', 'Equipe Financeira', 'drawback,tributos,benefícios fiscais', NULL)
ON CONFLICT (id) DO NOTHING;
