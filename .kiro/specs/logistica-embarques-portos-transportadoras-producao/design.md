# Design Document — Logística: Embarques, Portos & Terminais, Transportadoras (produção)

## Decisões adotadas sem resposta do usuário

O usuário pediu para seguir sem responder as perguntas em aberto da fase de requisitos. Para não bloquear o design, as seguintes decisões foram adotadas e valem como parte do contrato desta feature:

1. **Convenção de nomes**: todo DTO novo do Backend_EIP usa `camelCase` e todo `Tipo_TS` novo usa `camelCase`. O arquivo `src/types/embarque.ts`, hoje em `snake_case`, é **migrado para `camelCase`** como parte desta entrega (Requisito 2.3/2.4). Os tipos `Porto` e `Transportadora` já estão em `camelCase` e servem de referência de estilo.
2. **ID do contrato**: como não existe módulo de contratos no EIP, o campo "ID do contrato" do embarque (Requisito 5.2/5.3) é um **Combo_Referencia sobre os registros de `export` existentes** (`GET /bff/logistica/embarques/opcoes/contratos`, que lista `export.id` + `export.reference` do Tenant). O campo é **opcional** — um embarque pode existir sem exportação associada (ex.: embarque de amostra, embarque antes da DU-E). Quando preenchido, grava em `embarque.export_id` (coluna já existente na V9).
3. **Integrações regulatórias (Siscomex, MAPA, BACEN)**: permanecem **somente leitura**, confirmando o Requisito 22. Toda ação de tela que hoje sugere escrita ("Registrar no Siscomex", "Sincronizar com Siscomex") é substituída por **"Consultar status oficial"**, que dispara uma consulta `GET` ao `Gateway_Regulatorio` e exibe o resultado com a fonte e a data da consulta.
4. **Indicadores sem fonte real**: todo indicador sem fonte real no EIP hoje (AIS/rastreamento de navio, congestionamento externo, distância e emissões estimadas, SLA/NPS de atendimento, taxa de avaria, taxa de incidente, posição GPS, velocidade) é removido da tela ou devolvido como **Sem_Dados**, nunca como valor calculado ou inventado. Isso cobre os Requisitos 13.5, 17.3 e 22.12.
5. **Migrations**: todo esquema novo desta feature começa em **V49** e segue sequencialmente, sem alterar V1–V48.

## Overview

Esta feature desliga as três telas de Logística (Embarques, Portos & Terminais, Transportadoras) dos serviços mock do Frontend_EIP e as liga ao Backend_EIP real, estendendo o módulo `logistics` (hoje apenas leitura de portos/transportadoras/navios e um CRUD simplificado de embarques) para cobrir todos os campos, abas e cálculos que as telas já apresentam na UI.

O trabalho tem três frentes que convergem no mesmo `Contrato_DTO`:

- **Backend**: novas colunas/tabelas em `logistics` (V49+), um `Motor_Indicadores` determinístico compartilhado, e pontos de leitura em `customs`, `reference`, `integration` (Siscomex/MAPA/BACEN, somente leitura) e GCP (Storage/OCR/Vertex AI).
- **Frontend**: remoção dos três serviços mock (`EmbarqueMockService`, `PortosMockService`, `TransportadorasMockService`) e dos fallbacks de `LogisticsHttpService`, migração de `embarque.ts` para `camelCase`, e adoção de `Combo_Referencia`/`Campo_Mascarado`/`Campo_Data` já existentes no EIP.
- **Consistência**: um único caminho de cálculo para embarques ativos, status de tracking, score de risco e dias de atraso, reutilizado por `Servico_Embarques`, `Servico_Portos`, `Servico_Transportadoras`, dashboard principal e `Modulo_Customs`.

A entrega é feita **por tela** (Embarques primeiro, depois Portos, depois Transportadoras), mas o `Motor_Indicadores` e o contrato de status/vocabulário são compartilhados desde o início para evitar retrabalho.

## Architecture

