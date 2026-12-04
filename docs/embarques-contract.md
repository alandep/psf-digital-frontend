# Embarques — contrato

Módulo `logistics` (`EmbarqueBffController`), mesmo padrão de `docs/portos-contract.md` e `docs/bill-of-lading-contract.md`. Sem mocks. Os números vêm de dados persistidos do Tenant; o cálculo é do `MotorIndicadoresService` e do `IndicadoresListaEmbarquesService` (determinísticos, sem IA, data atual como parâmetro). Onde não há dado real o campo é um `Indicador` em Sem_Dados ou `null`, nunca um valor estimado. DTOs Java em `com.eip.modules.logistics.adapter.in.bff.dto.embarque` (records, `camelCase`); tipos TS em `src/types/embarque.ts` com os mesmos nomes de tipo e de campo (Requisitos 2.3 e 2.4). Datas em JSON: `aaaa-MM-dd` (`LocalDate`) e ISO-8601 (`Instant`). Integrações regulatórias (Siscomex, MAPA, BACEN) são somente leitura.

Legenda de situação: **Existe** (implementado), **3.x** (tarefa que vai implementar). Os caminhos de endpoints planejados abaixo são o contrato; a tarefa correspondente deve segui-los.

## 1. Convenções

**Indicador** (`com.eip.modules.logistics.api.Indicador<T>` ↔ `Indicador<T>` em `src/types/indicador.ts`): `{ valor: T | null, semDados: boolean, motivo: string | null }`.

**Erros**: envelope `{code, message, correlationId, errors:[{field, message}]}`.

| HTTP | Quando |
|---|---|
| 422 | Campo obrigatório ausente ou inválido; valor de filtro inválido; regra de negócio violada (seção 7). |
| 409 | Número de embarque duplicado ("Número de embarque já cadastrado"); `version` divergente; container duplicado no embarque. |
| 403 | Usuário sem a ação de RBAC do endpoint. |
| 404 | Id inexistente ou de outro Tenant (RLS mais checagem explícita na aplicação). |

**RBAC**: recurso `logistica/embarque`, ações `view`, `create`, `edit`, `delete`, avaliadas por `@PreAuthorize("@rbac.can('logistica/embarque','<ação>')")`. Todo identificador de cadastro recebido (exportador, importador, commodity, portos, navio, transportadora, contrato) é validado contra o Tenant; falha vira 422 no campo.

## 2. Vocabulário único de status (Requisito 7.12)

Definido apenas aqui. DTO, tipo TS, filtros, resumo e rótulos de tela usam estes valores, sem lista paralela.

- **`shipmentStatus`** (`ShipmentStatus`, valor de fio = nome da constante): `PLANEJADO`, `EM_TRANSITO`, `ENTREGUE`, `CANCELADO`.
- **`trackingStatus`** (`TrackingStatus`, valor de fio = rótulo): `On Time`, `Risk`, `Delayed`. Somente leitura, derivado.
- **Embarque_Ativo**: `shipmentStatus` diferente de `ENTREGUE` e `CANCELADO`. É a única definição de "ativo" usada por Embarques, Portos, Transportadoras e dashboard (`MotorIndicadoresService.contarEmbarquesAtivos`).

**Transições permitidas** (`ShipmentStatus.canTransitionTo`):

| De | Para |
|---|---|
| `PLANEJADO` | `EM_TRANSITO`, `CANCELADO` |
| `EM_TRANSITO` | `ENTREGUE`, `CANCELADO` |
| `ENTREGUE` | — |
| `CANCELADO` | — |

Qualquer outro par é rejeitado com 422 (campo `shipmentStatus`).

## 3. Constantes e vocabulários auxiliares

- `LIMITE_RISCO` = **60** (`LogisticsContract.LIMITE_RISCO`): `delayRiskScore` ≥ 60 sem atraso resulta em `Risk`.
- `MIN_AMOSTRA_ROTA` = **5** (`LogisticsContract.MIN_AMOSTRA_ROTA`): mínimo de embarques `ENTREGUE` na mesma rota para ETA predito, economia, porto sugerido e melhor transportadora.
- `unit`: `MT`, `KG`, `TON`.
- `transportMode`: `MARITIMO`, `RODOVIARIO`, `FERROVIARIO`.
- `freightType`: `FCL`, `LCL`, `BULK`.
- `containerType` (`ContainerType`): `20GP`, `40HC`, `40HQ`, `BULK`. **Padrão `40HQ`**: o formulário pré-seleciona `40HQ` ao adicionar container; na API o campo é obrigatório e valor fora da lista dá 422.
- `incoterm`: código do Servico_Referencias, até 10 caracteres.
- `currency`: código ISO 4217 de 3 letras (padrão de tela `BRL`).
- Documentos obrigatórios por embarque: 5 (DU-E, RE, Invoice, Packing List e BL; `IndicadoresListaEmbarquesService.DOCUMENTOS_OBRIGATORIOS`).

