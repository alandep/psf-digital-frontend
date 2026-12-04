# Portos & Terminais — contrato

Módulo `logistics` (`RegistrosBffController` estendido), mesmo padrão de `docs/bill-of-lading-contract.md`. Sem mocks. Os números vêm de dados persistidos do Tenant; o cálculo é do `MotorIndicadoresService` (determinístico, sem IA). Onde não há dado real o campo é um `Indicador` em Sem_Dados, nunca um valor estimado. DTOs Java em `com.eip.modules.logistics.adapter.in.bff.dto.porto` (records, `camelCase`); tipos TS em `src/types/portos.ts` com os mesmos nomes de tipo e de campo (Requisitos 2.3 e 2.4). Datas em JSON: `aaaa-MM-dd` (`LocalDate`) e ISO-8601 (`Instant`). Integrações regulatórias continuam somente leitura.

## 1. Convenções

**Indicador** (`com.eip.modules.logistics.api.Indicador<T>` ↔ `Indicador<T>` em `src/types/indicador.ts`): `{ valor: T | null, semDados: boolean, motivo: string | null }`. Com `semDados = true`, `valor` é `null` e `motivo` explica (a tela exibe Sem_Dados e o motivo). Todo indicador opcional de porto usa este tipo.

**Vocabulários** (valores de fio):
- `portType`: `MARÍTIMO`, `FLUVIAL`, `AÉREO`, `FERROVIÁRIO`, `MULTIMODAL` (valores atuais do tipo TS `PortType`, com acento).
- `operationalStatus`: `OPERACIONAL`, `PARCIAL`, `CONGESTIONADO`, `INOPERANTE`, `MANUTENÇÃO`.
- `congestionLevel`: `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` (`LogisticsContract.CongestionLevel`).
- `shipmentStatus`: `PLANEJADO`, `EM_TRANSITO`, `ENTREGUE`, `CANCELADO`; `trackingStatus`: `On Time`, `Risk`, `Delayed`. Vocabulário único de `docs/embarques-contract.md`; Embarque_Ativo = status diferente de `ENTREGUE` e `CANCELADO`.
- `supportedModals`: lista de `portType`. `equipment` e `customsServices`: textos livres do cadastro.

**Erros**: envelope `{code, message, correlationId, errors:[{field, message}]}`. 422 campo obrigatório ausente ou inválido; 409 UN/LOCODE duplicado ("Porto já cadastrado") ou `version` divergente; 403 sem permissão; 404 id de outro Tenant (RLS).

## 2. Dados

Cadastro em `porto` (V9 + V52): `porto_referencia_id`, `unlocode`, `city`, `latitude`, `longitude`, `type`, `operator`, `annual_capacity`, `operational_status`, `operating_hours`, infraestrutura (`berths_count`, `max_draft`, `storage_capacity`, `silos_count`, `warehouses_count`, `container_yard_capacity`, `equipment`, `daily_throughput`, `modals_served`, `customs_services`), `created_by`, `updated_by`, `updated_at`. UN/LOCODE único por Tenant. Nome, UN/LOCODE e país vêm de `porto_referencia` (V43) pelo `portoReferenciaId` e não são aceitos no corpo. Cache de IA: `porto_ai_insight` (V54). Histórico: `logistics_historico_alteracao` (V51) e `AuditEvent`.

Os indicadores usam os embarques do Tenant cujo porto de origem, de destino ou de transbordo é o porto. "Embarques históricos" são os embarques `ENTREGUE` do porto.

## 3. Endpoints `/bff/logistica/portos` (RBAC `logistica/portos`)

Filtros comuns de lista e KPIs (E lógico): `q` (nome ou código/UN/LOCODE, sem caixa e sem acento), `country`, `portType`, `operationalStatus`, `congestionLevel`.

