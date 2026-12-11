# Contratos: Notificações, Marketplace, Conhecimento, Data Explorer e Relatório de Exportações

## Central de Notificações (`/bff/notificacoes`, RBAC `notificacoes/centro`)
Tabela `app_notification` (V15) com `prioridade`, `categoria`, `canal`, `origem`, `link` (V98) e `app_notification_leitura` (leitura individual de notificações enviadas a todo o Tenant).
| Método | Caminho | Descrição |
|---|---|---|
| GET | `?q&canal&prioridade&categoria&status=TODAS\|NAO_LIDAS\|LIDAS` | Últimas 500 notificações visíveis ao usuário (as dele e as do Tenant). |
| GET | `/kpis` | Não lidas, críticas não lidas, hoje, últimos 7 dias. |
| GET | `/recentes?limite=5`, `/nao-lidas` | Sino do cabeçalho (atualiza a cada 60 s e ao abrir). |
| POST | `/{id}/lida`, `/{id}/nao-lida`, `/lidas` | Leitura individual; `/lidas` devolve `{marcadas}`. |
Sem `prioridade` gravada, vale: ERROR → ALTA, WARNING → MEDIA, demais → BAIXA. As regras de Automação gravam prioridade e categoria da regra.

## Marketplace (`/bff/marketplace`, RBAC `marketplace`)
Catálogo fechado em `marketplace.domain.CatalogoConectores`.
- **NATIVO** (funciona hoje): Portal Único Siscomex, MAPA (LPCO), BACEN PTAX, Listas de Sanções, Google Vertex AI, Google Cloud Storage, E-mail, Webhooks.
- **PARCEIRO** (Em breve, com "Tenho interesse"): SAP B1, TOTVS Protheus, Maersk, MSC, CMA CGM, WhatsApp, DocuSign, Power BI, Receita Federal, ANVISA, bancos de câmbio.
- **Estado no Tenant**:
  - ATIVO: recurso incluído, ou credencial cadastrada com último teste sem falha.
  - ERRO: último teste em `integration_check_result` com status INVALID_CREDENTIALS, UNAUTHORIZED, EXPIRED, UNAVAILABLE, TIMEOUT ou RATE_LIMITED.
  - CONFIGURAR: exige credencial ainda não cadastrada. O MAPA usa a credencial do Siscomex.
  - EM_BREVE: conector parceiro.
- **Recomendações**: Siscomex quando o Tenant tem exportações; MAPA quando há produto com NCM nos capítulos 01 a 24.
- **Avaliações**: 1 a 5 estrelas, só em conectores nativos. A média é agregada entre Tenants (`marketplace_avaliacao`, sem dados sensíveis).
| Método | Caminho |
|---|---|
| GET | `/conectores?q&categoria&estado&ordem=NOME\|CATEGORIA\|RECENTES`, `/kpis`, `/categorias` |
| POST | `/conectores/{codigo}/avaliacao {nota}`, `/conectores/{codigo}/interesse {interesse}` |
Não há cobrança: o preço aparece como "Incluído no EIP" (nativos) ou "A definir" (parceiros).

## Central de Conhecimento (`/bff/conhecimento`, RBAC `conhecimento/centro`)
`conhecimento_artigo_global` (12 artigos da plataforma, somente leitura) + `conhecimento_artigo` do Tenant (RLS); visualizações (uma por usuário a cada 30 min) e avaliações por Tenant.
| Método | Caminho | Descrição |
|---|---|---|
| GET | `/artigos?q&tipo&nivel`, `/kpis`, `/destaques` | Busca por relevância (título 5, tags 4, resumo 3, conteúdo 1). |
| GET | `/artigos/{id}` | Conteúdo, minha nota e até 3 relacionados; registra a visualização. |
| POST | `/artigos/{id}/avaliacao {nota}` | 1 a 5. |
| POST/PUT/DELETE | `/artigos[/{id}]` | Só artigos do Tenant. Vídeo exige link HTTPS do YouTube ou Vimeo. |
| POST | `/perguntar {pergunta}` | Vertex AI responde só com os 4 artigos mais relevantes e cita as fontes; sem IA, devolve os resumos. |
| POST | `/ia/rascunho {tema, tipo}` | Rascunho de artigo (JSON validado); não salva. |
O conteúdo é Markdown simples, renderizado com escape de HTML (`MarkdownSimplesPipe`).

## Data Explorer (`/bff/bi/explorer`, RBAC `analytics/data-explorer`)
- **Catálogo fechado** (`bi.domain.CatalogoExplorer`):
  - EXPORTACOES: agrupa por país, cliente, produto, status, incoterm, moeda ou mês; campos valor, custo e margem.
  - EMBARQUES: agrupa por armador, porto de origem, porto de destino, status, modal ou mês do ETD; campos frete, seguro, taxas portuárias e quantidade.
  - FINANCEIRO: agrupa por moeda, tipo, status, contraparte ou mês do vencimento; campo valor.
- **Agregações**: CONTAGEM, SOMA, MEDIA, MINIMO e MAXIMO.
- **Filtros**: igualdade em uma dimensão, mais o período.
- **Segurança**: o SQL é montado só com fragmentos fixos do adapter; valores entram como parâmetros.
| Método | Caminho |
|---|---|
| GET | `/catalogo` (inclui 6 consultas rápidas), `/valores?dataset&dimensao` |
| POST | `/executar` (Consulta), `/ia/planejar {pergunta}` (IA → consulta validada; fallback planejador local), `/exportar.csv\|pdf\|xlsx` |
Consultas salvas: `/bff/bi/consultas` com `queryJson` = Consulta.

## Relatório de Exportações (`/bff/relatorios/exportacoes`, RBAC `relatorios/exportacoes`)
| Método | Caminho |
|---|---|
| GET | `?dataInicio&dataFim&pais&produtoId&clienteId&status&q`, `/resumo`, `/opcoes` |
| GET | `/relatorio.pdf`, `/relatorio.xlsx` (Excel nativo), `/relatorio.csv` |
- **Status**: RASCUNHO, AGUARDANDO_EMBARQUE, EMBARCADO, EM_TRANSITO ou ENTREGUE, conforme a exportação e o último embarque.
- **Valores**: as somas em USD consideram só exportações em USD (`outrasMoedas` conta as demais).
- **Margem**: (valor − custo) ÷ valor.
- **Volume**: em toneladas, só para itens em t, kg ou saca.
- **Crescimento**: valor USD do mês atual comparado ao mês anterior.
- **Filtro de período**: usa a data de embarque (ATA, ETD ou envio); sem embarque, usa a data de criação.
- **DU-E**: número oficial ou referência da DU-E vinculada ao embarque ou à exportação.
