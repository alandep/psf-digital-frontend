# Contrato: Automação (`/bff/automacao`)
Telas: Criar Regra (`/home-logged/automacao/criar-regra`, edição com `?id=`), Regras Ativas (`/home-logged/automacao/regras-ativas`) e Histórico (`/home-logged/automacao/historico`, aceita `?regraId=`).
RBAC: `automacao/regras-ativas` (`view`, `edit`, `delete`), `automacao/criar-regra` (`create`), `automacao/historico` (`view`, `export`). Tudo é filtrado por `organization_id` e RLS (V96).

## Endpoints
| Método | Caminho | Descrição |
|---|---|---|
| GET | `/catalogo` | Fatos, categorias e prioridades aceitos. |
| GET | `/regras?q&categoria&gatilho&status` | Lista com `gatilhoTexto`, `condicaoTexto`, `acoesTexto`, `ultimaExecucao`, `proximaExecucao`, `totalExecucoes`, `taxaSucesso`. |
| GET | `/regras/kpis` | Total, ativas, pausadas, com erro, execuções hoje e taxa média de sucesso. |
| GET/POST/PUT/DELETE | `/regras[/{id}]` | CRUD. PUT exige `version` (409 se divergente). Erros de validação: 422 `errors[{field,message}]`. Excluir remove histórico, alvos e agenda (cascade). |
| POST | `/regras/{id}/status` | `{status: ATIVA\|PAUSADA}`. Reativar zera as falhas consecutivas. |
| POST | `/regras/{id}/executar` | Execução manual imediata; retorna status, entidades, resumo, erro e alvos. |
| POST | `/regras/{id}/webhook-token` | Gera token novo (exibido uma única vez; o banco guarda só o SHA-256). |
| POST | `/simular` | `{fato, parametros}` → casos que a condição encontraria agora, sem disparar ações. |
| GET | `/exemplos` | 5 regras didáticas (prompt + rascunho). |
| POST | `/ia/gerar` | `{prompt}` → rascunho validado contra o catálogo (`origem` IA ou MODELO), não salva. |
| GET | `/execucoes?regraId&status&dias&page&size` | Histórico paginado no servidor (size máx. 200). `dias=1` é hoje; sem `dias` é todo o período. |
| GET | `/execucoes/kpis?dias` | Total, hoje, sucessos, falhas, tempo médio (ms) e taxa de sucesso. |
| GET | `/execucoes.csv?regraId&status&dias` | CSV `;` com BOM, até 10.000 linhas. |

## Modelo
- **Condição**: um fato do catálogo fechado com parâmetros numéricos limitados (mín./máx.): `CERTIFICADO_VENCENDO`, `LICENCA_VENCENDO`, `EMBARQUE_ATRASADO`, `RECEBIMENTO_VENCIDO`, `EXPORTACAO_BLOQUEADA`, `SCREENING_RISCO_ALTO`, `MATCH_SANCAO`, `REGULAMENTACAO_CRITICA`, `PTAX_ACIMA`, `PTAX_ABAIXO`. Nenhum SQL ou código vem do usuário ou da IA.
- **Gatilho**: `AGENDAMENTO` (DIARIA com hora, SEMANAL com dia e hora, HORAS ou MINUTOS com intervalo), `EVENTO` (dispara uma vez por entidade nova, controlado por `automacao_alvo`), `CONDICAO` (repete enquanto a condição for verdadeira), `WEBHOOK` (só por chamada externa).
- **Ações**: `NOTIFICAR` (notificação para o tenant), `EMAIL` (`EmailSender`), `WEBHOOK` (somente HTTPS; IPs privados, loopback e link-local bloqueados).
- **Status de execução**: `SUCESSO`, `FALHA`, `PARCIAL`, `TIMEOUT`, `SEM_ALVOS`. Três falhas consecutivas colocam a regra em `ERRO` e geram notificação.

## Execução
`AutomacaoWorker` (`@Scheduled`) reserva linhas de `automacao_agenda` com UPDATE condicional (lease), seguro com várias instâncias Cloud Run, e executa cada regra no contexto do seu tenant.

## Webhook de entrada
`POST /webhooks/automacao/{id}` com header `X-EIP-Token`. O hash é comparado em tempo constante, o corpo é limitado a 64 KB e as respostas de erro são genéricas.