| Caminho | Método | RBAC | Parâmetros | Entrada | Saída |
|---|---|---|---|---|---|
| `/` | GET | `view` | filtros comuns, `page` (0), `size` (20, máx. 100) | — | `PortoLista` |
| `/kpis` | GET | `view` | filtros comuns | — | `PortoKpis` |
| `/opcoes` | GET | `logistica/embarque` `view` | — | — | `PortoView[]` (combo de portos; formato atual do `GET /portos`, movido para cá) |
| `/{id}` | GET | `view` | `id` | — | `PortoDetalhe` (abas Dados Gerais e Infraestrutura) |
| `/` | POST | `create` | — | `PortoCadastroRequest` | `PortoDetalhe` (201) |
| `/{id}` | PUT | `edit` | `id` | `PortoCadastroRequest` (com `version`) | `PortoDetalhe` |
| `/{id}/indicadores` | GET | `view` | `id` | — | `PortoIndicadoresOperacionais` |
| `/{id}/rotas` | GET | `view` | `id` | — | `PortoRotaLogistica[]` |
| `/{id}/embarques` | GET | `view` | `id` | — | `PortoEmbarques` |
| `/{id}/insights` | GET | `view` | `id` | — | `PortoInsights` (score, alertas e ranking; resumo só se já em cache) |
| `/{id}/insights` | POST | `view` | `id` | — | `PortoInsights` (gera o resumo executivo com IA e mede a franquia) |
| `/simulacao` | POST | `view` | — | `PortoSimulacaoRequest` | `PortoSimulacaoResposta` (mede a franquia de IA) |
| `/relatorio.pdf` | GET | `view` | filtros comuns | — | PDF da lista com filtros, KPIs, nome do Tenant, data e hora |

A lista é ordenada por `name` ascendente e depois `id`. O `GET /portos` anterior (`PortoView[]`, RBAC `logistica/embarque` `view`) passa a ser `GET /portos/opcoes` para não colidir com a lista nova; consumidores de combo (embarque, BL) devem apontar para ele.

### 3.1 DTOs de saída

- **PortoKpis**: `totalPortos`, `portosOperacionais` (`operationalStatus = OPERACIONAL`), `portosCongestionados` (`congestionLevel` `HIGH` ou `CRITICAL`), `scoreLogisticoMedio` (`Indicador<number>`: média arredondada dos scores com valor; Sem_Dados se nenhum porto tem score), `embarquesAtivos` (Embarque_Ativo distintos que passam por qualquer porto do filtro; igual ao resumo de Embarques para o mesmo conjunto, Requisito 12.3).
- **PortoLista**: `items: PortoListaItem[]`, `total`, `page`, `size`.
- **PortoListaItem**: `id`, `name`, `unLocode`, `country`, `city`, `portType`, `operator`, `annualCapacity`, `operationalStatus`, `logisticsScore` (`Indicador<number>`), `congestionLevel` (`Indicador<CongestionLevel>`), `lastUpdated`.
- **PortoDetalhe**: `dadosGerais: PortoDadosGerais`, `infraestrutura: PortoInfraestrutura`.
- **PortoDadosGerais**: `id`, `portoReferenciaId`, `name`, `unLocode`, `country`, `city`, `latitude`, `longitude`, `portType`, `operator`, `annualCapacity`, `operationalStatus`, `operatingHours`, `lastUpdated`, `version`.
- **PortoInfraestrutura**: `berthCount`, `maxDraft`, `storageCapacity`, `siloCount`, `warehouseCount`, `containerYardCapacity`, `equipment[]`, `dailyMovementCapacity`, `supportedModals[]`, `customsServices[]`. Lidos do cadastro; campo não informado é `null` (listas vazias).
- **PortoIndicadoresOperacionais**: `portId`, `avgWaitTime`, `avgBerthingTime`, `avgClearanceTime` (`Indicador<number>`, em dias), `currentOccupancy` (`Indicador<number>`, razão 0..1), `congestionLevel`, `dailyMovement` (`Indicador<number>`, embarques/dia), `sampleSize`, `lastUpdated`.
- **PortoRotaLogistica**: `id`, `portId`, `origin`, `destination`, `shipmentCount`, `avgTime` (`Indicador<number>`, dias), `avgCost` (`Indicador<number>`, BRL). Rotas agrupadas por (porto de origem, porto de destino) dos embarques do porto. Não há distância, emissões, segmentos nem riscos (sem fonte documentada).
- **PortoEmbarques**: `ativos[]` e `entreguesRecentes[]` (últimos 20 `ENTREGUE` por ATA decrescente) de **PortoEmbarque**: `id`, `portId`, `shipmentNumber`, `bookingNumber`, `containerNumbers[]`, `vesselName`, `etd`, `eta`, `ata`, `shipmentStatus`, `trackingStatus`, `documentos[]` (**PortoDocumento**: `kind` em `DUE|RE|INVOICE|PACKING_LIST|BL|CERTIFICADO`, `number`, `status`, lidos do `Modulo_Customs` como em Embarques). A tela abre o detalhe em `/logistica/embarque`.
- **PortoInsights**: `portId`, `logisticsScore`, `alerts[]` (**PortoAlerta**: `severity`, `message`, `detectedAt`), `portRanking[]` (**PortoRankingItem**: `position`, `portId`, `portName`, `logisticsScore`, `congestionLevel`), `executiveSummary`, `aiNotice`, `model`, `generatedAt`, `cached`. Score, alertas e ranking não dependem da IA. Com IA indisponível ou franquia esgotada, `executiveSummary = null` e `aiNotice` traz a mensagem.