```mermaid
graph TB
    subgraph Frontend_EIP
        EL[embarque-lista]
        EF[embarque-form / embarque-detalhes]
        PT[portos.component]
        TR[transportadoras.component]
    end

    subgraph Backend_EIP["Backend_EIP (módulo logistics)"]
        EBC[EmbarqueBffController]
        RBC[RegistrosBffController]
        MI[Motor_Indicadores]
        EmbSvc[EmbarqueApplicationService]
        PortoSvc[PortoApplicationService]
        TranspSvc[TransportadoraApplicationService]
    end

    subgraph Outros_Modulos["Outros módulos (portas api, somente leitura/escrita local)"]
        CUST[Modulo_Customs<br/>Inv/Pack/BL/DUE/RE/Cert]
        REF[Servico_Referencias]
        INTG[Gateway_Regulatorio<br/>Siscomex/MAPA/BACEN - GET]
        COMP[compliance.AuditEvent]
        GCP[Servico_Armazenamento + Servico_OCR + Servico_IA]
    end

    DB[(PostgreSQL<br/>RLS por organization_id)]

    EL --> EBC
    EF --> EBC
    PT --> RBC
    TR --> RBC

    EBC --> EmbSvc
    RBC --> PortoSvc
    RBC --> TranspSvc

    EmbSvc --> MI
    PortoSvc --> MI
    TranspSvc --> MI

    EmbSvc --> CUST
    EmbSvc --> INTG
    EmbSvc --> GCP
    EmbSvc --> COMP
    PortoSvc --> COMP
    TranspSvc --> COMP

    EmbSvc --> REF
    PortoSvc --> REF
    TranspSvc --> REF

    EmbSvc --> DB
    PortoSvc --> DB
    TranspSvc --> DB
    MI -.lê dados persistidos, nunca chama IA.-> DB
```

**Decisões de arquitetura:**

- `Motor_Indicadores` é um componente **puro e determinístico** (sem I/O, sem chamada a IA) dentro do módulo `logistics`, exposto a `Servico_Portos` e `Servico_Transportadoras` pela porta `api` do módulo (Requisito 25.1, 24.1, 24.2). Isso garante o mesmo cálculo de embarques ativos, status de tracking e score em qualquer tela.
- A dependência entre módulos segue o padrão de ArchUnit já aplicado em `customs`: `logistics` só acessa `customs`, `reference`, `integration`, `compliance` e GCP por suas portas `api`, nunca por classes internas (Requisito 27.4).
- `Servico_IA` nunca recebe dados brutos do banco: recebe apenas o resultado já calculado pelo `Motor_Indicadores`, serializado como texto de entrada (Requisito 9.5, 9.6, 24.3).

## Components and Interfaces

### Backend — módulo `logistics`

| Componente | Responsabilidade |
|---|---|
| `EmbarqueBffController` (estendido) | `/bff/logistica/embarques`: lista com filtros completos, resumo, CRUD de abas, transições, containers, documentos, IA, financeiro, auditoria, exportação. |
| `RegistrosBffController` (estendido) | `/bff/logistica/portos`, `/bff/logistica/transportadoras`, `/bff/logistica/navios`: agora com KPIs, detalhe por abas, cadastro (`POST`/`PUT`), simulações e exportação PDF. |
| `EmbarqueApplicationService` | Orquestra validações, cálculo via `Motor_Indicadores`, vínculo com `Modulo_Customs`, `Gateway_Regulatorio`, `Servico_Armazenamento/OCR/IA`, e grava `Historico_Alteracoes`/`AuditEvent`. |
| `PortoApplicationService` / `TransportadoraApplicationService` | CRUD de cadastro, KPIs, abas de detalhe, simulações com IA. |
| `MotorIndicadoresService` (novo, API pública do módulo) | Funções puras: `calcularDiasAtraso`, `derivarStatusTracking`, `calcularScoreRiscoEmbarque`, `calcularScoreLogisticoPorto`, `derivarCongestionamento`, `calcularScoreTransportadora`, `calcularSla`, `calcularCustoPorTonelada`, `contarEmbarquesAtivos`, `montarAlternativasRota`, `montarRankingTransportadoras`. Todas recebem apenas dados já carregados (sem side-effect) e usam os limites/fórmulas documentados na seção "Fórmulas do Contrato_DTO" abaixo. |
| `HistoricoAlteracoesRepository` | Append-only; grava em `logistics_historico_alteracao` e publica em `compliance.AuditEvent`. |
| `ContratoComboAdapter` | Implementa o combo de "ID do contrato" (decisão 2): lê `export` do Tenant e devolve `RefOption[]` com `value=export.id`, `nome=export.reference`. |

### Frontend — componentes afetados

