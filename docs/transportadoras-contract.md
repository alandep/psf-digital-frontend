# Transportadoras (Logística) — contrato

Módulo `logistics`, tela `/logistica/transportadoras`. Sem mocks. Os números vêm de dados persistidos do Tenant (cadastro `transportadora` e embarques) pelo `MotorIndicadoresService`, que é determinístico e não usa IA. A IA só escreve texto sobre indicadores já calculados (`LogisticsAiService`). Nenhuma integração regulatória é acionada por esta tela.

Convenções: campos em `camelCase`, idênticos nos records Java (`com.eip.modules.logistics.adapter.in.bff.dto.transportadora`) e nos tipos TS (`src/types/transportadoras.ts`, mesmo nome de tipo e de campo). Datas `aaaa-MM-dd`, instantes ISO-8601. Erros no envelope `{code, message, correlationId, errors:[{field, message}]}`.

## 1. Domínio

- `modalPrincipal` (vocabulário único): `RODOVIÁRIO`, `FERROVIÁRIO`, `MARÍTIMO`, `FLUVIAL`, `AÉREO`, `MULTIMODAL`.
- `status`: `ATIVA`, `INATIVA`, `SUSPENSA`, `HOMOLOGAÇÃO`. Só transportadoras `ATIVA` entram no ranking da simulação.
- `shipmentStatus` e `trackingStatus` seguem `docs/embarques-contract.md` (`PLANEJADO`, `EM_TRANSITO`, `ENTREGUE`, `CANCELADO`; `On Time`, `Risk`, `Delayed`).
- **Sem_Dados**: todo indicador calculado é `Indicador<T>` = `{valor, semDados, motivo}`. Quando não há histórico, `semDados=true`, `valor=null` e `motivo` explica. Nunca há valor estimado, padrão ou constante no lugar. A tela mostra o estado "Sem dados" com o motivo. Motivos usados:
  - `Transportadora sem embarques entregues` (score, SLA, custo, tempo);
  - `Sem entregas com ETA e ATA` (SLA, pontualidade, tempo médio);
  - `Sem frete e quantidade em toneladas nos embarques entregues` (custo por tonelada);
  - `Histórico insuficiente para simular este transporte` (simulação).
- **Entrega**: embarque do Tenant com `shipmentStatus = ENTREGUE` e `transportadoraId` igual ao da transportadora. É a mesma contagem que a tela de Embarques exibe para a transportadora (Req. 16.6).

## 2. Dados

Reaproveita a tabela `transportadora` (V9) estendida pela V53: `legal_name`→`razaoSocial`, `trade_name`→`nomeFantasia`, `cnpj`, `primary_modal`→`modalPrincipal`, `country`, `state`, `city`, `address`, `contact_name`→`commercialContact`, `phone`, `email`, `website`, `status`, `created_by`, `updated_by`, `updated_at`. `UNIQUE (organization_id, cnpj)` parcial. RLS por `organization_id` (V4/V9). Não há tabela nova nesta tela. O cache de IA usa `transportadora_ai_insight` (V54).

Validação do cadastro (422, lista de campos inválidos):
- `razaoSocial`, `cnpj`, `modalPrincipal`, `country` e `status` obrigatórios;
- `cnpj`: o servidor remove a máscara, valida os 14 dígitos com `isValidCnpj` (dígitos verificadores) e grava só dígitos;
- `phone` (opcional): remove a máscara e exige 10 ou 11 dígitos;
- `email` (opcional): formato de e-mail; `website` (opcional): URL `http` ou `https`;
- `modalPrincipal` e `status` dentro do vocabulário da seção 1;
- CNPJ já existente no Tenant: HTTP 409 `CNPJ já cadastrado`;
- `version` divergente no PUT: HTTP 409.

## 3. Fórmulas (MotorIndicadoresService)

Todas as fórmulas usam só embarques entregues do Tenant ligados à transportadora e recebem os dados já carregados.