## 4. Decisão: ID do contrato

Não existe módulo de contratos no EIP. O campo `contractId` é um **Combo_Referencia sobre os registros de `export`** do Tenant (`GET /opcoes/contratos`: `id` = `export.id`, `nome` = `export.reference`, via `ContratoComboAdapter`). É opcional e grava em `embarque.export_id`. `contractId` inexistente no Tenant retorna 422 no campo `contractId`.

## 5. Endpoints `/bff/logistica/embarques` (RBAC `logistica/embarque`)

### 5.1 Lista, resumo, alertas e opções (existem, tarefa 3.9)

| Caminho | Método | RBAC | Parâmetros | Entrada | Saída |
|---|---|---|---|---|---|
| `/` | GET | `view` | filtros abaixo, `page` (0), `size` (20, máx. 100) | — | `EmbarqueListaDTO` |
| `/opcoes/exportadores` | GET | `view` | — | — | `OpcaoReferenciaDTO[]` (clientes do Tenant) |
| `/opcoes/importadores` | GET | `view` | — | — | `OpcaoReferenciaDTO[]` (clientes do Tenant) |
| `/opcoes/commodities` | GET | `view` | — | — | `OpcaoReferenciaDTO[]` (cadastro de produtos) |
| `/opcoes/portos` | GET | `view` | — | — | `OpcaoReferenciaDTO[]` |
| `/opcoes/navios` | GET | `view` | — | — | `OpcaoReferenciaDTO[]` |
| `/opcoes/transportadoras` | GET | `view` | — | — | `OpcaoReferenciaDTO[]` |
| `/opcoes/contratos` | GET | `view` | — | — | `OpcaoReferenciaDTO[]` (`export`, seção 4) |

**Filtros da lista** (todos opcionais, E lógico, sobre o Tenant):

| Parâmetro | Tipo | Observação |
|---|---|---|
| `shipmentStatus` | `PLANEJADO\|EM_TRANSITO\|ENTREGUE\|CANCELADO` | `status` segue aceito como alias legado. Valor inválido: 422 campo `shipmentStatus` ("Status de embarque inválido"). |
| `trackingStatus` | `On Time\|Risk\|Delayed` | Aplicado depois de derivar o tracking, sobre o mesmo cálculo do resumo. Inválido: 422 campo `trackingStatus`. |
| `exportador` | UUID | Cliente exportador. |
| `commodity` | UUID | Produto. |
| `portoOrigem`, `portoDestino` | UUID | |
| `dataInicio`, `dataFim` | `aaaa-MM-dd` | Intervalo por ETD. `dataInicio > dataFim`: 422 campo `dataInicio` ("Data início deve ser menor ou igual à data fim"). |
| `page`, `size` | inteiro | `page` base 0; `size` padrão 20, máximo 100 (acima disso vale 100; menor que 1 vale 20). |

Ordenação: última atualização decrescente. Resumo e alertas valem para o **conjunto filtrado inteiro**, não só para a página.

### 5.2 Existentes legados (mantidos até a tarefa indicada)

| Caminho | Método | RBAC | Entrada | Saída | Observação |
|---|---|---|---|---|---|
| `/dashboard` | GET | `view` | — | `EmbarquesDashboard` (`total`, `porStatus[]` de `{status, quantidade}`) | |
| `/{id}` | GET | `view` | — | `EmbarqueView` hoje; `EmbarqueDTO` a partir da 3.13 | Detalhe completo com abas. |
| `/` | POST | `create` | `CriarEmbarqueRequest` (`exportId`, `reference`, `portoOrigemId`, `portoDestinoId`, `navioId`, `transportadoraId`, `etd`, `eta`, `modal`) | `EmbarqueView` | Substituído por `EmbarqueInput` na 3.13. |
| `/{id}/transito` | POST | `edit` | — | `EmbarqueView` | `PLANEJADO → EM_TRANSITO`. |
| `/{id}/concluir` | POST | `edit` | — | `EmbarqueView` | `EM_TRANSITO → ENTREGUE`. |
| `/{id}/cancelar` | POST | `edit` | — | `EmbarqueView` | `PLANEJADO` ou `EM_TRANSITO → CANCELADO`. |