| Componente | Mudança |
|---|---|
| `logistics-service.token.ts` | Remove a ramificação por `environment.realApis.logistics`; `LOGISTICS_SERVICE` sempre resolve para `LogisticsHttpService`. Token e interface mantidos para não afetar os outros consumidores (`certification-dialog`, `packing-list-detail-dialog`, `bl-form-dialog`). |
| `LogisticsHttpService` | Implementa 100% da interface sem fallback a mock: `updateEmbarque`, `deleteEmbarque`, `getRotas`, `getAIRouteSuggestion`, `getTimelineTracking`, `generateDocuments`, `getDashboard`, `getPortos`. |
| `embarque-lista.component.ts` | Remove blocos "Dashboard Metrics - Mock Data" e "Real-time Alerts - Mock Data"; passa a consumir `GET /bff/logistica/embarques` (lista + resumo) e os alertas do backend. |
| `embarque-form.component.ts` | Remove métodos "Mock:" (IA, Siscomex, upload, auditoria) e os nomes fictícios de auditoria; adiciona as abas Containers, Portos & Rota, Datas & Tracking, Documentação, IA & Automação, Financeiro, Auditoria sobre os serviços reais. |
| `portos.component.ts` / `transportadora-detail-dialog` | Troca `PortosMockService`/`TransportadorasMockService` por serviços HTTP novos (`PortosHttpService`, `TransportadorasHttpService`) que consomem `RegistrosBffController` estendido. |
| `src/types/embarque.ts` | Migrado para `camelCase` (ver seção Data Models). |
| `src/types/portos.ts`, `src/types/transportadoras.ts` | Mantidos (já em `camelCase`), estendidos com os campos novos de KPI/detalhe/simulação. |

### Reaproveitamento explícito do que já existe

- `ref-autocomplete` e `ReferenciasHttpService`: usados em todo `Combo_Referencia` de país, porto de referência, incoterm, modal, unidade, moeda (Requisito 19).
- `InputMaskDirective` e `br-document.validators.ts` (`isValidCpf`, `isValidCnpj`): usados em CNPJ e telefone de Transportadoras (Requisito 20), sem reimplementação.
- Datepicker Material já usado em outras telas: usado em todo `Campo_Data` (Requisito 21), sem componente novo.
- `LogisticsRegistrosHttpService`: continua sendo a fonte de navios e transportadoras para os `Combo_Referencia` dessas entidades em outras telas (Requisito 17.11), agora alimentado pelas tabelas estendidas em vez de dados vazios.
- Padrão de `docs/bill-of-lading-contract.md` (estrutura de seções, convenções de score, RLS V47/V48): replicado nos três contratos novos (`docs/embarques-contract.md`, `docs/portos-contract.md`, `docs/transportadoras-contract.md`).
- `*_ai_insight` (cache de IA por hash) do `Modulo_Customs`: replicado como `embarque_ai_insight`, `porto_ai_insight`, `transportadora_ai_insight`.
- `StoragePort`, `OcrExtractionUseCase`, `AnalyzeUseCase`: reaproveitados sem alteração de contrato; `logistics` apenas passa a chamá-los com `docKind` próprio.

## Data Models

### Migrations (Flyway, a partir de V49)