### 3.2 DTOs de entrada

- **PortoCadastroRequest**: `portoReferenciaId` (obrigatório), `country`, `city`, `latitude` (-90..90), `longitude` (-180..180), `portType` (obrigatório), `operator`, `annualCapacity` (≥ 0), `operationalStatus` (obrigatório), `operatingHours`, `infraestrutura: PortoInfraestrutura`, `version` (obrigatório no PUT). O usuário de criação/edição vem da identidade autenticada. Cada criação e edição vai ao Historico_Alteracoes e ao `AuditEvent`.
- **PortoSimulacaoRequest**: `product` (id do cadastro de produtos), `quantity` (> 0), `origin` e `destination` (códigos do Servico_Referencias), `incoterm`, `date` (`aaaa-MM-dd`, não pode ser anterior a hoje, senão 422 no campo `date`).
- **PortoSimulacaoResposta**: `resultado: Indicador<PortoSimulacaoResultado>`, `explanation` (texto da IA sobre as alternativas já calculadas), `aiNotice`.
- **PortoSimulacaoResultado**: `bestPort`, `bestRoute`, `estimatedCost` (BRL), `estimatedTime` (dias), `eta`, `delayRate`, `sampleSize`, `alternatives[]`.
- **PortoSimulacaoAlternativa**: `position`, `portId`, `port`, `routeId`, `route`, `cost` (BRL), `time` (dias), `delayRate` (0..1), `sampleSize`.

## 4. Fórmulas (Motor_Indicadores)

Todas as funções são puras; a data atual é parâmetro.

**Ocupação** = `embarquesAtivos / capacidade`, onde `capacidade` = `dailyMovementCapacity` do cadastro (número de embarques que o porto comporta em operação simultânea, informado pelo operador). Sem capacidade informada ou ≤ 0: ocupação e congestionamento em Sem_Dados ("Capacidade não informada no cadastro do porto"), sem divisão por zero.

**Congestionamento** (sobre a ocupação): `LOW` < 0,5; `MEDIUM` [0,5; 0,75); `HIGH` [0,75; 0,9); `CRITICAL` ≥ 0,9. Valores nos limites pertencem à faixa superior.

**Score logístico do porto** (0–100, inteiro): cada componente é uma "qualidade" em [0, 1]:

| Componente | Peso | Qualidade |
|---|---|---|
| Tempo médio de espera | 30 | `1 − min(esperaMediaDias, 7) / 7` |
| Ocupação | 25 | `1 − clamp01(ocupação)` |
| Taxa de atraso | 30 | `1 − clamp01(taxaAtraso)` |
| Completude do cadastro | 15 | `clamp01(completude)` |

`score = round(100 × Σ(peso × qualidade) / Σ(peso))` somando só os componentes informados; espera, ocupação e atraso ausentes saem da soma e os pesos restantes são renormalizados, nunca preenchidos com palpite. O cadastro sempre entra. **Sem_Dados** ("Sem embarques históricos no porto") quando o porto não tem embarque histórico.