### 5.3 Planejados

| Tarefa | Caminho | Método | RBAC | Parâmetros | Entrada | Saída |
|---|---|---|---|---|---|---|
| 3.11 | `/relatorio.csv` | GET | `view` | filtros da lista (sem paginação) | — | CSV (`text/csv`) |
| 3.11 | `/relatorio.pdf` | GET | `view` | filtros da lista | — | PDF |
| 3.13 | `/` | POST | `create` | — | `EmbarqueInput` | `EmbarqueDTO` (201) |
| 3.13 | `/{id}` | PUT | `edit` | `id` | `EmbarqueInput` (com `version`) | `EmbarqueDTO` |
| 3.13 | `/{id}` | DELETE | `delete` | `id` | — | 204 (só `PLANEJADO` sem documentos vinculados; senão 409) |
| 3.14 | `/{id}/containers` | POST | `edit` | `id` | `ContainerInput` | `EmbarqueDTO` (com `containers` e `containerCount` atualizados) |
| 3.14 | `/{id}/containers/{containerId}` | DELETE | `edit` | `id`, `containerId` | — | `EmbarqueDTO` |
| 3.18 | `/{id}/transicoes` | POST | `edit` | `id` | `{ destino: ShipmentStatus }` | `EmbarqueDTO` (os atalhos `/transito`, `/concluir`, `/cancelar` ficam e usam a mesma matriz) |
| 3.20 | `/{id}/financeiro` | GET | `view` | `id`, `data` (`aaaa-MM-dd`, opcional, cotação PTAX) | — | `FinanceiroDTO` com conversão para BRL |
| 3.20 | `/{id}/financeiro` | PUT | `edit` | `id` | `FinanceiroInput` + `version` | `FinanceiroDTO` |
| 3.22 | `/{id}/documentacao` | GET | `view` | `id` | — | `DocumentacaoDTO` com número, status e vigência dos documentos |
| 3.22 | `/{id}/documentacao` | PUT | `edit` | `id` | vínculos `dueId`, `reId`, `invoiceId`, `packingListId`, `certificateId`, `billOfLadingId` | `DocumentacaoDTO` |
| 3.22 | `/{id}/gerar-documentos` | POST | `edit` | `id` | — | resultado `{ criados[], reutilizados[], omitidos[{documento, camposFaltantes[]}] }` |
| 3.24 | `/{id}/status-oficial` | GET | `view` | `id` | — | status regulatório (seção 9) |
| 3.25 | `/{id}/arquivos` | POST | `edit` | `id`, `docKind` | `multipart/form-data` | metadados do arquivo |
| 3.25 | `/{id}/arquivos` | GET | `view` | `id` | — | lista de arquivos |
| 3.25 | `/{id}/arquivos/{arquivoId}/download` | GET | `view` | `id`, `arquivoId` | — | URL assinada de curta duração |
| 3.25 | `/{id}/arquivos/{arquivoId}/ocr` | POST | `edit` | `id`, `arquivoId` | — | sugestões `{campo, valorAtual, valorSugerido, confianca}[]` e discrepâncias |
| 3.25 | `/{id}/arquivos/{arquivoId}/ocr/aplicar` | POST | `edit` | `id`, `arquivoId` | campos aceitos pelo usuário | `EmbarqueDTO` |
| 3.26 | `/{id}/ia` | GET | `view` | `id` | — | `IaAutomacaoDTO` (determinístico) |
| 3.26 | `/{id}/ia/resumo` | POST | `edit` | `id` | — | resumo executivo com IA (cache por hash, `cached`, mede franquia) |
| 3.27 | `/{id}/auditoria` | GET | `view` | `id`, `page` (0), `size` (50) | — | página de `HistoricoAlteracao` (`user`, `action`, `changedFields`, `createdAt`) |
| 3.27 | `/{id}/auditoria.csv` | GET | `view` | `id` | — | CSV do histórico, mesmo padrão do relatório |

Toda escrita (criação, edição, containers, transições, financeiro, vínculos, geração de documentos, anexos, aplicação de OCR) grava no `logistics_historico_alteracao` e no `AuditEvent`, com o usuário da identidade autenticada. A exportação (CSV/PDF) registra no log de auditoria usuário, Tenant e filtros.

## 6. DTOs

### 6.1 Saída (existentes)