- **V49__logistics_embarque_fields.sql**: estende `embarque` com `export_id` (já existe), `shipment_number` único por org, `exporter_id`/`importer_id` (→ `customer`), `commodity_id` (→ cadastro de produtos), `quantity`, `unit`, `incoterm`, `vessel_imo` (lido, não persistido — vem de `navio`), `shipping_company`, `booking_number`, `bill_of_lading_id` (→ `bill_of_lading`), `freight_type`, `transshipment_port_id`, `route_description`, `ata`, `tracking_url`, `delay_risk_score`, `freight_cost`, `insurance_cost`, `port_charges`, `currency`, `due_id`, `re_id`, `invoice_id`, `packing_list_id`, `certificate_id`, `created_by`, `updated_by`. RLS já herdado da V9 (tabela existente, apenas `ALTER TABLE ADD COLUMN`).
- **V50__logistics_container_fields.sql**: estende `container` com `seal_number`, `gross_weight`, `net_weight`, `stuffing_date`, `organization_id` (já existe); adiciona `CONSTRAINT ux_container_embarque_numero UNIQUE (embarque_id, numero)`.
- **V51__logistics_historico_alteracao.sql**: tabela nova `logistics_historico_alteracao` (append-only) com `organization_id`, `entity_type` (`EMBARQUE`/`PORTO`/`TRANSPORTADORA`), `entity_id`, `user_id`, `action`, `changed_fields jsonb`, `created_at`. RLS `ENABLE`/`FORCE` + política + grants `eip_app`, no padrão V47/V48.
- **V52__logistics_porto_infra.sql**: estende `porto` com `porto_referencia_id`, `unlocode`, `city`, `latitude`, `longitude`, `type`, `operator`, `annual_capacity`, `operational_status`, `operating_hours`, `berths_count`, `max_draft`, `storage_capacity`, `silos_count`, `warehouses_count`, `container_yard_capacity`, `equipment jsonb`, `modals_served text[]`, `customs_services text[]`. `CONSTRAINT ux_porto_unlocode UNIQUE (organization_id, unlocode)`.
- **V53__logistics_transportadora_cadastro.sql**: estende `transportadora` com `legal_name`, `trade_name`, `cnpj`, `primary_modal`, `country`, `state`, `city`, `address`, `contact_name`, `phone`, `email`, `website`, `status`. `CONSTRAINT ux_transportadora_cnpj UNIQUE (organization_id, cnpj)`.
- **V54__logistics_ai_insight.sql**: tabelas `embarque_ai_insight`, `porto_ai_insight`, `transportadora_ai_insight` (mesma forma de `bill_of_lading_ai_insight`: `*_id PRIMARY KEY`, `organization_id`, `payload jsonb`, `input_hash`, `model`, `generated_at`), RLS + grants.
- **V55__logistics_regulatory_cache.sql**: tabela `embarque_regulatory_status` (cache de 5 minutos do Requisito 22.8): `embarque_id`, `organization_id`, `kind` (`DUE`/`LPCO`/`PTAX`), `payload jsonb`, `source`, `queried_at`. RLS + grants.
- **V56__logistics_dev_seed.sql** (`spring.config.activate.on-profile: local`, igual ao padrão do `application.yml`): dados de exemplo adicionais para as abas novas, nunca aplicada em `cloud`.

Todas seguem o padrão de V47/V48: `ALTER TABLE ... ENABLE/FORCE ROW LEVEL SECURITY`, `CREATE POLICY ..._isolation ON ... USING (organization_id = NULLIF(current_setting('app.current_organization', true), '')::uuid) WITH CHECK (...)`, e bloco `DO $$ ... GRANT ... TO eip_app ... END $$` condicionado à existência do papel.

### DTOs (Backend, `camelCase`) ↔ Tipo_TS (Frontend, `camelCase`)

```mermaid
classDiagram
    class EmbarqueDTO {
      +String id
      +String shipmentNumber
      +String contractId
      +String exporterId
      +String exporterName
      +String importerId
      +String importerName
      +String commodityId
      +String commodity
      +BigDecimal quantity
      +String unit
      +String incoterm
      +String transportMode
      +String vesselId
      +String vesselName
      +String vesselImo
      +String shippingCompanyId
      +String shippingCompany
      +String bookingNumber
      +String billOfLadingId
      +String freightType
      +List~ContainerDTO~ containers
      +Integer containerCount
      +String portOriginId
      +String portOriginName
      +String portDestinationId
      +String portDestinationName
      +String transshipmentPortId
      +String routeDescription
      +LocalDate etd
      +LocalDate eta
      +LocalDate ata
      +Integer delayDays
      +String trackingUrl
      +String shipmentStatus
      +String trackingStatus
      +Integer delayRiskScore
      +DocumentacaoDTO documentacao
      +FinanceiroDTO financeiro
      +AuditoriaDTO auditoria
      +Long version
    }
    class ContainerDTO {
      +String id
      +String containerNumber
      +String containerType
      +String sealNumber
      +BigDecimal tareWeight
      +BigDecimal grossWeight
      +BigDecimal netWeight
      +LocalDate stuffingDate
    }
    class EmbarqueResumoDTO {
      +int total
      +Map~String,Integer~ porStatusEmbarque
      +Map~String,Integer~ porStatusTracking
      +int embarquesAtivos
      +Map~String,BigDecimal~ somaQuantidadePorUnidade
    }
    EmbarqueDTO "1" --> "*" ContainerDTO
```

Regra de nomeação (decisão 1): **todo campo do DTO Java usa exatamente o mesmo nome do campo TypeScript correspondente**, incluindo grafia e caixa (`shipmentNumber`, não `shipment_number`). O arquivo `src/types/embarque.ts` é reescrito nesta feature:

```ts
// src/types/embarque.ts (novo, camelCase — substitui a versão snake_case)
export interface Embarque {
  id: string;
  shipmentNumber: string;
  contractId?: string;          // decisão 2: export.id, opcional
  exporterId: string;
  exporterName: string;
  importerId: string;
  importerName: string;
  commodityId: string;
  commodity: string;
  quantity: number;
  unit: 'MT' | 'KG' | 'TON';
  incoterm?: string;
  transportMode?: 'MARITIMO' | 'RODOVIARIO' | 'FERROVIARIO';
  vesselId?: string;
  vesselName?: string;
  vesselImo?: string;           // somente leitura, vem do cadastro de navio
  shippingCompanyId?: string;
  shippingCompany?: string;
  bookingNumber?: string;
  billOfLadingId?: string;
  freightType?: 'FCL' | 'LCL' | 'BULK';
  containers: Container[];
  containerCount: number;
  portOriginId: string;
  portOriginName: string;
  portDestinationId: string;
  portDestinationName: string;
  transshipmentPortId?: string;
  routeDescription?: string;
  etd?: string;                 // ISO aaaa-MM-dd
  eta?: string;
  ata?: string;
  delayDays: number;            // somente leitura
  trackingUrl?: string;
  shipmentStatus: 'PLANEJADO' | 'EM_TRANSITO' | 'ENTREGUE' | 'CANCELADO';
  trackingStatus: 'On Time' | 'Risk' | 'Delayed'; // somente leitura
  delayRiskScore?: number;      // somente leitura
  documentacao?: EmbarqueDocumentacao;
  iaAutomacao?: EmbarqueIaAutomacao;
  financeiro?: EmbarqueFinanceiro;
  auditoria?: EmbarqueAuditoria;
  version: number;
}

export interface Container {
  id?: string;
  containerNumber: string;
  containerType: '20GP' | '40HC' | '40HQ' | 'BULK';
  sealNumber?: string;
  tareWeight?: number;
  grossWeight?: number;
  netWeight?: number;
  stuffingDate?: string;
}

export interface EmbarqueResumo {
  total: number;
  porStatusEmbarque: Record<string, number>;
  porStatusTracking: Record<string, number>;
  embarquesAtivos: number;
  somaQuantidadePorUnidade: Record<string, number>;
}
```

O vocabulário único de status (Requisito 7.12) vive em um só lugar: `docs/embarques-contract.md` define os 4 valores de `shipmentStatus` e os 3 de `trackingStatus`; DTO, `Tipo_TS`, filtros e rótulos de tela referenciam esse vocabulário, sem lista paralela.

### Fórmulas do Contrato_DTO (resumo; o texto completo vai para `docs/*-contract.md`)

- **`delayDays`**: `ata != null ? max(0, diasEntre(eta, ata)) : (eta < hoje ? diasEntre(eta, hoje) : 0)`.
- **`trackingStatus`**: `delayDays > 0 → 'Delayed'`; `delayDays == 0 && delayRiskScore >= LIMITE_RISCO (60) → 'Risk'`; caso contrário `'On Time'`.
- **`delayRiskScore`** (0–100): combinação ponderada de `delayDays` normalizado, folga `eta - hoje`, completude de documentos obrigatórios e taxa histórica de atraso de transportadora/porto no Tenant — pesos e fórmula exata documentados no contrato.
- **Amostra mínima** para ETA predito/economia/melhor transportadora: `MIN_AMOSTRA_ROTA = 5` embarques entregues na mesma rota.
- **Score logístico de porto / transportadora** (0–100): média ponderada de indicadores reais (tempo médio de espera/ocupação/taxa de atraso para porto; SLA/pontualidade/custo por tonelada para transportadora), `Sem_Dados` quando não há embarques históricos.
- **Congestionamento**: `ocupacao = embarquesAtivos / capacidade`; `LOW < 0.5`, `MEDIUM [0.5, 0.75)`, `HIGH [0.75, 0.9)`, `CRITICAL >= 0.9`.

## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system-essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

**Reflexão de redundância**: as propriedades de "ida e volta" de máscara (20.8) e idempotência (20.9) são mantidas separadas porque validam comportamentos diferentes (inversão vs. estabilidade sob repetição) mesmo operando sobre a mesma função. As propriedades 7.7 e 7.8 (dias de atraso e status de tracking) foram mantidas separadas por testarem funções distintas, mas a Propriedade 8 abaixo as combina com a consistência entre telas do Requisito 25.2, evitando duplicar a verificação de `delayDays`/`trackingStatus` em três lugares. As propriedades de consistência de portos (12.3) e de transportadoras (16.6) foram generalizadas em uma única Propriedade 12 parametrizada pela entidade, pois ambas testam a mesma forma de invariante (contagem por um caminho == contagem pelo caminho canônico).

