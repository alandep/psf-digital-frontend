# Contrato — Sanções (`/bff/compliance/sancoes`)

RBAC `compliance/sancoes` (`view`, `create`, `edit`, `export`).

| Método | Caminho | Permissão | Descrição |
|---|---|---|---|
| GET | `/kpis` | view | Entidades monitoradas, matches (MATCH_POTENCIAL + MATCH_CONFIRMADO), listas ativas, última verificação; `semDadosMotivo` = "Nenhuma lista de sanções configurada". |
| GET | `/` `?q,listaId,status,tipoEntidade,page,size` | view | Resultado da última rodada de cada entidade; `naoConfigurado` quando não há lista ativa. |
| GET | `/layout` | view | Layout do CSV de importação. |
| GET | `/{id}` | view | Verificação e histórico. |
| POST | `/nova-verificacao` | create | `{entityName, taxId, country, entityType}`. 422 `NOT_CONFIGURED` sem lista ativa. |
| POST | `/{id}/reverificar` | edit | Nova rodada para a mesma entidade. |
| POST | `/{id}/decisao` | edit | `{status: MATCH_CONFIRMADO|FALSO_POSITIVO|EM_ANALISE, justification (≥ 20), version}`. |
| GET | `/{id}/ia` | view | Resumo pelo Vertex AI sobre os dados do match (cache `verificacao_sancao_ai_insight`, V92). |
| GET/POST | `/listas` | view/create | Listas `{codigo: OFAC_SDN|UE|ONU|UK|OUTRA, nome, origem: IMPORTADA|CADASTRADA|FONTE_OFICIAL, fonteUrl, ativa}`. |
| PUT | `/listas/{id}` | edit | Nome, URL e ativa, com `version`. Ativação/desativação vai para o histórico. |
| GET | `/listas/{id}/historico` | view | Importações e ativações (hash SHA-256 do arquivo). |
| POST | `/listas/{id}/importar` (multipart) `?confirmarParcial` | edit | CSV até 20 MB (413 acima). Com linhas inválidas e sem confirmação, nada é gravado e a resposta lista linha e motivo. Entradas repetidas são atualizadas (sem duplicar). Arquivo original no Cloud Storage. |
| POST | `/listas/{id}/sincronizar` | edit | Lê a fonte oficial: somente GET, HTTPS, sem redirect, host público (bloqueio de loopback/privado/link-local), 20 MB. |
| GET | `/relatorio.csv`, `/relatorio.pdf` | export | Gerados no servidor. |

## CSV de lista

Cabeçalho obrigatório `nome;aliases;tipo;pais;identificadores;motivo;dataInclusao`. Separador `;`, múltiplos valores com `|`. Tipo `PESSOA_FISICA|PESSOA_JURIDICA|EMBARCACAO|AERONAVE`.

## Motor_Correspondencia

Normalização: minúsculas, sem acento e pontuação, espaços colapsados, sem formas jurídicas. Similaridade 0..1 contra nome e aliases; limiar padrão **0,85** → MATCH_POTENCIAL com confiança = similaridade %. Documento igual a identificador (sem máscara) → MATCH_POTENCIAL 100%. Decisão FALSO_POSITIVO anterior sobre entrada não alterada é mantida. Sem correspondência → uma linha SEM_MATCH.
