# Contrato da tela Containers (backend ↔ frontend)

Spec: `.kiro/specs/logistica-compliance-navios-containers-licencas-producao` (Requisitos 5 a 8 e 22; Fórmulas F4 e F5).
DTOs Java: `com.eip.modules.logistics.adapter.in.bff.dto.container`. Tipos TS: `src/types/containers.ts`.
As chaves JSON são conferidas por `ContainerDtoKeysContractTest` (snapshot `backend/src/test/resources/contract/containers-keys.json`)
e por `src/types/containers-keys.contract.spec.ts`. Para regravar o snapshot após mudança intencional:
`mvn -o test -Dtest=ContainerDtoKeysContractTest -Dcontract.update=true`.

Convenções: `camelCase`; datas `aaaa-MM-dd`; datas e horas ISO-8601; campos ausentes no JSON = **Sem_Dados** (o motivo vai em
`semDados` quando existe). Valores monetários em **USD** com duas casas (HALF_UP), sem conversão manual. Erros usam o envelope
`{code, message, correlationId, errors:[{field, message}]}` (422, 409, 403, 404).

## 1. Vocabulários únicos

| Vocabulário | Valores |
|---|---|
| `status` | `RESERVADO`, `GATE_IN`, `CARREGADO`, `EM_TRANSITO`, `CHEGOU`, `GATE_OUT`, `DEVOLVIDO`, `RETIDO` |
| `size` (tamanho) | `20FT`, `40FT`, `40HC`, `45HC` |
| `equipmentType` (tipo) | `DRY`, `REEFER`, `OPEN_TOP`, `FLAT_RACK`, `TANK` |

Rótulos pt-BR dos chips: Todos, Reservado, Gate-In, Carregado, Em Trânsito, Chegou, Gate-Out, Devolvido, Retido.
Os valores em inglês antigos do frontend (`BOOKED`, `LOADED`, `IN_TRANSIT`, `ARRIVED`, `DETAINED`, `RETURNED`) deixam de existir.
`Container_Ativo` = status diferente de `DEVOLVIDO`.

### Mapa legado ↔ novo (tamanho/tipo)

O embarque (aba Containers) mantém o vocabulário legado `containerType` (`20GP`, `40HC`, `40HQ`, `BULK`) na coluna `container.tipo`.

| Legado (embarque) → tela | Tela (`size`) → legado |
|---|---|
| `20GP` → `20FT` / `DRY` | `20FT` → `20GP` |
| `40HC` → `40HC` / `DRY` | `40FT` → `40HC` |
| `40HQ` → `40HC` / `DRY` | `40HC` → `40HQ` |
| `BULK` → sem tamanho/tipo (Sem_Dados) | `45HC` → `40HQ` |

A coluna legada só é regravada quando o container nasce ou é editado pela tela Containers (pelo mapa da direita) ou quando a aba do
embarque altera o tipo (pelo mapa da esquerda, só se o tamanho ainda não existe ou o tipo legado mudou).

## 2. Endpoints (`/bff/logistica/containers`) e RBAC

Tela RBAC: `logistica/containers`. Sem a ação, resposta **403**. Identificador de outro Tenant ou inexistente: **404**.

| Método e caminho | Ação | Descrição |
|---|---|---|
| `GET /` | `view` | Lista paginada (`ContainerPaginaDTO`). Filtros `q`, `tamanho`, `tipo`, `navioId`, `status`, `sort`, `page`, `size` |
| `GET /resumo` | `view` | `ContainerResumoListaDTO`: KPIs e chips do conjunto filtrado **sem** o filtro de status. Mesmos parâmetros da lista (exceto `sort`, `page`, `size`) |
| `GET /{id}` | `view` | `ContainerDetalheDTO` (abas Informações, Datas e Demurrage; `ia` só se já houver cache) |
| `GET /{id}/ia` | `view` | `ContainerIaDTO` gerado por `LogisticsAiService` (cache `container_ai_insight`, V67). Falha da IA vira `aiNotice` |
| `POST /` | `create` | Cadastro (`ContainerEntradaDTO`), 201 com `ContainerDetalheDTO` |
| `PUT /{id}` | `edit` | Edição; `version` obrigatório |
| `POST /{id}/status` | `edit` | Mudança de status (`ContainerStatusEntradaDTO`) |
| `GET /{id}/arquivos` | `view` | Anexos (`ContainerArquivoDTO[]`) |
| `POST /{id}/arquivos` | `edit` | Upload `multipart/form-data` (`file`, `docKind`): PDF/PNG/JPEG até 15 MB; 422 em `file` com a causa |
| `GET /{id}/arquivos/{arquivoId}/download` | `view` | URL assinada de curta duração |
| `POST /{id}/arquivos/{arquivoId}/ocr` | `edit` | OCR do anexo (`BILL_OF_LADING`); sugestões só são gravadas no anexo |
| `POST /{id}/arquivos/{arquivoId}/ocr/aplicar` | `edit` | Aplica apenas os `campos` aceitos pelo usuário |
| `GET /relatorio.csv`, `GET /relatorio.pdf` | `export` | Mesmos filtros da lista, todas as páginas; registra a exportação na auditoria |
| `GET /opcoes/{embarques,navios,bls,produtos,clientes,portos}` | `view` | Combos (`{id, nome}`) |