### Property 1: Ida e volta de serialização de DTO

*For any* instância válida de `EmbarqueDTO`, `ContainerDTO`, `PortoDTO` ou `TransportadoraDTO`, serializar para JSON e desserializar de volta produz um objeto igual ao original campo a campo.

**Validates: Requirements 2.8**

### Property 2: Invariante de soma do resumo de embarques

*For any* conjunto de embarques do Tenant e qualquer combinação válida de filtros, a soma das quantidades por `shipmentStatus` no resumo é igual ao `total` do resumo, e a soma das quantidades por `trackingStatus` também é igual ao `total`.

**Validates: Requirements 3.5, 3.6**

### Property 3: Escape de prefixos perigosos no CSV

*For any* valor de célula que comece com `=`, `+`, `-` ou `@`, o CSV gerado pela exportação da lista de embarques escapa o prefixo antes de gravá-lo, e nenhum valor de célula sem esses prefixos é alterado.

**Validates: Requirements 4.2**

### Property 4: Validação ISO 6346 de número de container

*For any* string candidata a número de container, o validador aceita a string se e somente se ela tem 4 letras, 7 dígitos e o dígito verificador calculado pelo algoritmo ISO 6346 coincide com o informado.

**Validates: Requirements 6.4**

### Property 5: Consistência de pesos do container

*For any* container com peso tara, peso bruto e peso líquido informados, a validação aceita o container se e somente se peso bruto é igual à soma de peso tara e peso líquido (dentro da tolerância documentada no contrato).

**Validates: Requirements 6.6**

### Property 6: Ida e volta de containers do embarque

*For any* embarque com uma lista de containers, adicionar um novo container e depois removê-lo pelo seu identificador restaura a lista de containers e o `containerCount` ao estado anterior à adição.

**Validates: Requirements 6.9**

### Property 7: Transições de status do embarque

*For any* par de valores de `shipmentStatus` (atual, destino) dentre `PLANEJADO`, `EM_TRANSITO`, `ENTREGUE`, `CANCELADO`, a transição é aceita se e somente se o par está entre as transições permitidas (`PLANEJADO→EM_TRANSITO`, `EM_TRANSITO→ENTREGUE`, `PLANEJADO→CANCELADO`, `EM_TRANSITO→CANCELADO`); qualquer outro par é rejeitado com HTTP 422.

**Validates: Requirements 7.11**

### Property 8: Cálculo e consistência de dias de atraso e status de tracking

*For any* combinação válida de `etd`, `eta`, `ata` (opcional) e data atual, o `delayDays` calculado segue exatamente a fórmula do Contrato_DTO (diferença ATA−ETA quando ATA existe; diferença hoje−ETA quando ATA não existe e ETA já passou; zero nos demais casos), o `trackingStatus` derivado desse `delayDays` e do `delayRiskScore` segue exatamente as três faixas do contrato, e os mesmos valores de `delayDays`, `trackingStatus`, `shipmentNumber`, `ata` são devolvidos por `Servico_Embarques`, pelo detalhe de porto e pelo detalhe de transportadora para o mesmo embarque.

**Validates: Requirements 7.7, 7.8, 25.2**

### Property 9: Soma do custo logístico total

*For any* valores não negativos de custo de frete, seguro e taxas portuárias, o custo logístico total devolvido é exatamente a soma dos três valores.

**Validates: Requirements 10.3**

### Property 10: Classificação de congestionamento por faixas

*For any* valor de ocupação (embarques ativos / capacidade) entre 0 e qualquer valor positivo, o nível de congestionamento devolvido é `LOW` para ocupação menor que 0,5, `MEDIUM` entre 0,5 (incluído) e 0,75, `HIGH` entre 0,75 (incluído) e 0,9, e `CRITICAL` para 0,9 ou mais, incluindo os valores exatamente nos limites das faixas.

**Validates: Requirements 12.5**

### Property 11: Idempotência de "Gerar Documentos"

*For any* embarque com dados suficientes para gerar ao menos um documento, acionar "Gerar Documentos" duas vezes seguidas produz o mesmo conjunto de identificadores de documentos vinculados ao embarque que acionar uma única vez — a segunda chamada não cria documentos adicionais.