- **EmbarqueListaDTO**: `items: EmbarqueDTO[]`, `resumo: EmbarqueResumoDTO`, `alertas: EmbarqueAlertaDTO[]`, `page`, `size`, `totalElements`, `totalPages`.
- **EmbarqueResumoDTO**: `total`, `porStatusEmbarque` (todas as 4 chaves de `shipmentStatus`, com zero), `porStatusTracking` (as 3 chaves, com zero), `embarquesAtivos`, `somaQuantidadePorUnidade` (`unit` → soma; sem unidade usa `SEM_UNIDADE`). A soma de `porStatusEmbarque` e a de `porStatusTracking` são sempre iguais a `total`.
- **EmbarqueAlertaDTO**: `embarqueId`, `shipmentNumber`, `tipo` (`ETA_VENCIDA`, `ATRASO`, `DOCUMENTOS_PENDENTES`, `CERTIFICADO_VENCIDO`), `mensagem`. Gerados só para Embarque_Ativo (seção 8.5).
- **OpcaoReferenciaDTO**: `id`, `nome`.
- **EmbarqueDTO**: `id`, `shipmentNumber`, `contractId`, `exporterId`, `exporterName`, `importerId`, `importerName`, `commodityId`, `commodity`, `quantity`, `unit`, `incoterm`, `transportMode`, `vesselId`, `vesselName`, `vesselImo` (somente leitura, do cadastro de navio), `shippingCompanyId`, `shippingCompany`, `bookingNumber`, `billOfLadingId`, `freightType`, `containers: ContainerDTO[]`, `containerCount`, `portOriginId`, `portOriginName`, `portDestinationId`, `portDestinationName`, `transshipmentPortId`, `routeDescription`, `etd`, `eta`, `ata`, `delayDays` (somente leitura), `trackingUrl`, `shipmentStatus`, `trackingStatus` (somente leitura), `delayRiskScore` (somente leitura), `documentacao`, `iaAutomacao`, `financeiro`, `auditoria`, `version`. Todo cadastro referenciado traz id e nome.
- **ContainerDTO**: `id`, `containerNumber`, `containerType`, `sealNumber`, `tareWeight`, `grossWeight`, `netWeight`, `stuffingDate`.
- **DocumentacaoDTO**: `dueId`, `reId`, `invoiceId`, `packingListId`, `certificateId`, `billOfLadingId`, `documentosObrigatorios`, `documentosPresentes`. Dados dos documentos são lidos do `Modulo_Customs`, nunca copiados.
- **FinanceiroDTO**: `freightCost`, `insuranceCost`, `portCharges`, `totalCost` (somente leitura), `currency`. Com a 3.20 ganha o valor convertido em BRL como `Indicador<number>` com data da cotação PTAX e data solicitada.
- **IaAutomacaoDTO**: `sugestaoRota`, `portoSugeridoId`, `portoSugerido`, `etaPredito`, `delayRiskScore`, `economiaEstimada`, `melhorTransportadoraId`, `melhorTransportadora`, `tamanhoAmostra`, `semDados`, `motivo`. Com `semDados = true`, os campos previstos são `null` e `motivo` = "Histórico insuficiente".
- **AuditoriaDTO**: `createdBy`, `createdByName`, `createdAt`, `updatedBy`, `updatedByName`, `updatedAt` (nomes reais de usuário, nunca texto fixo).

### 6.2 Entrada

- **EmbarqueInput** (POST e PUT, 3.13): `shipmentNumber` (obrigatório, até 60; vazio na criação gera `EMB-AAAA-NNNNN`, único por Tenant), `contractId`, `exporterId` (obrigatório), `importerId` (obrigatório), `commodityId` (obrigatório), `quantity` (obrigatório, > 0), `unit` (obrigatório, `MT|KG|TON`), `incoterm`, `transportMode`, `vesselId`, `shippingCompanyId`, `bookingNumber` (até 60), `billOfLadingId`, `freightType`, `containers: ContainerInput[]`, `portOriginId` (obrigatório), `portDestinationId` (obrigatório), `transshipmentPortId`, `routeDescription` (até 500), `etd`, `eta`, `ata`, `trackingUrl` (até 500, `https`), `shipmentStatus`, `financeiro: FinanceiroInput`, `version` (obrigatório no PUT, ignorado no POST).
- **ContainerInput**: `id`, `containerNumber` (obrigatório, até 11), `containerType` (obrigatório), `sealNumber` (até 50), `tareWeight`, `grossWeight`, `netWeight` (≥ 0), `stuffingDate`.
- **FinanceiroInput**: `freightCost`, `insuranceCost`, `portCharges` (≥ 0), `currency` (3 letras).
- Campos somente leitura do `EmbarqueDTO` (nomes de cadastro, `vesselImo`, `delayDays`, `trackingStatus`, `delayRiskScore`, `containerCount`, blocos derivados) **não são aceitos** no corpo.

