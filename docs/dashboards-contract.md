# Contrato — Criar Dashboard / Meus Dashboards (`/bff/bi`)

RBAC `dashboards/meus` (`view`, `edit`, `delete`, `export`) e `dashboards/criar` (`create`). Cada Tenant só vê os próprios dashboards e os compartilhados do mesmo Tenant (filtro `organization_id` + RLS). Só o dono exclui ou altera o compartilhamento; destinatários com permissão EDICAO editam o conteúdo.

| Método | Caminho | Descrição |
|---|---|---|
| GET | `/metricas` | Catalogo_Metricas fechado (código, grupo, rótulo, unidade, tipos compatíveis, parâmetros). |
| POST | `/metricas/preview` | Dados reais de uma métrica `{metricCode, parametros}` antes de salvar. |
| GET | `/meus-dashboards` | Meus + compartilhados (`meu`, `donoNome`). |
| GET | `/meus-dashboards/kpis` | Total de dashboards, widgets, compartilhados e último update. |
| GET/POST/PUT/DELETE | `/meus-dashboards[/{id}]` | CRUD. Corpo `{nome, descricao, colunas 1-3, compartilhado, widgets[{tipo, titulo, metricCode, largura, parametros}], version}`. 409 em versão divergente. |
| GET | `/dashboards-compartilhados` | Dashboards compartilhados no tenant (RBAC `dashboards/compartilhados`): dono, `compartilhadoEm`, `permissao` e `podeEditar`. |
| POST | `/meus-dashboards/{id}/descompartilhar` | Encerra o compartilhamento (dono ou destinatário com `EDICAO`). |
| POST | `/meus-dashboards/{id}/duplicar` | Cópia privada para o usuário. |
| GET | `/meus-dashboards/{id}/dados` | Valor, variação, série ou `semDados` de cada widget. |
| GET | `/meus-dashboards/relatorio.csv` | CSV no servidor. |
| GET | `/ia/dashboards/exemplos` | 5 exemplos didáticos (prompt + rascunho). |
| POST | `/ia/dashboards/gerar` | `{prompt}` → rascunho validado (não salva). |

## Catálogo

Exportações (`EXPORTACOES_VOLUME`, `_VALOR`, `_DESTINO`), Financeiro (`FINANCEIRO_RECEITA`, `_CUSTO`, `_LUCRO`, `_CONTAS_RECEBER`, `_PAGAMENTOS_PENDENTES`, `_CAMBIO_USD_BRL`), Logística (`LOGISTICA_EMBARQUES`, `_PRAZO`, `_FRETE`), Rentabilidade (`RENTABILIDADE_SCORE`, `_MARGEM`, `_RISCO`) e Compliance (`COMPLIANCE_REGULAMENTACOES_ATIVAS`, `_NAO_CONFORMIDADES`, `_LICENCAS_VENCENDO`, `_EXPORTACOES_BLOQUEADAS`, `_MATCHES_SANCOES`). Parâmetros só os aceitos pela métrica (`periodoInicio`, `periodoFim`, `pais`, `produtoId`, `clienteId`).

## Gerador por IA

O prompt enviado ao Vertex AI (`AnalyzeUseCase`, task `CHAT`, medido na franquia) contém o catálogo e trata o pedido do usuário como dado. A resposta JSON é validada: métrica fora do catálogo é descartada com aviso, tipo incompatível vira o primeiro tipo compatível, largura e colunas são limitadas a 1-3, parâmetros inválidos são removidos, no máximo 12 widgets. Se a IA falhar ou responder fora do formato, um planejador local escolhe o exemplo com mais palavras-chave em comum (`origem = MODELO`).

Exemplos: Visão geral de exportações, Financeiro e câmbio, Logística e embarques, Compliance e licenças, Rentabilidade por produto e país.

## Compartilhamento (V95)
O corpo de POST/PUT aceita `permissao` (`LEITURA` ou `EDICAO`) junto com `compartilhado`. Com `LEITURA` os demais usuários do tenant só visualizam; com `EDICAO` também editam widgets e layout, mas não mudam a permissão nem excluem. Qualquer usuário do tenant pode duplicar um dashboard compartilhado.