| Indicador | Fórmula | Sem_Dados quando |
|---|---|---|
| **SLA** e **pontualidade** (`sla`, `punctuality`; mesmo valor) | `calcularSla`: `100 × entregasNoPrazo / entregasContadas`, 2 casas (HALF_UP). Conta só entrega com ETA e ATA; no prazo quando `ATA ≤ ETA` | nenhuma entrega com ETA e ATA |
| **Custo por tonelada** (`custoPorTonelada`, `costPerTon`) | `calcularCustoPorTonelada`: `Σ custo de frete / Σ toneladas`, 2 casas (HALF_UP), em BRL. Toneladas por `converterParaToneladas` (`MT`, `TON`, `T` ×1; `KG` ÷1000; unidade desconhecida fica de fora). Entram só embarques com frete e quantidade > 0. Frete em moeda ≠ BRL entra convertido pela cotação PTAX do embarque (Req. 10.5); sem cotação, o embarque fica de fora | toneladas totais = 0 |
| **Tempo médio de entrega** (`avgDeliveryTimeDays`) | média em dias de `ETD → ATA` das entregas que têm as duas datas, 2 casas | nenhuma entrega com ETD e ATA |
| **Total de entregas** (`totalEntregas`, `totalDeliveries`) | contagem de embarques `ENTREGUE` da transportadora | nunca (0 é um valor) |
| **Score** (`score`) | `calcularScoreTransportadora` = `round((60 × pontualidade + 40 × custo) / pesos)`, em 0..100. `pontualidade = SLA/100`; `custo = min(1, custoReferencia / custoPorTonelada)` (1 quando o custo é 0). Sem custo ou sem referência, usa só a pontualidade (pesos = 60) | sem entregas ou sem SLA |
| **Custo de referência** | `custoMedioPorTonelada` dos KPIs: média simples do custo por tonelada das transportadoras do Tenant que têm valor | nenhuma transportadora com custo |

KPIs (`GET /kpis`), sobre o conjunto filtrado:
- `totalTransportadoras`: todas as que passam nos filtros; `ativas`: as com `status = ATIVA`;
- `transportadorasComEntregas`: as com pelo menos uma entrega, que formam a base das médias;
- `scoreMedio`, `slaMedio`, `custoMedioPorTonelada`: média simples, por transportadora, dos valores existentes. Transportadora sem entregas ou sem o indicador fica fora da média (Req. 16.5). Sem nenhuma, o KPI é Sem_Dados.

Alertas determinísticos (`TransportadoraAlerta`, nunca de IA): `SEM_ENTREGAS` (LOW), `SLA_BAIXO` (SLA < 80 → MEDIUM; < 60 → HIGH), `CUSTO_ACIMA_REFERENCIA` (custo > 1,2 × referência → MEDIUM), `STATUS_SUSPENSA` (HIGH), `STATUS_INATIVA` (LOW). A mensagem traz os números que dispararam a regra.

Ranking da simulação (`montarRankingTransportadoras`): só transportadora `ATIVA` com no mínimo `MIN_AMOSTRA_ROTA` (5) entregas na mesma origem, destino e modal. `sla = 100 × noPrazo / entregas`. Ordem: SLA desc, custo por tonelada asc (desconhecido por último), amostra desc, `carrierId` asc. `availability` é `null` enquanto não existir fonte de capacidade ou frota. `estimatedCost = costPerTon da melhor × quantity`. `estimatedTime` = média de dias `ETD → ATA` das entregas da melhor na rota. `eta = desiredDate + estimatedTime`.

## 4. Endpoints `/bff/logistica/transportadoras`

RBAC `logistica/transportadoras` via `@PreAuthorize("@rbac.can('logistica/transportadoras', ação)")`. Sem a permissão: HTTP 403. Registro de outro Tenant: HTTP 404.

