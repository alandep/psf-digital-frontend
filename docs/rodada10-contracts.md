# Rodada 10: varredura de mocks no frontend inteiro

Migração `V103__rentabilidade_trade_finance.sql`: `rentabilidade_simulacao`, `rentabilidade_cenario`, `trade_finance_instrumento` e `trade_finance_evento`. Todas têm RLS FORCE por `organization_id` e GRANT para `eip_app`.

## Simulador e Cenários de Rentabilidade (`/bff/rentabilidade`)
| Endpoint | Descrição |
|---|---|
| `POST /simulacoes` | Simula e grava. Custos informados ou estimados pelas proporções das exportações reais (produto+destino, depois produto, depois todas), conforme o Incoterm (frete só em CFR/CIF/CPT/CIP/D*, seguro só em CIF/CIP/D*). Imposto do catálogo (`export_tax`), senão imune. Câmbio informado ou PTAX. 422 com erros por campo |
| `GET /simulacoes` | Histórico (100 últimas) |
| `POST /simulacoes/{id}/analise` | Análise Gemini da simulação |
| `GET /cenarios`, `GET /cenarios/painel` | Cenários do Tenant; painel e comparação do último grupo produto+destino |
| `POST /cenarios`, `PUT /cenarios/{id}`, `DELETE /cenarios/{id}` | Receita = volume × preço; custo = frete + produto + outros; risco por margem (≥30 Baixo, ≥20 Médio, ≥10 Alto, senão Crítico). `version` para concorrência (409) |

## Trade Finance (`/bff/financeiro/trade-finance`)
| Endpoint | Descrição |
|---|---|
| `GET /`, `GET /{id}`, `GET /opcoes` | Instrumentos (LC, cobrança, garantia), detalhe com eventos e combos |
| `POST /`, `PUT /{id}`, `DELETE /{id}` | Exclusão só em EM_NEGOCIACAO/CANCELADA |
| `POST /{id}/status` | EM_NEGOCIACAO→PENDENTE/ATIVA/CANCELADA; PENDENTE→ATIVA/CANCELADA; ATIVA→UTILIZADA/CANCELADA. VENCIDA é derivada do vencimento |
| `POST /{id}/emendas` | Emenda com novo valor e/ou vencimento, registrada como evento |
| `POST /ia/texto`, `POST /ia/documento` | Preencher com IA por texto ou OCR |

## IA e OCR genéricos
- Novo docKind `TRANSCRICAO` (`{tipoDocumento, texto}`, texto limitado a 15.000 caracteres).
- `PreencherFormularioUseCase.preencherPorArquivo` valida o arquivo, grava no Cloud Storage, transcreve por OCR e mapeia o texto para os campos declarados pela tela.

## Site público e outros
- `GET /bff/public/mercado/cotacoes`: USD, EUR e CNY (PTAX/AwesomeAPI) para a home deslogada.
- Fale Conosco: `POST /bff/public/signup/demo` com `origem: 'CONTATO'`; canais vêm de `/bff/public/settings`.
- Intelligence: `/bff/intelligence/watchlist` (GET, POST, DELETE `/{id}`, `/{id}/toggle`) e `/bff/intelligence/alertas` (GET, `/{id}/lida`).
- Classificação NCM: `DELETE /bff/ncm-classificacoes/{id}` (RBAC `produtos/ncm`).

## Frontend
- Todos os tokens de serviço apontam para a implementação HTTP; 27 arquivos de mock removidos. `check-no-mocks` cobre agora todo `src/app` e `src/services`.
- Removidas telas sem rota ou legadas (cadastros/fichas de saúde, home antiga, diálogos de login, simulador de licença, banner de demo, variantes de contas a receber, test-chart, ai-copilot-test, onboarding em memória, novo pedido fictício).
- Redirecionamentos: `exportacoes/pedidos` → `exportacao/novo`; `/onboarding` → `home-logged/trial-inicio`.
- Acompanhar Status: linha do tempo e alertas derivados das datas reais (criação, atualização, ETD, ETA) e do status; previsões e sincronização Siscomex fictícias removidas.
- Login de demonstração removido. Termos e Privacidade usam versões e datas em `legal-documents.ts`.

## Base de conhecimento da IA de atendimento
- Fonte única: `docs/ia/base-conhecimento-eip.md`. A migração `V104__conhecimento_base_eip.sql` é gerada por `node scripts/gerar-conhecimento-eip.mjs V104`: 37 artigos globais da Central (ids `…b001` em diante), cada um com até 3.800 caracteres. Para atualizar, edite o `.md` e gere uma nova migração (ex.: V105); os artigos `…bNNN` são apagados e recriados.
- `POST /bff/conhecimento/perguntar`: prompt com as regras de atendimento (caminho de menu, separação entre o que o EIP exige e exigências externas, não inventar). Envia até 4 artigos com até 4.000 caracteres cada; a resposta vai até 6.000 caracteres.
- Assistente flutuante e página Assistente IA (novo agente padrão "Ajuda do EIP") perguntam primeiro à Central. Sem artigo relacionado ou sem acesso à Central, usam o chat genérico.