## 7. Regras 422 e 409

| Regra | HTTP | Campo |
|---|---|---|
| `quantity` ≤ 0 | 422 | `quantity` |
| `unit`, `transportMode`, `freightType` ou `containerType` fora do vocabulário | 422 | o próprio campo |
| Identificador de cadastro inexistente ou de outro Tenant (exportador, importador, commodity, portos, navio, transportadora, contrato) | 422 | o próprio campo |
| `eta` < `etd` | 422 | `eta` |
| `ata` < `etd` | 422 | `ata` |
| `trackingUrl` que não seja URL `https` válida | 422 | `trackingUrl` |
| `containerNumber` fora de ISO 6346 (4 letras, 7 dígitos, dígito verificador correto) | 422 | `containers[i].containerNumber` |
| Pesos informados com `grossWeight` ≠ `tareWeight` + `netWeight` (tolerância 0,01 na unidade informada) | 422 | `containers[i].grossWeight` |
| `freightCost`, `insuranceCost` ou `portCharges` negativo | 422 | o próprio campo |
| Transição de status fora da matriz da seção 2 | 422 | `shipmentStatus` |
| Arquivo acima de 15 MB ou tipo fora de PDF, PNG e JPEG | 422 | `file` (com a causa) |
| `dataInicio` > `dataFim` | 422 | `dataInicio` |
| `shipmentNumber` já usado no Tenant | 409 | `shipmentNumber` ("Número de embarque já cadastrado") |
| `containerNumber` repetido no mesmo embarque | 409 | `containers[i].containerNumber` |
| `version` diferente da persistida | 409 | `version` |

## 8. Fórmulas (Motor_Indicadores)

Todas as funções são puras; `hoje` é parâmetro. Implementação em `MotorIndicadoresService` e `IndicadoresListaEmbarquesService`; Embarques, Portos, Transportadoras e dashboard usam as mesmas funções (Requisito 25.2).

### 8.1 Dias de atraso (`delayDays`)

- Com `ata`: `max(0, diasEntre(eta, ata))`.
- Sem `ata` e `eta < hoje`: `diasEntre(eta, hoje)`.
- Caso contrário (inclui `eta` ausente): `0`.

### 8.2 Status de tracking (`trackingStatus`)

1. `delayDays > 0` → `Delayed`.
2. senão, `delayRiskScore >= LIMITE_RISCO (60)` → `Risk`.
3. senão → `On Time`.

### 8.3 Score de risco de atraso (`delayRiskScore`, inteiro 0–100)

`round(40 × atraso + 25 × folga + 20 × documentos + 15 × historico)`, limitado a 0..100, cada componente em [0, 1]:

| Componente | Peso | Fórmula |
|---|---|---|
| `atraso` | 40 | `min(delayDays, 15) / 15` |
| `folga` | 25 | `clamp01((7 − (eta − hoje em dias)) / 7)`: 0 com ETA 7 ou mais dias à frente, 1 com ETA hoje ou vencida; `1` se ETA ou hoje ausente |
| `documentos` | 20 | `1 − presentes / obrigatórios` (obrigatórios = 5; `0` se nenhum obrigatório) |
| `historico` | 15 | média das taxas de atraso informadas (transportadora e porto de destino, cada uma limitada a [0, 1]); taxa nula é ignorada; `0` se nenhuma informada |

Taxa de atraso histórica = embarques `ENTREGUE` com `delayDays > 0` / embarques `ENTREGUE` da transportadora (ou do porto de destino) no Tenant.

### 8.4 Resumo

Sobre o conjunto filtrado: `total`, contagem por `shipmentStatus` e por `trackingStatus` (todas as chaves, com zero), `embarquesAtivos` (seção 2) e soma de `quantity` por `unit`.

### 8.5 Alertas (só Embarque_Ativo)

- `ETA_VENCIDA`: `eta < hoje` e sem `ata`.
- `ATRASO`: `delayDays > 0`.
- `DOCUMENTOS_PENDENTES`: documentos obrigatórios (5) menos presentes > 0.
- `CERTIFICADO_VENCIDO`: validade do certificado vinculado anterior a `hoje`.

### 8.6 Custo logístico total