Parâmetros da lista: `q` (número, booking ou BL; sem diferenciar caixa e acentos), `tamanho` (valor de `size`), `tipo` (valor de
`equipmentType`), `navioId` (uuid), `status`, todos combinados com E lógico. `sort`: `numero`, `status`, `freeDays` (Free Days
restantes) ou `updatedAt`, com `,asc` ou `,desc` (padrão: `updatedAt` decrescente). `size` padrão 20, máximo 100.

Combos: valor inválido de `tamanho`, `tipo` ou `status` responde 422 no campo.

## 3. DTOs

`ContainerResumoDTO` (linha da lista): `id`, `containerNumber`, `size?`, `equipmentType?`, `status`, `location?`, `vesselId?`, `vesselName?`,
`bookingNumber?`, `shipmentId?`, `shipmentNumber?`, `freeDays`, `freeDaysRemaining`, `demurrageRisk`, `updatedAt`, `version`.

`ContainerResumoListaDTO`: `kpis` (`ContainerKpisDTO`: `totalAtivos`, `riscoDemurrage`, `custoDemurrageTotal`, `custoMoeda` = `USD`,
`dwellTimeMedio?` ausente = Sem_Dados) e `chips` (`ContainerChipsDTO`: `todos` e `porStatus` com os oito status, zero quando vazio).

`ContainerDetalheDTO`: campos de `ContainerResumoDTO` mais `informacoes`, `datas`, `demurrage` e `ia?`.
Aba Demurrage: `freeDays`, `daysUsed`, `freeDaysRemaining`, `excessDays`, `demurrageDailyRate`, `demurrageCost`, `detentionDays`,
`detentionCost`, `accumulatedCost`, `projectedCost?`, `currency` = `USD`, `semDados` (campo → motivo). O valor cobrado por armador ou
terminal é sempre Sem_Dados com o motivo **"Sem fonte do armador ou terminal"** (chave `cobrancaArmadorTerminal`).

`ContainerEntradaDTO`: `containerNumber`*, `size`*, `equipmentType`*, `shipmentId`, `vesselId`*, `bookingNumber`*, `billOfLadingId`, `commodityId`*,
`shipperId`*, `consigneeId`*, `grossWeight`, `sealNumber`, `originPortId`, `destinationPortId`, `freeDays`*, `demurrageDailyRate`*,
`detentionDailyRate`, `detentionFreeDays`, `version` (obrigatório na edição). Os campos marcados com * vêm do embarque quando `shipmentId` é informado.

`ContainerStatusEntradaDTO`: `status`, `date`, `version`.

### Regras de cadastro e edição

- Número normalizado para maiúsculas e sem espaços (`AAAA0000000`); inválido pela ISO 6346 (`Iso6346`, com dígito verificador): **422** em `containerNumber`
  ("Número de container inválido").
- Número já existente no Tenant em container não `DEVOLVIDO`: **409** "Container já ativo" (índice parcial `ux_container_org_numero_ativo`).
  O mesmo número no mesmo embarque: **409** "Container já informado neste embarque".
- Com `shipmentId`, navio, booking, shipper (exportador), consignee (importador) e commodity são preenchidos pelo embarque; valor enviado
  diferente do embarque: **422** no campo divergente ("Diverge do embarque selecionado"). BL, origem e destino do embarque preenchem os ausentes.
- `freeDays`, `demurrageDailyRate`, `detentionDailyRate` e `detentionFreeDays` negativos: **422** no campo.
- Peso bruto menor que a tara ou diferente de tara + líquido (`ContainerPesosValidator`, tolerância 0,01): **422** em `grossWeight`.
- `version` diferente do persistido: **409**. A coluna `container.version` é incrementada por trigger em qualquer alteração da linha
  (tela Containers ou aba Containers do embarque).
- O container da tela e o da aba Containers do embarque são o **mesmo registro** (tabela `container`); `containerCount` do embarque é a
  contagem de containers por `embarque_id`.
- Criação, edição, mudança de status e anexos entram no Historico_Alteracoes com `entity_type = CONTAINER`.