| Método e caminho | Ação | Parâmetros | Entrada | Saída |
|---|---|---|---|---|
| `GET /kpis` | `view` | filtros da lista | — | `TransportadoraKpis` |
| `GET /` | `view` | `q` (razão social, nome fantasia ou CNPJ, com ou sem máscara), `modalPrincipal`, `status`, `state`, `minScore`, `maxCostPerTon`, `page` (0), `size` (20, máx. 100). Filtros em E lógico. Transportadora sem score fica fora quando `minScore` é informado, e sem custo quando `maxCostPerTon` é informado | — | `TransportadoraLista` (ordem: `razaoSocial` asc) |
| `GET /opcoes` | `view` | `q` opcional, `somenteAtivas` (padrão `false`) | — | `TransportadoraOpcao[]` (combos de embarque, BL e outras telas) |
| `GET /{id}` | `view` | — | — | `TransportadoraDetalhe` |
| `POST /` | `create` | — | `TransportadoraCadastroRequest` | `TransportadoraCadastrais` (201). 422 e 409 conforme a seção 2 |
| `PUT /{id}` | `edit` | — | `TransportadoraCadastroRequest` com `version` | `TransportadoraCadastrais`. 409 em `version` divergente ou CNPJ duplicado |
| `GET /{id}/ia/insights` | `view` | — | — | `TransportadoraInsights` com o último texto em cache, ou `ia = null` |
| `POST /{id}/ia/insights` | `view` | — | — | `TransportadoraInsights` com `ia` gerado. Cache por hash dos indicadores (`cached`). Mede a franquia de IA |
| `POST /simulacao` | `view` | — | `TransportadoraSimulacaoRequest` | `TransportadoraSimulacaoResultado`. Mede a franquia de IA |
| `GET /relatorio.pdf` | `view` | filtros da lista | — | PDF da lista com os filtros em vigor, KPIs, nome do Tenant, data e hora. O acesso é registrado na auditoria |

O `GET /` já existente em `RegistrosBffController` (leitura simples) passa a devolver `TransportadoraLista`. Consumidores de combo (`LogisticsRegistrosHttpService`, formulários de embarque e BL) migram para `GET /opcoes`.

Cada criação e edição vai para o `Historico_Alteracoes` e para o `AuditEvent`, com o usuário da identidade autenticada.

## 5. DTOs

Tipos genéricos: `Indicador<T>` = `{valor: T | null, semDados: boolean, motivo: string | null}` (`src/types/indicador.ts`, record `Indicador` em `logistics.api`).

| DTO (Java e TS) | Campos |
|---|---|
| `TransportadoraKpis` | `totalTransportadoras`, `ativas`, `transportadorasComEntregas`, `scoreMedio` Indicador<int>, `slaMedio` Indicador<decimal>, `custoMedioPorTonelada` Indicador<decimal> |
| `TransportadoraListaItem` | `id`, `razaoSocial`, `nomeFantasia`, `cnpj` (14 dígitos), `modalPrincipal`, `country`, `state`, `city`, `status`, `score` Indicador<int>, `sla` Indicador<decimal>, `custoPorTonelada` Indicador<decimal>, `totalEntregas` |
| `TransportadoraLista` | `items[]`, `page`, `size`, `totalElements` |
| `TransportadoraCadastroRequest` | `razaoSocial`, `nomeFantasia`, `cnpj`, `modalPrincipal`, `country`, `state`, `city`, `address`, `commercialContact`, `phone`, `email`, `website`, `status`, `version` |
| `TransportadoraCadastrais` | os campos do request mais `id`, `createdAt`, `updatedAt`; `version` sempre preenchido |
| `TransportadoraDetalhe` | `cadastrais`, `servicosCobertura`, `desempenho`, `embarquesLigados[]` (50 mais recentes por `updatedAt` desc), `totalEmbarquesLigados`, `iaInsights` |
| `TransportadoraServicosCobertura` | `modalPrincipal`, `modaisOperados[]`, `portos[]`, `paises[]`, `rotasFrequentes[]` (até 10, por `shipmentCount` desc), `amostraEmbarques`; tudo derivado dos embarques |
| `RotaFrequente` | `origin`, `destination`, `shipmentCount`, `avgTimeDays` Indicador<decimal>, `avgFreightCost` Indicador<decimal> (BRL) |
| `TransportadoraDesempenho` | `score`, `punctuality`, `sla`, `avgDeliveryTimeDays`, `costPerTon` (todos Indicador), `totalDeliveries` |
| `TransportadoraEmbarqueLigado` | `id`, `shipmentNumber`, `portOriginName`, `portDestinationName`, `transportMode`, `quantity`, `unit`, `etd`, `eta`, `ata`, `delayDays`, `shipmentStatus`, `trackingStatus` (mesmos nomes e cálculos de `docs/embarques-contract.md`) |
| `TransportadoraInsights` | `score` Indicador<int>, `alerts[]` (`TransportadoraAlerta`), `ia` (`TransportadoraTextoIa`, nulo até ser pedido) |
| `TransportadoraAlerta` | `severity` (`LOW`..`CRITICAL`), `code`, `message` |
| `TransportadoraTextoIa` | `executiveSummary`, `suggestions[]` (`TransportadoraSugestao`: `action`, `reason`), `model`, `generatedAt`, `cached`, `unavailableReason` |
| `TransportadoraOpcao` | `id`, `nome`, `cnpj`, `status` |
| `TransportadoraSimulacaoRequest` | `origin` e `destination` (id de porto), `product` (id da commodity), `quantity` (toneladas, > 0), `modal`, `incoterm`, `desiredDate` (não pode estar no passado) |
| `TransportadoraSimulacaoResultado` | `semDados`, `motivo`, `bestCarrierId`, `bestCarrier`, `estimatedCost`, `estimatedTime`, `eta`, `availability`, `sampleSize`, `ranking[]`, `aiExplanation`, `aiUnavailableReason` |
| `TransportadoraRankingItem` | `position`, `carrierId`, `carrierName`, `sla`, `costPerTon` Indicador<decimal>, `availability`, `sampleSize` |

