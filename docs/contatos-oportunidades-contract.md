# Contrato: Contatos e Oportunidades

## Contatos (`/bff/clientes/contatos`, RBAC `clientes/contatos`)
Tela `/home-logged/clientes/contatos`. Tabela `cliente_contato` (V97, RLS), sempre ligada a um cliente de `customer`.
O contato principal digitado no cadastro do cliente (Visão 360) aparece com `origem = CLIENTE` (somente leitura aqui; a ação "Completar" cria o contato completo).

| Método | Caminho | Descrição |
|---|---|---|
| GET | `?q&status&clienteId` | Lista (busca em nome, e-mail, telefone, cargo, departamento e cliente). |
| GET | `/clientes` | Combo de clientes `{value, nome, codigo, pais}`. |
| POST / PUT / DELETE | `/`, `/{id}` | CRUD; PUT exige `version` (409 se divergente). 422 `errors[{field,message}]`: cliente obrigatório, e-mail ou telefone obrigatório, e-mail único por cliente. `principal = true` desmarca os outros. |
| POST | `/ia/documento` (multipart `file`) | OCR de cartão de visita/assinatura (`CADASTRO_EMPRESA`); casa a empresa lida com o cliente por documento ou nome. |
| POST | `/ia/texto` `{texto}` | Console de IA por texto livre. |
| GET | `/relatorio.csv`, `/relatorio.pdf` | Exportação no servidor com os filtros atuais. |

## Oportunidades (`/bff/clientes/oportunidades`, RBAC `clientes/oportunidades`)
Tela `/home-logged/clientes/oportunidades`. Tabela `oportunidade` (V12) com `responsavel_id`, `descricao`, `motivo_perda`, `produto_id`, `created_by` (V97). Oportunidades antigas ligadas a `crm_cliente` continuam exibidas.

| Método | Caminho | Descrição |
|---|---|---|
| GET | `?q&estagio&responsavelId&clienteId` | Lista. |
| GET | `/resumo` | Quantidade e valor USD por estágio, pipeline aberto, previsão ponderada (valor × probabilidade), ganho, conversão (ganhas ÷ ganhas+perdidas), atrasadas, `semUsd`. |
| GET | `/opcoes` | Combos de clientes, responsáveis (membros ativos do tenant) e produtos. |
| POST / PUT / DELETE | `/`, `/{id}` | CRUD com `version`. GANHA fixa 100%, PERDIDA fixa 0% e exige `motivoPerda`. Sem responsável, vale o usuário atual. |
| POST | `/{id}/estagio` `{estagio, version, motivoPerda}` | Move no pipeline. |
| POST | `/ia/texto` `{texto}` | Console de IA: sugere título, cliente, valor, moeda, probabilidade, estágio, previsão, produto e responsável. |
| GET | `/relatorio.csv`, `/relatorio.pdf` | Exportação. |

## Preencher com IA por texto (todas as telas da rodada 4)
`ai.domain.port.in.PreencherFormularioUseCase`: prompt fechado ao Vertex AI (task `CHAT`, medido na franquia) com a lista de campos e tipos. Cada valor volta validado pelo tipo (número, percentual, data, e-mail, telefone, opção da lista). Sem IA ou com a franquia esgotada, uma extração local por padrões preenche e-mail, telefone, datas, valores (US$ 21 mi, 1.250.000,50), percentuais e opções citadas. Nada é aplicado sem o usuário marcar e confirmar.