**Validates: Requirements 8.8**

### Property 12: Consistência de contagem entre telas (embarques ativos e entregues)

*For any* conjunto de embarques do Tenant e qualquer porto ou transportadora referenciado por eles, a contagem de `Embarque_Ativo` devolvida pelo KPI de Tela_Portos para esse porto é igual à contagem de embarques ativos obtida filtrando a lista de `Servico_Embarques` por esse porto; e a contagem de embarques entregues usada no KPI de SLA de Tela_Transportadoras para uma transportadora é igual à contagem de embarques com `shipmentStatus = ENTREGUE` que `Servico_Embarques` devolve para essa transportadora.

**Validates: Requirements 12.3, 16.6**

### Property 13: Descarte de alucinação numérica no texto de IA

*For any* texto de resumo devolvido pelo `Servico_IA` e qualquer conjunto de números, datas ou códigos presentes nos dados de entrada enviados ao modelo, todo trecho do texto que contém um número, data ou código ausente do conjunto de entrada é descartado antes de a resposta chegar à tela; nenhum trecho cujo número/data/código está presente na entrada é descartado.

**Validates: Requirements 9.7, 24.6**

### Property 14: Ida e volta e idempotência de máscara de documento/telefone

*For any* string de dígitos no tamanho válido de CPF, CNPJ ou telefone, remover a máscara do resultado de aplicar a máscara produz a string de dígitos original; e aplicar a máscara sobre seu próprio resultado produz o mesmo valor mascarado (idempotência).

**Validates: Requirements 20.8, 20.9**

### Property 15: Ida e volta de formatação de data

*For any* data de calendário válida dentro do intervalo aceito pelas telas, formatar a data para `dd/MM/aaaa` e interpretar esse texto de volta produz a data original, sem deslocamento de fuso horário.

**Validates: Requirements 21.6**

### Property 16: Determinismo do Motor_Indicadores

*For any* conjunto de dados de entrada (embarques, portos, transportadoras persistidos) aplicado duas vezes ao mesmo cálculo do `Motor_Indicadores` (score, alerta, risco, congestionamento, KPI ou ranking), as duas execuções produzem exatamente a mesma saída.

**Validates: Requirements 24.1, 24.2**

### Property 17: Busca normalizada em Combo_Referencia

*For any* termo de busca digitado em um `Combo_Referencia`, variando caixa e acentuação, o conjunto de opções filtradas é igual ao conjunto obtido buscando pela forma normalizada (minúscula, sem acentos) do mesmo termo contra o nome ou código normalizado de cada opção.

**Validates: Requirements 19.3**

## Error Handling

- **Validação de entrada (HTTP 422)**: todo endpoint de escrita usa `@Valid` + um `ExceptionHandler` único do módulo `logistics` (no padrão de `DueException`/`BlException` do `Modulo_Customs`), devolvendo o envelope `{code, message, correlationId, errors:[{field, message}]}`. Cobre: quantidade ≤ 0 (5.10), ETA < ETD / ATA < ETD (7.5/7.6), URL de tracking inválida (7.10), container fora do padrão ISO 6346 ou duplicado ou peso inconsistente (6.4–6.6), custo negativo (10.4), latitude/longitude fora de faixa (14.5), data início > data fim (3.4), data prevista/desejada no passado (15.3).
- **Conflito (HTTP 409)**: número de embarque duplicado (5.9), UN/LOCODE duplicado (14.4), CNPJ duplicado (17.7), `version` divergente em edição concorrente (2.10) — todos resolvidos recarregando o registro atual e pedindo nova tentativa ao usuário.
- **Autorização (HTTP 403) e isolamento (HTTP 404)**: `@PreAuthorize("@rbac.can(tela, ação)")` em cada endpoint (26.1); qualquer identificador de outro Tenant resolve para 404 por efeito da RLS mais uma checagem explícita na camada de aplicação (26.4), nunca por filtro só no frontend.
- **Falha de integrações externas (Siscomex/MAPA/BACEN)**: nunca propaga exceção para a tela. `Gateway_Regulatorio` devolve um código de erro estável; `Servico_Embarques` preserva o último status registrado com a sua data e exibe o rótulo de fonte (22.6, 22.7, 22.9). Cotação PTAX indisponível devolve `Sem_Dados` no valor convertido, mantendo o valor na moeda original (10.6).
- **Falha de IA/OCR**: se `Servico_IA` está indisponível ou a franquia está esgotada, a tela mantém score, alertas e indicadores calculados pelo `Motor_Indicadores` e mostra a mensagem correspondente, sem bloquear a tela (9.8, 9.9, 23.9). Trechos de IA com dado não rastreável na entrada são removidos antes de chegar à tela (9.7, 24.6), com o descarte registrado para auditoria.
- **Arquivos**: arquivo maior que 15 MB ou tipo fora de PDF/PNG/JPEG é rejeitado com 422 e a causa (23.3); falha do Servico_OCR mantém o arquivo gravado e informa que a extração não ocorreu (23.9).
- **Erros do Frontend_EIP**: todo erro HTTP é mapeado para mensagem em pt-BR com `correlationId` visível, sem preencher a tela com dado fictício (1.5); lista vazia mostra o estado vazio da tela, nunca mock (1.6).