Entradas calculadas dos dados do Tenant: `esperaMediaDias` = média de `max(0, ATA − ETA)` em dias dos embarques `ENTREGUE` com destino no porto; `taxaAtraso` = embarques `ENTREGUE` do porto com `delayDays > 0` / embarques `ENTREGUE` do porto; `completude` = campos preenchidos / campos de cadastro avaliados (país, cidade, latitude, longitude, tipo, operador, capacidade anual, status operacional, horário, berços, calado, armazenagem, pátio, movimentação diária, modais, serviços aduaneiros).

**Indicadores operacionais**: `avgWaitTime` = `esperaMediaDias` acima. `avgBerthingTime` e `avgClearanceTime` ficam em Sem_Dados ("Sem registro de atracação/liberação") enquanto o EIP não grava esses eventos. `dailyMovement` = embarques com ETD (porto de origem) ou ATA (porto de destino) nos últimos 30 dias / 30, 2 casas. `currentOccupancy` e `congestionLevel` como acima. Sem embarque no histórico, cada indicador respectivo é Sem_Dados.

**Rotas**: `avgTime` = média de `ATA − ETD` em dias; `avgCost` = média do custo logístico total em BRL dos embarques `ENTREGUE` da rota que têm custo em BRL conhecido (moeda diferente de BRL sem PTAX fica fora). Sem amostra, Sem_Dados.

**Ranking de portos**: score decrescente, portos em Sem_Dados por último, depois `name` ascendente e `id` ascendente.

**Alertas determinísticos**: congestionamento `HIGH` (severidade HIGH) ou `CRITICAL` (CRITICAL); `operationalStatus` `CONGESTIONADO`, `INOPERANTE` ou `MANUTENÇÃO` (HIGH); taxa de atraso ≥ 0,3 com ao menos 5 embarques históricos (MEDIUM); cadastro sem capacidade (LOW). Não há alerta de clima, de manutenção programada nem de fonte externa.

## 5. Simulação de exportação

1. Considera os embarques `ENTREGUE` do Tenant com a mesma origem e o mesmo destino do pedido. A amostra é o total desses embarques.
2. Amostra menor que `MIN_AMOSTRA_ROTA` (5): `resultado` em Sem_Dados com o motivo "Histórico insuficiente para simular esta rota", sem valores estimados e sem chamada à IA.
3. Agrupa por (porto, rota) e calcula por grupo: `sampleSize`; `cost` = média do custo logístico total em BRL (só custos conhecidos, 2 casas, HALF_UP); `time` = média de dias de trânsito (só valores conhecidos); `delayRate` = embarques com atraso / `sampleSize` (4 casas).
4. **Ordenação das alternativas**: `delayRate` ascendente, `cost` ascendente, `time` ascendente (valores nulos por último), `portId` ascendente, `routeId` ascendente. `position` começa em 1; a melhor alternativa é a primeira e define `bestPort`, `bestRoute`, `estimatedCost`, `estimatedTime` e `delayRate`.
5. `eta` = `date` + `estimatedTime` arredondado para cima em dias; nulo se `estimatedTime` for nulo.
6. `quantity` e `incoterm` são registrados e enviados à IA como contexto, mas não alteram os números: custo e tempo são médias por embarque do histórico, sem escala por quantidade.
7. A IA recebe só o resultado calculado, só escreve a explicação, e trechos com número, data ou código ausente da entrada são descartados (Requisito 24). A chamada é medida na franquia de IA do Tenant. Resposta sem porto fixo e sem valor constante.

## 6. Itens removidos por falta de fonte real

Distância total e por segmento, emissões estimadas, segmentos de rota, riscos de rota em texto, nível de risco textual da simulação, previsão de clima e manutenção programada, congestionamento externo e AIS (Requisitos 13.5, 15.10, 22.12). O tipo TS legado mantém `totalDistance`, `estimatedEmissions`, `distance` e `emissions` como opcionais `@deprecated` até a remoção do `PortosMockService`.

## 7. Frontend

Trocar `PortosMockService` por `PortosHttpService` sobre os endpoints acima. Combos: país (Servico_Referencias), porto de referência, país e cidade do cadastro, produto, origem, destino e incoterm da simulação; data prevista com datepicker pt-BR. Indicador em Sem_Dados exibe "Sem dados" com o `motivo`. Ocupação é razão 0..1 e deve ser exibida em porcentagem.