Regras da IA (Req. 18.6 e 24):
- o prompt recebe só os indicadores calculados e a instrução de não criar números, datas, normas ou nomes;
- o trecho com número, data ou código fora da entrada é descartado e a ocorrência é registrada;
- com franquia esgotada ou IA indisponível, `ia.executiveSummary` e `aiExplanation` ficam nulos, o motivo vai em `unavailableReason` ou `aiUnavailableReason`, e score, alertas, ranking e indicadores continuam completos;
- sem transportadora qualificada, a simulação responde `semDados=true` com o motivo `Histórico insuficiente para simular este transporte`, sem chamar a IA.

## 6. Indicadores removidos por falta de fonte real

O EIP não registra avarias, incidentes, devoluções, pesquisa de satisfação, tempo de atendimento nem rastreamento por GPS. Por isso não existem no contrato, no DTO nem na tela, a menos que uma fonte persistida seja definida aqui em revisão futura:

| Removido | Estava em |
|---|---|
| Taxa de avaria (`damageRate`) | `PerformanceIndicator` |
| Taxa de incidente (`incidentRate`) | `PerformanceIndicator` |
| Taxa de devolução (`returnRate`) | `PerformanceIndicator` |
| NPS (`nps`) | `PerformanceIndicator` |
| Tempo médio de resposta (`avgResponseTime`) | `PerformanceIndicator` |
| Posição GPS (`latitude`, `longitude`) | `TrackingEvent` |
| Velocidade (`speed`) | `TrackingEvent` |

Também removidos pelo mesmo motivo: nota geral (`overallRating`), custo por km (`costPerKm`, não há distância), emissões e nível de risco da simulação (`emissions`, `riskLevel`), frota (`CarrierFleet`), serviços com capacidade e certificações digitadas (`CarrierService`), aeroportos e terminais ferroviários da cobertura, `confidence`, `financialImpact` e `operationalImpact` das sugestões, e o ranking com `score` e `availability` em texto fixo.

No TS, os campos acima seguem declarados como opcionais com `@deprecated` em `src/types/transportadoras.ts` só para o mock atual continuar compilando. Saem junto com `TransportadorasMockService` (tarefa 7.16).

## 7. Frontend

Tipos novos em `src/types/transportadoras.ts` com os mesmos nomes dos DTOs. Os tipos antigos (`Transportadora`, `PerformanceIndicator`, `CarrierAIInsights`, `TransportSimulationRequest`, `TransportSimulationResult` e outros) ficam `@deprecated` até a remoção do mock. A tela mostra `Sem dados` com o `motivo` quando `semDados` é verdadeiro, separa "Gerado por IA" dos indicadores calculados e usa `Combo_Referencia` para modal, país, estado, cidade, origem, destino, produto e incoterm; CNPJ e telefone usam `InputMaskDirective` e o dado trafega sem máscara.