## Testing Strategy

**Abordagem dupla**: testes de unidade/exemplo para casos concretos, bordas e integração; testes de propriedade para as 17 propriedades acima. Property-based testing é aplicável porque o `Motor_Indicadores`, os validadores de container/máscara/data e as funções de resumo/CSV são funções puras com comportamento variável por entrada — o cenário descrito na seção "When PBT Is Appropriate" do processo deste workflow.

**Casos fora de PBT** (exemplo/integração, conforme Requisito 27):
- Remoção de valores fixos de simulação (`"Porto de Santos (BRSSZ)"`, `"Transportadora Mock"`): teste de integração com dois conjuntos de dados de origem/destino diferentes, garantindo respostas diferentes e ausência da string fixa.
- Verificação estática de mocks (`Math.random`, `console.log("Mock`, `import *MockService`) nos arquivos das três telas: smoke test de build/lint, não PBT.
- RBAC por tela/ação (403) e isolamento de Tenant (404): testes de integração parametrizados sobre a matriz finita de telas × ações × perfis, mais um teste de propriedade de isolamento (Propriedade de RLS) com dois Tenants gerados aleatoriamente e Postgres real, cobrindo o Requisito 27.3.
- Limite de 5 minutos de cache de consulta regulatória: teste de unidade com relógio controlado (duas chamadas dentro da janela reaproveitam o resultado; uma chamada após a janela dispara nova consulta).

**Biblioteca de PBT**: `jqwik` para o backend Java (já alinhado ao uso de JUnit 5 do projeto) e `fast-check` para o frontend Angular/TypeScript. Nenhuma implementação própria de gerador aleatório.

**Configuração de cada teste de propriedade**:
- Mínimo de 100 iterações por propriedade.
- Tag no teste referenciando a propriedade do design, formato: `// Feature: logistica-embarques-portos-transportadoras-producao, Property {numero}: {texto da propriedade}`.
- Cada propriedade do design tem exatamente um teste de propriedade correspondente.

**Testes de unidade** (exemplos e bordas, complementares às propriedades):
- `Motor_Indicadores`: um caso por fórmula do Contrato_DTO, incluindo amostra insuficiente (`MIN_AMOSTRA_ROTA`) e divisão por zero em custo por tonelada (27.1).
- Geração automática de `shipmentNumber` no formato `EMB-AAAA-NNNNN` quando o campo vem vazio.
- Vínculo de documentos por `embarque_id`/`export_id` conforme o tipo de documento (8.3).
- Estados vazios das três telas e da aba Auditoria sem histórico (1.6, 11.5).

**Testes de integração**:
- RLS com PostgreSQL real, dois Tenants, nas tabelas novas V49–V55 (27.3).
- Geração de documentos reais via `InvService`/`PackService`/`BlService`/`DueService` em ambiente de teste, validando a idempotência fim a fim (complementa a Propriedade 11, que roda com mocks desses serviços).
- Consulta a Siscomex/MAPA/BACEN com stub HTTP, cobrindo indisponibilidade e credencial não configurada (22.6, 22.7).

**Testes de componente (Frontend_EIP)**:
- Formulários das três telas cobrindo `Campo_Mascarado`, `Campo_Data`, `Combo_Referencia` e estados de erro/vazio (27.5), usando os componentes já existentes (`InputMaskDirective`, datepicker Material, `ref-autocomplete`) sem reimplementação.

**Testes de arquitetura**: regra ArchUnit mantendo `logistics` restrito às portas `api` de `customs`, `reference`, `integration`, `compliance` (27.4), no mesmo padrão já aplicado a `customs`.