### Mudança de status e datas

Data exigida por status (campo `date` do corpo; 422 em `date` quando ausente): `GATE_IN` → gate-in (`gateInDate`); `CARREGADO` → embarque
(`loadDate`); `CHEGOU` → descarga (`dischargeDate`); `GATE_OUT` → gate-out (`gateOutDate`); `DEVOLVIDO` → devolução (`returnDate`).
`RESERVADO`, `EM_TRANSITO` e `RETIDO` não exigem data. Ordem obrigatória entre as datas informadas:
`gate-in ≤ embarque ≤ descarga ≤ gate-out ≤ devolução`; violação: **422** "Datas fora de ordem" no campo da data que quebrou a ordem.

## 4. Fórmulas

Todas as funções recebem a data de consulta `hoje`. `dias(a, b)` = dias corridos (`ChronoUnit.DAYS`). Valores monetários: `BigDecimal`, duas casas, `HALF_UP`.

**F4 — Demurrage, detention e projeção**
- `diasUsados = descarga == null ? 0 : max(0, dias(descarga, gateOut ?? hoje))`
- `freeRestantes = max(0, freeDays − diasUsados)`; `excedentes = max(0, diasUsados − freeDays)`
- `custoDemurrage = excedentes × taxaDemurrage`
- `diasDetention = gateOut == null ? 0 : max(0, dias(gateOut, devolucao ?? hoje))`
- `custoDetention = max(0, diasDetention − freeDaysDetention) × taxaDetention` (taxa ou Free Days ausentes valem 0)
- `custoAcumulado = custoDemurrage + custoDetention`
- `projecao = descarga == null ? Sem_Dados : custoAcumulado(hoje + 7 dias)`, com as mesmas datas e taxas.
- Moeda USD, sem conversão manual.

**F5 — Risco, KPIs, chips e localização**
- `emRisco = ativo && descarga != null && gateOut == null && freeRestantes ≤ 2`.
- `totalAtivos` = contagem de Container_Ativo; `riscoDemurrage` = contagem de `emRisco`; `custoDemurrageTotal` = soma de `custoAcumulado` dos ativos;
  `dwellTimeMedio` = média, uma casa decimal HALF_UP, de `dias(gateIn, gateOut ?? hoje)` dos ativos com `gateIn`; sem nenhum, Sem_Dados (nunca zero).
- Chips: contagem por status sobre o conjunto filtrado por busca, tamanho, tipo e navio, **sem** o filtro de status; `todos` = tamanho desse conjunto.
  Invariante: a soma dos oito status é igual a `todos`.
- Localização: `RESERVADO` e `GATE_IN` no porto de origem; `CARREGADO` no porto de origem "(a bordo do navio)"; `EM_TRANSITO` "Em trânsito, a bordo do
  navio"; `CHEGOU`, `GATE_OUT` e `DEVOLVIDO` no porto de destino; `RETIDO` no último porto da movimentação registrada (destino com data de descarga,
  origem com gate-in ou embarque). Origem e destino do container; na falta, os do embarque. Sem dado: ausente (Sem_Dados "Localização não informada").
- Determinismo: entradas iguais (datas, Free Days, taxas e `hoje`) geram saídas iguais. Metamórfica: com gate-out ausente e excedentes > 0, avançar `hoje`
  em um dia aumenta o custo de demurrage exatamente pela taxa diária.

## 5. Anexos e OCR

Tabela `container_arquivo` (V66, padrão de `embarque_arquivo`). Tipos aceitos em `docKind`: `BILL_OF_LADING`, `PACKING_LIST`, `COMMERCIAL_INVOICE`, `OUTRO`.
OCR somente para `BILL_OF_LADING`; sugestões para `vesselId`, `originPortId`, `destinationPortId`, `shipperId` e `consigneeId`, aplicadas apenas por
`POST .../ocr/aplicar`. Nome lido sem correspondência única no cadastro vira discrepância e nunca é gravado. Falha de OCR ou franquia esgotada mantém o arquivo.

## 6. Migrations

| Versão | Conteúdo |
|---|---|
| V65 `logistics_container_fields` | Colunas da tela em `container`, preenchimento de `status`/`tamanho`/`tipo_equipamento` das linhas existentes, índice único parcial `(organization_id, numero) WHERE status <> 'DEVOLVIDO'`, trigger de `version`/`updated_at`, `entity_type` `NAVIO` e `CONTAINER` no histórico. Números repetidos entre embarques recebem o sufixo `-DUPn` (nenhuma linha é apagada) |
| V66 `logistics_container_arquivo` | `container_arquivo` |
| V67 `logistics_container_ai_insight` | `container_ai_insight` |