`totalCost = freightCost + insuranceCost + portCharges` (somente leitura; custo ausente conta como 0; negativos dão 422). Conversão para BRL pela PTAX do Gateway_Regulatorio; PTAX indisponível deixa o valor em BRL em Sem_Dados e mantém o valor na moeda original.

### 8.7 IA & Automação (determinística)

Considera os embarques `ENTREGUE` do Tenant na mesma rota (origem e destino). Amostra menor que `MIN_AMOSTRA_ROTA (5)`: `semDados = true`, motivo "Histórico insuficiente", sem valores estimados. Com amostra suficiente: agrupamento e ordenação de `montarAlternativasRota` (taxa de atraso asc, custo médio asc, tempo médio asc, nulos por último, `portoId`, `rotaId`) e de `montarRankingTransportadoras` (SLA desc, custo por tonelada asc, amostra desc, `id`). `etaPredito` = ETD + tempo médio de trânsito da melhor alternativa, arredondado para cima. O resumo executivo por IA só reescreve o resultado já calculado; trechos com número, data ou código ausente da entrada são descartados. Com IA indisponível ou franquia esgotada, score e alertas continuam sendo devolvidos.

## 9. Integrações regulatórias (somente leitura)

Siscomex (DU-E, LPCO/Vigiagro), MAPA e BACEN (PTAX) são consultados apenas por `GET` no `Gateway_Regulatorio`. Não existe endpoint de escrita: as ações de tela "Registrar no Siscomex" e "Sincronizar com Siscomex" são substituídas por **"Consultar status oficial"** (`GET /{id}/status-oficial`).

Resposta: `kind` (`DUE`, `LPCO`, `PTAX`), `status`, `source` (fonte), `queriedAt`, `ambiente`, `cached`. Estados "Não configurado" (credencial ausente) e código de erro estável em falha, preservando o último status com sua data. Cache de 5 minutos por DU-E e Tenant (`embarque_regulatory_status`, V55). Nenhum segredo aparece em respostas, logs ou mensagens de erro.

## 10. Dados e RLS

`embarque` (V9 + V49), `container` (V50, único por `(embarque_id, numero)`), `logistics_historico_alteracao` (V51), `embarque_ai_insight` (V54), `embarque_regulatory_status` (V55). Todas com RLS `ENABLE`/`FORCE` por `organization_id`. `shipmentNumber` é único por Tenant.

## 11. Itens removidos por falta de fonte real

AIS e rastreamento de navio, posição GPS, velocidade, congestionamento externo, distância e emissões estimadas, SLA/NPS de atendimento, taxa de avaria e de incidente (Requisitos 13.5, 17.3, 22.12). Não voltam como valor calculado.

## 12. Frontend

`LogisticsHttpService` passa a implementar a interface inteira sem fallback a mock e `src/types/embarque.ts` migra para `camelCase` com os nomes deste contrato. Combos (`ref-autocomplete`): exportador, importador, commodity, portos, navio, transportadora, contrato (`/opcoes/*`), incoterm, unidade e moeda. Datas em `dd/MM/aaaa` na tela e `aaaa-MM-dd` no fio. Indicador em Sem_Dados exibe "Sem dados" com o `motivo`. Erro HTTP aparece em pt-BR com `correlationId`.

## 13. Consistência

Fonte única das contagens e do status de embarque: `MotorIndicadoresService` (`contarEmbarquesAtivos`) e `IndicadoresListaEmbarquesService`, ambos na porta `logistics.api`. `PortoApplicationService.kpis` (`embarquesAtivos` por porto) e `TransportadoraApplicationService.avaliar` (`totalEntregas`) usam o mesmo cálculo, e `EmbarqueQueryService` filtra a lista pelo mesmo critério (Requisito 7.12, Propriedade 12).

Consumidores externos verificados (tarefa 9.2): nenhum. Em `backend/src/main/java/com/eip/modules` os módulos `customs`, `bi`, `intelligence` e demais só referenciam embarque por `id` ou `reference` (consultas de rótulo em `BlJdbcAdapter` e `PackJdbcAdapter`, `CriacaoDocumentosEmbarquePort`) e não exibem contagem de embarques ativos nem status ou atraso de embarque. No frontend, `home-logged` só tem o item de menu `logistica/embarque` e `dashboards-criar` só lista campos do template "Logística", sem contagem. Não há dashboard principal com KPI de embarques, portanto nenhuma porta nova em `logistics.api` foi criada. Um futuro consumidor deve usar essas portas e não recalcular.
