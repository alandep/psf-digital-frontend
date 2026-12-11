
# Design Document — Compliance & Dashboards: Regulamentações, Due Diligence, Sanções e Dashboards (produção)

## Decisões adotadas sem pausa para revisão

O usuário pediu design e tasks em sequência, sem nova aprovação intermediária. As decisões abaixo valem como parte do contrato desta feature.

1. **Convenção de nomes**: DTO Java e Tipo_TS usam os mesmos nomes em `camelCase`, no padrão das specs anteriores. `src/types/regulamentacoes.ts`, `due-diligence.ts`, `sancoes.ts` são reescritos; `src/types/dashboards.ts` (novo) substitui os tipos hoje embutidos em `dashboardBuilderMockService.ts`.
2. **Migrations**: começam em **V78**, sem editar V1–V77. Nenhuma migration de produção contém dados de exemplo; o catálogo de órgãos reguladores (V61) e os catálogos fechados por `CHECK` já existentes não mudam de critério.
3. **Relógio injetado**: `Motor_Regulatorio`, `Motor_Screening`, `Motor_Correspondencia` e o cálculo de métricas de dashboard recebem a `Data_Consulta` como parâmetro (`LocalDate`/`OffsetDateTime`), obtida de um `Clock` injetado na borda da requisição, igual ao padrão de `MotorCompliance`.
4. **Arquitetura**: módulo `compliance` ganha dois pacotes de domínio novos — `compliance.domain.regulamentacao` (Motor_Regulatorio, Motor_Impacto) e `compliance.domain.sancoes` (Motor_Correspondencia) — e estende `compliance.domain.motor`/`ScreeningService` existentes para o Motor_Screening. O módulo `bi` ganha o Catalogo_Metricas e o endpoint de dados de widget. Nenhuma tabela é lida fora das portas `api` dos módulos `customs`, `export`, `finance`, `logistics`, `reference`, `integration` e `document`.
5. **Finance e frete no Catalogo_Metricas (verificação de código)**: `finance.application.PagamentoService.resumo` já calcula `totalReceber` e `totalPagar` reais a partir de `Pagamento` com `organization_id` e RLS (`PagamentoRepositoryPort.listarPorTipoEStatus`). Logo, Contas a Receber e Pagamentos Pendentes **entram no catálogo com fonte real**, por uma porta nova `FinanceIndicadoresPort` em `finance.api`. A métrica de frete logístico já existe em `MotorIndicadoresService.calcularCustoPorTonelada` (frete por tonelada, a partir de `embarque.freight_cost`/`freight_type`/quantidade, usado hoje só em Transportadoras) — ela alimenta a métrica Logística → Frete. Câmbio USD/BRL usa `PtaxLookupApi` (BACEN), que já é somente leitura; sem cotação do dia, Sem_Dados. Nenhuma dessas quatro métricas é inventada: todas citam a fonte real encontrada no código.
6. **IA**: só resume texto a partir de indicadores já calculados pelas Funcoes_Canonicas, nunca decide score, risco, status ou match, seguindo a mesma guarda (`*AiGuard`) das specs anteriores.
7. **Integrações regulatórias**: somente leitura (`DueLookupApi`, `LpcoLookupApi`, `PtaxLookupApi`); a leitura de Fonte_Oficial_Configurada de sanções usa `java.net.http.HttpClient` com `GET`, validação de HTTPS e bloqueio de IP privado/loopback, no mesmo padrão de robustez do `SiscomexClient`/`BacenClient`.

## Overview

A feature liga cinco telas do EIP ao backend real: **Regulamentações**, **Due Diligence**, **Sanções**, **Criar Dashboard Personalizado** e **Meus Dashboards**. Hoje rodam sobre mocks ou valores fixos no template; a entrega estende o módulo `compliance` com dois motores determinísticos novos (Motor_Regulatorio e Motor_Correspondencia), evolui o `Motor_Screening` sobre a tabela `screening` existente, e estende o módulo `bi` com um Catalogo_Metricas fechado que substitui os valores fixos do construtor de dashboards.

Quatro ideias organizam o design:

1. **Três motores puros e determinísticos, mais um existente.** `Motor_Compliance` (já existe) não muda de forma. `Motor_Regulatorio` (novo, em `compliance.domain.regulamentacao`) calcula KPIs, status efetivo de regulamentação, Motor_Impacto e a Matriz_Pais_Produto. `Motor_Correspondencia` (novo, em `compliance.domain.sancoes`) calcula similaridade e matches de sanções. `Motor_Screening` (evolução do `ScreeningService` existente) calcula status efetivo, risco e SLA, chamando o Motor_Correspondencia quando o tipo é `SANCOES`. Nenhum motor faz I/O, nem chama IA, nem lê o relógio do sistema.
2. **Catalogo_Metricas fechado.** `bi.application.MetricaCatalogService` (novo) expõe o catálogo em `GET /bff/bi/metricas` e resolve cada métrica para a Função_Canonica de origem (`DashboardAnalyticsService`, `MotorIndicadoresService`, `RentabilidadeService`, `FinanceIndicadoresPort`, `PtaxLookupApi`, `ComplianceAlertCountPort`). Nenhuma consulta aceita SQL do cliente: o código da métrica é a única entrada que varia.
3. **Um cadastro por entidade nova.** Regulamentação, Lista_Sancoes/Entrada_Lista/Verificacao_Sancao e as extensões de Screening e de Dashboard/Widget são tabelas e colunas novas; nada em V1–V77 é editado.
4. **Consistência por portas públicas.** Os números novos (regulamentações ativas, não conformidades, screenings sinalizados, matches de sanções) são expostos por portas `api` de `compliance` e `bi`, reaproveitando `ComplianceAlertCountPort`, `ExportacaoBloqueadaPort`, `LicencaIndicadoresPort`, `CertificadosVigentesPort` e `DashboardAnalyticsService` sem duplicar regra.

## Architecture

```mermaid
graph TB
    subgraph Frontend_EIP
        RG[regulamentacoes.component]
        DD[due-diligence.component]
        SC[sancoes.component]
        DC[dashboards-criar.component]
        DM[meus-dashboards.component]
    end

    subgraph compliance["Backend_EIP — módulo compliance"]
        RBC[RegulamentacoesBffController]
        SBC[ScreeningBffController evoluído]
        SNC[SancoesBffController]
        MR[Motor_Regulatorio<br/>puro, sem I/O, sem IA]
        MS[Motor_Screening<br/>evolução do ScreeningService]
        MC2[Motor_Correspondencia<br/>puro, sem I/O, sem IA]
        MOC[MotorCompliance existente]
        TAI[ComplianceAiService existente]
        PORTS2[api: RegulamentacaoIndicadoresPort<br/>SancoesIndicadoresPort<br/>ScreeningSinalizadoPort]
    end

    subgraph bi["Backend_EIP — módulo bi"]
        DBC[DashboardBffController evoluído]
        MBC[MetricasBffController]
        CAT[MetricaCatalogService]
        WID[WidgetDataService]
    end

    subgraph outros["Outros módulos (somente portas api)"]
        CUST2[customs.api — CertificadosVigentesPort]
        EXP2[export.api — ExportacaoLeituraPort, DashboardAnalyticsUseCase]
        FIN[finance.api — FinanceIndicadoresPort novo]
        LOG2[logistics.api — MotorIndicadoresService]
        REF2[reference.api — OrgaoReguladorPort, países, produtos, NCM]
        INTG2[integration.api — PtaxLookupApi]
        COMP2[compliance.api — ExportacaoBloqueadaPort, LicencaIndicadoresPort, ComplianceAlertCountPort]
        GCP2[StoragePort + OcrExtractionUseCase + AnalyzeUseCase]
    end

    DASH2[Dashboard principal]
    DB2[(PostgreSQL com RLS)]

    RG --> RBC --> MR
    DD --> SBC --> MS
    SC --> SNC --> MC2
    MS --> MC2
    DC --> MBC
    DC --> DBC
    DM --> DBC
    MBC --> CAT --> WID
    DBC --> WID
    WID --> EXP2
    WID --> LOG2
    WID --> FIN
    WID --> INTG2
    WID --> COMP2
    MR --> CUST2
    MR --> COMP2
    MR --> MOC
    RBC --> TAI
    SNC --> TAI
    PORTS2 --> MR
    PORTS2 --> MC2
    DASH2 --> PORTS2
    DASH2 --> COMP2
    RBC --> DB2
    SBC --> DB2
    SNC --> DB2
    DBC --> DB2
    MR -.não chama IA.-> DB2
    MC2 -.não chama IA.-> DB2
    MS -.não chama IA.-> DB2
```

**Decisões de arquitetura**

- `Motor_Regulatorio` e `Motor_Correspondencia` são classes de funções puras expostas ao resto do sistema por portas de `compliance.api` (`RegulamentacaoIndicadoresPort`, `SancoesIndicadoresPort`), no mesmo padrão de `ExportacaoBloqueadaPort`/`LicencaIndicadoresPort`. `ComplianceAlertCountPort` **não muda de contrato** (Requisito 8.8): o novo `ScreeningSinalizadoPort` (ou extensão equivalente dentro do mesmo port) expõe a contagem adicional de `SINALIZADO` sem alterar a definição existente de alerta.
- `compliance` só acessa `customs`, `export`, `reference`, `integration` e `document` pelas portas `api`, regra ArchUnit já existente (`complianceUsesOtherModulesOnlyThroughApiPorts`); esta feature adiciona `finance` à lista de módulos guardados por essa mesma regra, porque o Catalogo_Metricas de `bi` e o Motor_Impacto passam a depender de `finance.api` e `export.api`.
- `bi` ganha sua própria regra ArchUnit (`biUsesOtherModulesOnlyThroughApiPorts`), análoga à de `logistics`/`compliance`, restringindo o acesso a `export`, `logistics`, `finance`, `integration` e `compliance` às portas `api`.
- `ComplianceAiService` (já existe) atende Regulamentações (resumo de impacto) e Sanções (resumo de matches); nenhuma classe nova de IA é criada — apenas um novo `ComplianceInsightKind` (`REGULAMENTACAO`, `SANCAO`, `DASHBOARD`) no enum existente.
- **Caminhos que mudam de forma**: `GET /bff/compliance/screening` hoje devolve lista simples; passa a aceitar filtros, abas e paginação (Requisito 6), mantendo o endpoint mas adicionando parâmetros opcionais, sem quebrar o `ComplianceAlertCountPort`. `GET /bff/bi/dashboards` e `POST` evoluem para aceitar número de colunas, Widgets com `metricCode`/parâmetros e indicador de compartilhamento (Requisito 16), sobre a tabela V14 existente estendida por `ALTER TABLE`.

## Components and Interfaces

### Backend — módulo `compliance`

| Componente | Responsabilidade |
|---|---|
| `RegulamentacoesBffController` (novo) | `/bff/compliance/regulamentacoes`: KPIs, cadastro, lista/filtro/detalhe, Analisar Impacto, Matriz_Pais_Produto, histórico, anexos, IA, PDF, opções. |
| `ScreeningBffController` (estendido) | `/bff/compliance/screening`: lista com filtros/abas/paginação, KPIs, Nova Screening, Resolução, CSV. Vocabulário migrado para português (Requisito 8.9/8.10). |
| `SancoesBffController` (novo) | `/bff/compliance/sancoes`: listas, importação, Nova Verificação, Re-verificar, KPIs, filtros, detalhe, decisão do analista, CSV/PDF. |
| `RegulamentacaoApplicationService` | Cadastro com `version`, Historico_Alteracoes, anexos (Servico_Armazenamento + OCR), geração de PDF. |
| `MotorRegulatorio` (novo, puro, `compliance.domain.regulamentacao`) | `calcularStatusEfetivo`, `calcularKpis`, `calcularMotorImpacto`, `calcularMatrizPaisProduto`, `calcularScoreRisco` — todas funções puras com `Data_Consulta` injetada. |
| `AnaliseImpactoService` | Carrega exportações não concluídas, embarques ativos, licenças e certificados do Tenant; chama `MotorRegulatorio.calcularMotorImpacto`; não calcula nada por conta própria. |
| `ScreeningApplicationService` (evolução de `ScreeningService`) | Nova Screening, atribuição de analista, Prazo_SLA, Resolução com justificativa e concorrência otimista. |
| `MotorScreening` (evolução; mesmo pacote `compliance.domain.motor`) | `calcularStatusEfetivo`, `calcularRisco`, `calcularSla`, `calcularKpis` — chama `MotorCorrespondencia.verificar` quando `tipoScreening = SANCOES`. |
| `SancoesApplicationService` | Cadastro/importação de Lista_Sancoes, leitura de Fonte_Oficial_Configurada (GET), Nova Verificação/Re-verificação, decisão do analista. |
| `MotorCorrespondencia` (novo, puro, `compliance.domain.sancoes`) | `normalizar`, `similaridade`, `verificar` (produz `Verificacao_Sancao[]`), determinístico e simétrico. |
| `ImportadorSancoes` / `PrinterSancoes` (novos) | Parser e pretty-printer do CSV de lista de sanções, round-trip. |
| `RegulamentacaoIndicadoresPort`, `SancoesIndicadoresPort` (novas, `compliance.api`) | Consumidas pelo `bi` e pelo dashboard principal. |
| `ComplianceAiService` (existente, estendido) | Novo `ComplianceInsightKind.REGULAMENTACAO`/`SANCAO`; mesma guarda anti-alucinação. |

### Backend — módulo `bi`

| Componente | Responsabilidade |
|---|---|
| `MetricasBffController` (novo) | `GET /bff/bi/metricas`: Catalogo_Metricas (código, grupo, rótulo, unidade, tipos de Widget compatíveis, parâmetros). |
| `DashboardBffController` (estendido) | `/bff/bi/dashboards`: CRUD com layout versionado, Widgets com `metricCode`, compartilhamento; `GET /{id}/widgets/{widgetId}/dados` para os dados de um Widget. |
| `MetricaCatalogService` (novo) | Fonte única do catálogo fechado; mapeia `metricCode` → Função_Canonica, valida parâmetros antes de delegar. |
| `WidgetDataService` (novo) | Resolve um `metricCode` e parâmetros para o valor devolvido pela Função_Canonica correspondente, com RLS do Tenant e sem SQL dinâmico. |
| `DashboardCsvWriter` (novo) | Reaproveita o escritor de CSV comum (igual a `EmbarqueCsv`/`ContainerCsv`) para a exportação de Meus Dashboards. |

### Portas `api` novas de outros módulos

| Porta | Módulo | Uso |
|---|---|---|
| `FinanceIndicadoresPort` (nova) | `finance.api` | Expõe `PagamentoService.resumo` (Contas a Receber / Pagamentos Pendentes) ao Catalogo_Metricas, sem o `bi` consultar `Pagamento` diretamente. |
| `CertificadosVigentesPort`, `ExportacaoLeituraPort`, `OrgaoReguladorPort`, `ExportacaoBloqueadaPort`, `LicencaIndicadoresPort`, `ComplianceAlertCountPort` | já existem | Reaproveitadas sem alteração de contrato pelo Motor_Impacto, pela Matriz_Pais_Produto e pelo Catalogo_Metricas. |
| `PtaxLookupApi` | já existe | Métrica Câmbio USD/BRL; `Sem_Dados` quando o BACEN não publicou cotação. |
| `DashboardAnalyticsUseCase`, `MotorIndicadoresService` | já existem | Métricas de Exportações/Financeiro (export) e Logística (frete, prazo, embarques). |

### Frontend — componentes afetados

| Componente | Mudança |
|---|---|
| `regulamentacoes.component.ts` + `regulamentacao-detail-dialog` | Troca `RegulamentacoesMockService` por `RegulamentacoesHttpService`. Novo diálogo de cadastro (campos do Requisito 2) com `Combo_Referencia` para país/órgão/produtos/NCM. |
| `due-diligence.component.ts` + `nova-screening-dialog` + `resolucao-dialog` | Troca `DueDiligenceMockService` por `DueDiligenceHttpService`. Vocabulário migrado para português; CSV baixado do servidor. |
| `sancoes.component.ts` | Troca `SancoesMockService` por `SancoesHttpService`. "Nova Verificação", "Re-verificar" e "Ver detalhes" chamam o backend real; CSV/PDF do servidor. |
| `dashboards-criar.component.ts` | Remove o template inline com valores fixos; consome `GET /bff/bi/metricas` e `dashboards-http.service.ts`; `Math.random()` sai da geração de id de Widget. |
| `meus-dashboards.component.ts` | Troca `DashboardBuilderMockService` por `dashboards-http.service.ts` (estende `dashboard-http.service.ts` existente ou o substitui — ver Notes de tasks); preview usa dados reais de Widget. |
| `src/types/regulamentacoes.ts`, `due-diligence.ts`, `sancoes.ts` | Reescritos conforme o Contrato_DTO; `src/types/dashboards.ts` (novo) com `Dashboard`, `Widget`, `Metrica`. |
| `scripts/check-no-mocks.mjs` | Passa a varrer `components/compliance/regulamentacoes`, `components/compliance/due-diligence`, `components/compliance/sancoes`, `components/compliance/dialogs`, `components/dashboards/dashboards-criar` e `components/dashboards/meus-dashboards`. |
| `src/services/{regulamentacoes,dueDiligence,sancoes,dashboardBuilder}MockService.ts` | Removidos. `exportService.ts` **não** é removido: é usado por outras 15+ telas fora do escopo desta feature (confirmado por busca no código), então só deixa de ser importado pelas cinco telas desta spec. |

### Reaproveitamento explícito do que existe

- `ref-autocomplete`, `ReferenciasHttpService` (`/bff/referencias/orgaos-reguladores`, países, produtos), `InputMaskDirective`, `br-document.validators.ts`, `date-utils.ts`, `PT_BR_DATE_PROVIDERS`, datepicker Material pt-BR, `ErrorInterceptor`: sem componente novo.
- `MotorCompliance`, `CertificadosVigentesPort`, `ExportacaoBloqueadaPort`, `LicencaIndicadoresPort`, `ComplianceAlertCountPort`, `ComplianceAiService`/`ComplianceAiGuard`/`ComplianceInsightStore`, `ComplianceExceptionHandler`, `LicencaPdfRenderer` (molde de PDF): reaproveitados sem reescrita de regra.
- `DashboardAnalyticsService`, `RentabilidadeService`, `MotorIndicadoresService.calcularCustoPorTonelada`: fontes do Catalogo_Metricas, sem reimplementação do cálculo.
- `screening` (V11): tabela evoluída por `ALTER TABLE`, não recriada.
- Testes de snapshot de chaves: `LicencaDtoKeysContractTest`/`licencas-keys.contract.spec.ts` são o molde para os quatro novos pares desta feature.

## Data Models

### Migrations (Flyway, a partir de V78)

Todas as tabelas novas têm `organization_id`, RLS `ENABLE` e `FORCE`, a política de isolamento no padrão V9/V61/V71 e o bloco `DO $$ ... GRANT ... TO eip_app ... END $$`. Tabelas append-only (`regulamentacao_historico`, `screening_verificacao`, `sancoes_verificacao_historico`) recebem apenas `SELECT` e `INSERT`.

| Versão | Tela | Conteúdo |
|---|---|---|
| **V78** `compliance_regulamentacao` | Regulamentações | Tabela `regulamentacao`: `numero_oficial`, `titulo`, `descricao`, `pais_codigo`, `orgao_regulador_id` (FK `orgao_regulador`, V61), `categoria`, `tipo`, `status`, `criticidade`, `data_publicacao`, `vigencia_inicio`, `vigencia_fim`, `fonte_oficial`, `url_oficial`, `version`, `created_by`, `created_at`, `updated_at`. `CONSTRAINT ck_regulamentacao_vigencia CHECK (vigencia_fim IS NULL OR vigencia_fim >= vigencia_inicio)`. `UNIQUE (organization_id, pais_codigo, orgao_regulador_id, numero_oficial)`. |
| **V79** `compliance_regulamentacao_produto_ncm` | Regulamentações | `regulamentacao_produto` (`regulamentacao_id`, `product_id`) e `regulamentacao_ncm` (`regulamentacao_id`, `ncm_prefix`), chaves compostas. |
| **V80** `compliance_regulamentacao_historico` | Regulamentações | Append-only: `evento`, `campo`, `valor_anterior`, `valor_novo`, `usuario_id`, `ocorrido_em`. |
| **V81** `compliance_regulamentacao_arquivo` | Regulamentações | `regulamentacao_arquivo`, mesma forma de `embarque_arquivo`/`licenca_documento` (chave GCS, nome, tipo, tamanho, `ocr_status`, `ocr_sugestoes jsonb`). |
| **V82** `compliance_regulamentacao_ai_insight` | Regulamentações | `regulamentacao_ai_insight`, mesma forma de `licenca_ai_insight`. |
| **V83** `compliance_screening_evolucao` | Due Diligence | Estende `screening` com `tipo_screening` (`PEP`/`KYC`/`AML`/`SANCOES`), `entidade_pais`, `entidade_tipo_pessoa` (`PESSOA`/`EMPRESA`), `analista_id`, `prazo_sla`, `resolucao` (`APROVAR`/`REJEITAR`/`ESCALAR`), `justificativa`, `resolvido_em`, `resolvido_por`, `version`, `updated_at`. Migra `status` existente: `APROVADO`→`CONCLUIDO`+`resolucao=APROVAR`, `REPROVADO`→`CONCLUIDO`+`resolucao=REJEITAR`, mantendo `PENDENTE`/`EM_ANALISE`; `risk_level` renomeado de fato só no DTO (coluna já existe). Teste de migração confere contagem de linhas antes/depois (Requisito 20.9). |
| **V84** `compliance_screening_verificacao` | Due Diligence | Append-only: `tipo_verificacao`, `status` (inclui `NAO_CONFIGURADO`), `motivo`, `verificado_em`. |
| **V85** `compliance_lista_sancoes` | Sanções | `lista_sancoes`: `codigo` (`OFAC_SDN`/`UE`/`ONU`/`UK`/`OUTRA`), `nome`, `origem` (`IMPORTADA`/`CADASTRADA`/`FONTE_OFICIAL`), `fonte_url`, `ultima_atualizacao`, `ativa`, `version`. |
| **V86** `compliance_entrada_lista` | Sanções | `entrada_lista`: `lista_id`, `nome`, `aliases text[]`, `tipo` (`PESSOA_FISICA`/`PESSOA_JURIDICA`/`EMBARCACAO`/`AERONAVE`), `pais_codigo`, `identificadores text[]`, `motivo`, `data_inclusao`, `nome_normalizado` (gerado, indexado). `UNIQUE (lista_id, nome_normalizado, tipo, identificadores)` via índice funcional para a regra de não duplicar (Requisito 10.9). |
| **V87** `compliance_verificacao_sancao` | Sanções | `verificacao_sancao`: `entidade_nome`, `entidade_documento`, `entidade_pais`, `entidade_tipo`, `entrada_lista_id`, `screening_id` (nulo quando a verificação nasce em Sanções direto), `similaridade`, `status` (`MATCH_POTENCIAL`/`MATCH_CONFIRMADO`/`EM_ANALISE`/`FALSO_POSITIVO`/`SEM_MATCH`), `verificado_em`, `decidido_por`, `justificativa_decisao`. |
| **V88** `compliance_sancoes_historico` | Sanções | Append-only: importações, ativação/desativação de lista, decisões do analista — mesma forma de `regulamentacao_historico`. |
| **V89** `compliance_sancoes_arquivo` | Sanções | `sancoes_arquivo` (CSV original importado), mesma forma de V81. |
| **V90** `bi_dashboard_layout` | Dashboards | Estende `dashboard` com `colunas` (`1`/`2`/`3`, padrão `2`), `compartilhado` (padrão `false`), mantendo `layout` (JSON) e `version` (já existe). |
| **V91** `bi_dashboard_widget_metrica` | Dashboards | Estende `dashboard_widget` com `metric_code`, `posicao`, `largura`, `parametros jsonb` (período, país, produto, cliente), mantendo `tipo`/`titulo`/`ordem` (já existem). `tipo` passa a aceitar `GRAFICO_LINHA`/`GRAFICO_BARRA`/`GRAFICO_PIZZA`/`KPI`/`TABELA`/`MAPA`. |
| **V92** `bi_finance_indicadores_rls` | Dashboards | Nenhuma tabela nova: apenas comentário de migração confirmando que `pagamento` (V10) já tem RLS `ENABLE`/`FORCE`; migration vazia de marcação, usada só se uma verificação encontrar lacuna (condicional, documentada na tarefa). |

Todas as colunas novas são anuláveis ou têm valor padrão; nenhuma migration apaga linhas. O teste de migração (Requisito 20.9) carrega linhas de `screening` anteriores a V83 e confere que a contagem não muda.

### DTOs (Backend, `camelCase`) ↔ Tipo_TS (Frontend, `camelCase`)

```ts
// src/types/regulamentacoes.ts
export type RegulamentacaoCategoria =
  | 'ADUANEIRA' | 'FISCAL' | 'SANITARIA' | 'FITOSSANITARIA' | 'AMBIENTAL' | 'CAMBIAL'
  | 'SEGURANCA_ALIMENTAR' | 'QUALIDADE' | 'ESG' | 'CERTIFICACOES' | 'ROTULAGEM' | 'EMBALAGEM';
export type RegulamentacaoTipo =
  | 'LEI' | 'DECRETO' | 'RESOLUCAO' | 'PORTARIA' | 'INSTRUCAO_NORMATIVA' | 'NORMA_TECNICA'
  | 'ACORDO_COMERCIAL' | 'POLITICA_INTERNA' | 'EXIGENCIA_CLIENTE' | 'OUTRO';
export type RegulamentacaoStatus =
  | 'RASCUNHO' | 'EM_REVISAO' | 'ATIVA' | 'SUSPENSA' | 'REVOGADA' | 'EXPIRADA' | 'SUBSTITUIDA' | 'ARQUIVADA';
export type Criticidade = 'BAIXA' | 'MEDIA' | 'ALTA' | 'CRITICA';

export interface Regulamentacao {
  id: string;
  numeroOficial: string;
  titulo: string;
  descricao?: string;
  paisCodigo: string;
  orgaoReguladorId: string;
  categoria: RegulamentacaoCategoria;
  tipo: RegulamentacaoTipo;
  status: RegulamentacaoStatus;
  statusEfetivo: RegulamentacaoStatus;
  criticidade: Criticidade;
  dataPublicacao?: string;   // aaaa-MM-dd
  vigenciaInicio: string;
  vigenciaFim?: string;
  produtosAfetados: string[];
  ncmAfetados: string[];
  fonteOficial: string;
  urlOficial: string;
  scoreRisco?: number;
  semDados: Record<string, string>;
  version: number;
}

export interface RegulamentacaoKpis {
  regulamentacoesAtivas: number;
  alteracoesRecentes: number;
  operacoesImpactadas: number;
  naoConformidades: number;
  riscosCriticos: number;
  obrigacoesProxVencimento: number;
  paisesMonitorados: number;
  produtosComPendencias: number;
}

export type Permitido = 'SIM' | 'CONDICIONAL' | 'NAO';
export type ComplianceMatriz = 'CONFORME' | 'PENDENTE' | 'NAO_CONFORME';

export interface MatrizPaisProdutoLinha {
  pais: string;
  produto: string;
  permitido: Permitido | null;
  certificados: number;
  licencas: number;
  risco: string | null;
  compliance: ComplianceMatriz | null;
  semDados?: string;
  referencias: { kind: string; id: string }[];
}

export interface MotorImpactoResultado {
  exportacoesAfetadas: { id: string; referencia: string }[];
  embarquesAfetados: { id: string; shipmentNumber: string }[];
  licencasAfetadas: { id: string; numeroOficial: string }[];
  certificadosAfetados: { id: string; tipo: string }[];
  custoEstimado: number | null;
  prazoAdaptacao: string | null;
  semDados: Record<string, string>;
}
```

```ts
// src/types/due-diligence.ts
export type TipoScreening = 'PEP' | 'KYC' | 'AML' | 'SANCOES';
export type StatusEfetivoScreening = 'PENDENTE' | 'EM_ANALISE' | 'CONCLUIDO' | 'SINALIZADO' | 'EXPIRADO';
export type TipoEntidadePessoa = 'PESSOA' | 'EMPRESA';
export type NivelRisco = 'BAIXO' | 'MEDIO' | 'ALTO' | 'CRITICO';
export type Resolucao = 'APROVAR' | 'REJEITAR' | 'ESCALAR';

export interface Screening {
  id: string;
  entityName: string;
  entityType: TipoEntidadePessoa;
  entityCountry: string;
  document: string;
  tipoScreening: TipoScreening;
  status: StatusEfetivoScreening;
  riskLevel: NivelRisco;
  analistaId?: string;
  analistaNome?: string;
  createdAt: string;
  prazoSla: string;
  resolucao?: Resolucao;
  justificativa?: string;
  resolvidoEm?: string;
  version: number;
}

export interface ScreeningKpis {
  totalScreenings: number;
  pendentes: number;
  sinalizados: number;
  concluidos: number;
  expirados: number;
  tempoMedioResolucaoDias: number | null;
}
```

```ts
// src/types/sancoes.ts
export type TipoEntidadeSancao = 'PESSOA_JURIDICA' | 'PESSOA_FISICA' | 'EMBARCACAO' | 'AERONAVE';
export type StatusVerificacaoSancao = 'MATCH_CONFIRMADO' | 'MATCH_POTENCIAL' | 'EM_ANALISE' | 'FALSO_POSITIVO' | 'SEM_MATCH';
export type OrigemLista = 'IMPORTADA' | 'CADASTRADA' | 'FONTE_OFICIAL';

export interface ListaSancoes {
  id: string;
  codigo: 'OFAC_SDN' | 'UE' | 'ONU' | 'UK' | 'OUTRA';
  nome: string;
  origem: OrigemLista;
  ultimaAtualizacao?: string;
  ativa: boolean;
  totalEntradas: number;
}

export interface VerificacaoSancao {
  id: string;
  entidadeNome: string;
  entidadeTipo: TipoEntidadeSancao;
  entidadePais: string;
  listaNome: string;
  confiancaPercentual: number;
  status: StatusVerificacaoSancao;
  ultimaVerificacao: string;
  entradaListaId?: string;
}

export interface SancoesKpis {
  entidadesMonitoradas: number;
  matchesEncontrados: number;
  listasAtivas: number;
  ultimaVerificacao: string | null;
  semDadosMotivo?: string;
}
```

```ts
// src/types/dashboards.ts
export type TipoWidget = 'GRAFICO_LINHA' | 'GRAFICO_BARRA' | 'GRAFICO_PIZZA' | 'KPI' | 'TABELA' | 'MAPA';

export interface MetricaCatalogo {
  metricCode: string;
  grupo: 'EXPORTACOES' | 'FINANCEIRO' | 'LOGISTICA' | 'RENTABILIDADE';
  rotulo: string;
  unidade: string;
  tiposCompativeis: TipoWidget[];
  parametros: string[];
  semFonteReal: boolean;
}

export interface Widget {
  id: string;
  tipo: TipoWidget;
  titulo: string;
  metricCode: string;
  posicao: number;
  largura: 1 | 2 | 3;
  parametros: {
    periodoInicio?: string;
    periodoFim?: string;
    pais?: string;
    produtoId?: string;
    clienteId?: string;
  };
}

export interface Dashboard {
  id: string;
  name: string;
  description?: string;
  colunas: 1 | 2 | 3;
  compartilhado: boolean;
  widgets: Widget[];
  version: number;
  updatedAt: string;
}

export interface WidgetDado {
  widgetId: string;
  valor: number | null;
  variacaoPercentual: number | null;
  serie?: { label: string; valor: number }[];
  semDados?: string;
}

export interface DashboardsKpis {
  totalDashboards: number;
  totalWidgets: number;
  compartilhados: number;
  ultimoUpdate: string | null;
}
```

O vocabulário único de cada tela vive em um só lugar: `docs/regulamentacoes-contract.md`, `docs/due-diligence-contract.md`, `docs/sancoes-contract.md` e `docs/dashboards-contract.md` definem os valores fechados acima; DTO Java, Tipo_TS, filtros e rótulos de tela referenciam esse vocabulário, sem lista paralela (Requisito 20.6/20.7).

### Fórmulas do Contrato_DTO (resumo; o texto completo vai para `docs/*-contract.md`)

Todas as funções recebem `hoje` (Data_Consulta) como parâmetro. `dias(a, b)` é `ChronoUnit.DAYS`. Valor monetário usa `BigDecimal`, 2 casas, `HALF_UP`.

**R1 — Status efetivo da Regulamentacao (Requisito 2.13)**
`statusEfetivo = EXPIRADA` se `status = ATIVA` e `vigenciaFim != null` e `vigenciaFim < hoje`; caso contrário `status`.

**R2 — KPIs de Regulamentações (Requisito 1.3 a 1.9)**
- `regulamentacoesAtivas` = contagem com `statusEfetivo = ATIVA` e `hoje` dentro de `[vigenciaInicio, vigenciaFim ?? +∞)`.
- `alteracoesRecentes` = contagem de Regulamentacao com evento em `regulamentacao_historico` com `ocorrido_em` nos últimos 30 dias.
- `operacoesImpactadas` = `|exportações não concluídas afetadas ∪ embarques ativos afetados|` pelo Motor_Impacto (R3), consolidado sobre todas as Regulamentacao ativas.
- `naoConformidades` = contagem de pares (exportação não concluída, exigência obrigatória sem certificado nem licença vigente), via `CertificadosVigentesPort` e `MotorCompliance`.
- `riscosCriticos` = contagem de Regulamentacao ativa com `criticidade = CRITICA`.
- `obrigacoesProxVencimento` = `licencasAVencer(30) + certificadosVigentesVencendo(30) + regulamentacoesVencendo(30)`, mesma `JANELA_VENCIMENTO_DIAS = 30` do `MotorCompliance`.
- `paisesMonitorados` = contagem de `paisCodigo` distintos das Regulamentacao ativas; `produtosComPendencias` = contagem de produtos distintos com ao menos uma não conformidade.

**R3 — Motor_Impacto (Requisito 4)**
Um registro (exportação, embarque, licença, certificado) é afetado por uma Regulamentacao se: país de destino = país da Regulamentacao **e** (NCM do registro tem prefixo em `ncmAfetados` **ou** produto do registro ∈ `produtosAfetados`) **e** dentro da vigência. Cada exigência da Regulamentacao é classificada coberta/não coberta por `CertificadosVigentesPort` e pelo status efetivo de licença do `MotorCompliance`. Sem produtos nem NCM afetados: impacto zero com a mensagem do Requisito 4.4. `custoEstimado`/`prazoAdaptacao`: sempre `Sem_Dados` (Requisito 4.6, decisão adotada 5 dos requisitos).

**R4 — Matriz_Pais_Produto (Requisito 5)**
- `permitido = NAO` se existe `Restricao_Regulatoria` vigente `EMBARGO`/`PROIBICAO` para o par; `CONDICIONAL` se existe exigência obrigatória (`certificate_requirement OBRIGATORIO` ou exigência de Regulamentacao ativa) ou licença exigida sem cobertura; `SIM` nos demais casos.
- `certificados`/`licencas` = contagens vigentes pelo `CertificadosVigentesPort`/`MotorCompliance`.
- `compliance = NAO_CONFORME` se exigência obrigatória com cobertura vencida ou restrição `EMBARGO`/`PROIBICAO`; `PENDENTE` se exigência obrigatória sem cobertura; `CONFORME` nos demais casos.
- Par sem regra cadastrada: `permitido` e `compliance` em `Sem_Dados` com o motivo "Sem regra cadastrada".

**R5 — Status efetivo e risco do Screening / Motor_Screening (Requisito 8)**
`statusEfetivo` com precedência: `CONCLUIDO` (há resolução) → `EXPIRADO` (sem resolução, `prazoSla < hoje`) → `SINALIZADO` (sem resolução, com `Verificacao_Sancao` em `MATCH_POTENCIAL`/`MATCH_CONFIRMADO`/`EM_ANALISE`, ou `riskLevel ∈ {ALTO, CRITICO}`) → `EM_ANALISE` (gravado assim) → `PENDENTE`. `prazoSla = createdAt + diasSlaDoTipo` (configurável por Tenant, padrão documentado no contrato). Invariante: `pendentes + sinalizados + concluidos + expirados = total` (`EM_ANALISE` conta em `pendentes`).

**R6 — Motor_Correspondencia (Requisito 11)**
- `normalizar(nome)` = minúsculas, sem acento, sem pontuação, espaços colapsados, formas jurídicas removidas (lista no contrato).
- `similaridade(a, b)` = distância de Jaro-Winkler sobre os nomes normalizados, valor em `[0, 1]`; simétrica por construção (`similaridade(a,b) = similaridade(b,a)`), `similaridade(a,a) = 1`.
- `MATCH_POTENCIAL` quando `similaridade >= limiarSimilaridade` (padrão `0.85`, configurável por Tenant) **ou** documento normalizado igual a um identificador da Entrada_Lista (confiança 100%). `SEM_MATCH` nos demais casos.
- Decisão anterior `FALSO_POSITIVO` para o mesmo par (entidade, Entrada_Lista) persiste enquanto a Entrada_Lista não muda (Requisito 11.11).

**R7 — Catalogo_Metricas e dados de Widget (Requisito 14)**
`WidgetDataService.dados(metricCode, params)` resolve para exatamente uma destas chamadas, sem SQL dinâmico: `DashboardAnalyticsService.analytics` (Exportações/Financeiro), `MotorIndicadoresService.calcularCustoPorTonelada`/KPIs de embarque (Logística), `RentabilidadeService` (Rentabilidade), `FinanceIndicadoresPort.resumo` (Contas a Receber/Pagamentos Pendentes), `PtaxLookupApi.cotacaoVenda` (Câmbio). `variacaoPercentual = (atual - anterior) / anterior` só quando `anterior != 0`; caso contrário `Sem_Dados`.

**R8 — Round-trip de layout de dashboard (Requisito 16.2/16.3)**
O layout é um objeto JSON versionado `{ "schemaVersion": 1, "colunas": 1|2|3, "widgets": [...] }`; `parse(print(layout)) == layout` campo a campo.

### Segurança e isolamento

- Cada endpoint tem `@PreAuthorize("@rbac.can(tela, ação)")` com as telas `compliance/regulamentacoes`, `compliance/due-diligence`, `compliance/sancoes`, `dashboards/criar`, `dashboards/meus`, seguindo o mesmo `AccessPolicyService` por papel e módulo do plano (`mod.compliance`, `mod.bi`/`mod.export` conforme o prefixo) já documentado em `docs/rbac-guia-permissoes.md`. `compliance/painel` continua concedendo acesso equivalente a `compliance/due-diligence` e `compliance/sancoes`, pois ambos compartilham o prefixo `compliance/` → `mod.compliance`, sem necessidade de script de migração de permissões (mesmo critério da spec de Navios/Containers/Licenças).
- Identificador de outro Tenant resolve para 404 por RLS e checagem explícita na aplicação.
- A leitura de Fonte_Oficial_Configurada valida HTTPS e rejeita host que resolva para IP privado/loopback/link-local antes de abrir a conexão.
- Segredos, tokens e JWT nunca aparecem em respostas, logs ou mensagens de erro.

## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system — essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

**Reflexão de redundância**: a idempotência (R6/11.9) e a simetria (R6/11.10) do Motor_Correspondencia são propriedades diferentes sobre a mesma função e são mantidas separadas, no mesmo critério já usado para máscara (ida-e-volta vs. idempotência) nas specs anteriores. As propriedades de invariante de soma de Due Diligence (6.2) e de Meus Dashboards (17.10) foram generalizadas em uma única **Propriedade 2**, parametrizada pelo domínio (screening vs. dashboard), seguindo o padrão da Propriedade 12 de `logistica-compliance-...`. A consistência entre Sanções e Due Diligence (13.2), entre Regulamentações e licenças/certificados/exportações bloqueadas (27.2) e entre Dashboards e Dashboard Principal/Tela_Embarques (27.3) foram generalizadas na **Propriedade 11**, parametrizada pela origem da leitura. O round-trip de importação de sanções (10.6) e o round-trip de layout de dashboard (16.3) são propriedades de domínios diferentes e **não são combinadas**, porque testam parsers distintos.

### Property 1: Status efetivo da Regulamentacao e invariante de KPIs

*For any* conjunto de Regulamentacao com `status`, `vigenciaInicio`, `vigenciaFim` e `criticidade` gerados aleatoriamente, e qualquer Data_Consulta, o `statusEfetivo` devolvido pelo Motor_Regulatorio segue exatamente a Fórmula R1, e a soma de `regulamentacoesAtivas` mais as contagens dos demais `statusEfetivo` distintos é igual ao total de Regulamentacao do Tenant.

**Validates: Requirements 1.3, 2.13, 30.2**

### Property 2: Invariante de soma de KPIs por domínio (Screening e Dashboards)

*For any* conjunto de Screening do Tenant e qualquer combinação de filtros, `pendentes + sinalizados + concluidos + expirados` é igual a `totalScreenings`; e, *for any* conjunto de dashboards visíveis a um usuário, `totalWidgets` é igual à soma do número de Widgets de cada dashboard exibido nos cards de Meus Dashboards.

**Validates: Requirements 6.2, 17.2, 17.10, 30.2**

### Property 3: Motor_Impacto é determinístico e respeita o critério de afetação

*For any* Regulamentacao com produtos e NCM afetados, e qualquer conjunto de exportações, embarques, licenças e certificados do Tenant gerados aleatoriamente, um registro aparece no resultado do Motor_Impacto se e somente se seu país de destino é igual ao país da Regulamentacao, está dentro da vigência, e seu NCM tem prefixo em `ncmAfetados` ou seu produto está em `produtosAfetados`; aplicar o Motor_Impacto duas vezes sobre os mesmos dados produz o mesmo resultado (idempotência).

**Validates: Requirements 4.2, 4.3, 4.8**

### Property 4: Classificação da Matriz País × Produto

*For any* par (país, produto) com Regulamentacao, `certificate_requirement`, certificados vigentes, licenças e Restricao_Regulatoria gerados aleatoriamente, os valores de `permitido` e `compliance` devolvidos pelo Motor_Regulatorio seguem exatamente as regras da Fórmula R4, e o par sem nenhuma regra cadastrada devolve `Sem_Dados` em ambas as colunas.

**Validates: Requirements 5.2, 5.5, 5.6**

### Property 5: Status efetivo, risco e SLA do Screening (idempotência e determinismo)

*For any* Screening com histórico de resolução, `Verificacao_Sancao` e `riskLevel` gerados aleatoriamente, e qualquer Data_Consulta, o Motor_Screening calcula `statusEfetivo` exatamente pela precedência da Fórmula R5, e aplicar o cálculo duas vezes sobre os mesmos dados produz o mesmo `statusEfetivo`, `riskLevel` e `prazoSla`.

**Validates: Requirements 8.1, 8.7**

### Property 6: Normalização e simetria da similaridade do Motor_Correspondencia

*For any* dois nomes de entidade `a` e `b`, a similaridade calculada para `(a, b)` é igual à similaridade calculada para `(b, a)`, e a similaridade de um nome com seu próprio texto normalizado é igual a 1; *for any* entidade e conjunto fixo de `Lista_Sancoes`, calcular os matches duas vezes produz exatamente os mesmos resultados e as mesmas confianças (idempotência e determinismo).

**Validates: Requirements 11.9, 11.10**

### Property 7: Persistência de Falso_Positivo entre re-verificações

*For any* par (entidade, Entrada_Lista) cuja `Verificacao_Sancao` mais recente está `FALSO_POSITIVO`, re-verificar a mesma entidade contra a mesma `Lista_Sancoes` inalterada produz uma nova `Verificacao_Sancao` que mantém o status `FALSO_POSITIVO` para esse par.

**Validates: Requirements 11.11**

### Property 8: Round-trip do parser/printer de lista de sanções

*For any* conjunto válido de `Entrada_Lista` no layout CSV documentado, formatar com o Printer_Sancoes e importar de volta com o Importador_Sancoes produz um conjunto de `Entrada_Lista` equivalente ao original campo a campo.

**Validates: Requirements 10.6**

### Property 9: Round-trip do layout JSON de dashboard

*For any* layout de dashboard válido (colunas, Widgets com `metricCode`, posição, largura e parâmetros), serializar para JSON e desserializar de volta produz um layout equivalente ao original.

**Validates: Requirements 16.3**

### Property 10: Consistência do Catalogo_Metricas com a Função_Canonica de origem

*For any* código de métrica do Catalogo_Metricas, qualquer Tenant, período e filtros válidos, o valor devolvido por `WidgetDataService` para esse código é exatamente igual ao valor que a Função_Canonica de origem (`DashboardAnalyticsService`, `MotorIndicadoresService`, `RentabilidadeService`, `FinanceIndicadoresPort` ou `PtaxLookupApi`) devolve para os mesmos parâmetros.

**Validates: Requirements 14.3, 14.10**

### Property 11: Consistência entre as cinco telas e as Funcoes_Canonicas

*For any* Tenant e Data_Consulta, o número de licenças a vencer, certificados vigentes e exportações bloqueadas apresentado por `Servico_Regulamentacoes` é igual ao apresentado pela Tela_Licencas/módulo de certificados/Dashboard Principal; o número de matches de uma entidade apresentado por `Servico_Sancoes` é igual ao apresentado no detalhe de Screening `SANCOES` da Tela_DueDiligence; e os valores de exportações, embarques, rentabilidade e alertas de compliance apresentados por `Servico_Dashboards` são iguais aos apresentados pelo Dashboard Principal e pela Tela_Embarques.

**Validates: Requirements 13.2, 27.2, 27.3, 27.4**

### Property 12: Filtro nunca aumenta o resultado (metamórfica)

*For any* lista de Regulamentacao, Screening ou Verificacao_Sancao do Tenant e qualquer filtro adicional válido aplicado sobre um conjunto de resultados já filtrado, o número de resultados do conjunto com o filtro adicional é menor ou igual ao número de resultados sem esse filtro.

**Validates: Requirements 30.5**

### Property 13: Escape de injeção de fórmula no CSV

*For any* valor de célula que comece com `=`, `+`, `-` ou `@`, o CSV gerado pela exportação de qualquer uma das cinco telas escapa o prefixo com apóstrofo antes de gravá-lo, e nenhum valor de célula sem esses prefixos é alterado.

**Validates: Requirements 29.6, 30.9**

### Property 14: Ida e volta e idempotência da máscara de Tax ID

*For any* string candidata a Tax ID com 4 a 30 caracteres alfanuméricos, hífen, ponto ou barra, remover a máscara do resultado de aplicar a máscara de Tax ID produz os mesmos caracteres normalizados (maiúsculos, sem caracteres fora do conjunto aceito) da entrada; e aplicar a máscara sobre seu próprio resultado produz o mesmo valor (idempotência).

**Validates: Requirements 22.2, 22.6, 30.7**

### Property 15: Ida e volta de serialização de DTO

*For any* instância válida de `RegulamentacaoDTO`, `ScreeningDTO`, `VerificacaoSancaoDTO`, `DashboardDTO` ou `WidgetDTO`, serializar para JSON e desserializar de volta produz um objeto igual ao original campo a campo.

**Validates: Requirements 20.8**

## Error Handling

- **Validação de entrada (HTTP 422)**: `vigenciaFim < vigenciaInicio` (2.6), URL oficial inválida (2.8), justificativa de resolução/decisão < 20 caracteres (9.2, 11.13), CPF/CNPJ/Tax ID inválido (7.6, 22.7), telefone fora do padrão (22.8), nome de dashboard vazio ou > 100 caracteres (15.10), dashboard sem Widget (15.11), Widget acima do limite (15.12), `metricCode` fora do catálogo ou parâmetro fora do conjunto aceito (14.5, 14.6), data final anterior à inicial em qualquer período (23.6), exportação acima do limite de linhas (29.9), arquivo ou resposta de fonte oficial acima do tamanho máximo (10.11) — todos usando o envelope `{code, message, correlationId, errors:[{field, message}]}` do `ComplianceExceptionHandler` existente, estendido para as novas telas.
- **Conflito (HTTP 409)**: Regulamentacao duplicada por (país, órgão, número oficial) (2.7), edição concorrente de Regulamentacao/Screening/Dashboard por `version` divergente (2.11, 9.7, 16.7), Screening em aberto duplicado por (tipo, documento) (7.9), Screening já resolvido (9.5), nome de dashboard duplicado por usuário (15.13, 18.7).
- **Autorização (HTTP 403) e isolamento (HTTP 404)**: `@PreAuthorize("@rbac.can(tela, ação)")` em cada endpoint; identificador de outro Tenant resolve para 404 por RLS mais checagem explícita na aplicação (16.9), nunca por filtro só no frontend.
- **Falha de integrações externas (BACEN/Siscomex/MAPA)**: nunca propaga exceção para a tela; o Catalogo_Metricas devolve `Sem_Dados` com o motivo quando o BACEN não publica cotação (24.4); Siscomex/MAPA sem credencial devolvem `Nao_Configurado` (24.3).
- **Fonte_Oficial_Configurada indisponível ou inválida**: URL não HTTPS ou host resolvendo para rede privada é rejeitada antes de qualquer conexão (24.5); timeout ou erro HTTP devolve `Nao_Configurado` com a data da última importação bem-sucedida, sem inventar entradas.
- **Falha de IA/OCR**: `Servico_IA`/`Servico_OCR` indisponíveis mantêm a operação principal e devolvem "IA indisponível" (25.7, 26.6); trechos de resumo com número/data/código ausente da entrada são descartados pelo `ComplianceAiGuard` antes de chegar à tela (26.3).
- **Historico_Alteracoes não gravável**: desfaz a operação principal e responde HTTP 500 genérico, sem detalhes internos (28.8).
- **Erros do Frontend_EIP**: todo erro HTTP é mapeado pelo `ErrorInterceptor` para mensagem em pt-BR com a ação "Tentar novamente", sem dado de mock como substituto (19.4); lista vazia mostra o estado vazio da tela (1.10, 3.8, 17.8, 18.5).

## Testing Strategy

**Abordagem dupla**: testes de unidade/exemplo para casos concretos, bordas e integração; testes de propriedade para as 15 propriedades acima. Property-based testing é aplicável porque `Motor_Regulatorio`, `Motor_Screening`, `Motor_Correspondencia`, o `WidgetDataService` (mapeamento `metricCode` → Função_Canonica) e os parsers/printers/máscaras são funções puras com comportamento variável por entrada — o mesmo cenário descrito na seção "When PBT Is Appropriate" deste workflow.

**Casos fora de PBT** (exemplo/integração):
- Remoção dos valores fixos do construtor de dashboards (`"R$ 2.4M"`, `"+15.2%"`, tabela Soja/Milho/Café) e dos snackbars simulados das cinco telas: teste de integração com dois conjuntos de dados de origem diferentes, garantindo respostas diferentes e ausência das strings fixas.
- Verificação estática de mocks (`Math.random`, `console.log`, `import *MockService`) nas seis áreas de componentes: smoke test de build/lint (`lint:mocks`), não PBT.
- RBAC por tela/ação (403) e isolamento de Tenant (404): testes de integração parametrizados sobre a matriz finita de telas × ações × perfis.
- Leitura de Fonte_Oficial_Configurada com host de rede privada ou URL não HTTPS: teste de unidade/integração determinístico (poucos casos de borda), não uma propriedade — o comportamento esperado é sempre "rejeitar", sem variação de lógica a explorar com 100 iterações.
- Migração de dados de `screening` (V83): teste de integração com dataset pré-existente, confirmando contagem de linhas antes/depois.

**Biblioteca de PBT**: `jqwik` no backend Java e `fast-check` no frontend Angular/TypeScript, sem implementação própria de gerador aleatório.

**Configuração de cada teste de propriedade**:
- Mínimo de 100 iterações por propriedade.
- Tag no teste: `// Feature: compliance-dashboards-producao, Property {numero}: {texto da propriedade}`.
- Cada propriedade do design tem exatamente um teste de propriedade correspondente.

**Testes de unidade** (exemplos e bordas, complementares às propriedades):
- Um caso por fórmula do Contrato_DTO (R1 a R8), incluindo os pontos de atenção documentados (ex.: Regulamentacao sem produtos/NCM, par sem regra cadastrada na matriz).
- Geração do PDF de Regulamentações e do CSV/PDF de Sanções e Meus Dashboards com um conjunto fixo de dados.
- Estados vazios das cinco telas sem dados no Tenant.
- Guarda anti-alucinação do `ComplianceAiService` para os novos `ComplianceInsightKind`.

**Testes de integração**:
- RLS com PostgreSQL real, dois Tenants, nas tabelas novas V78–V91.
- `FinanceIndicadoresPort` consumido pelo Catalogo_Metricas com dados reais de `pagamento`, confirmando RLS e o mesmo total do módulo `finance`.
- Consulta HTTPS a uma Fonte_Oficial_Configurada simulada (stub), cobrindo timeout, resposta grande demais e host de rede privada.
- Migração de `screening` com dataset pré-existente de `APROVADO`/`REPROVADO`.

**Testes de componente (Frontend_EIP)**:
- Formulários das cinco telas cobrindo `Campo_Mascarado` (incluindo o novo tipo `taxid`), `Campo_Data`, `Combo_Referencia` e estados de erro/vazio, usando os componentes já existentes sem reimplementação.

**Testes de arquitetura**: regra ArchUnit estendendo `complianceUsesOtherModulesOnlyThroughApiPorts` para incluir `finance`, e nova regra `biUsesOtherModulesOnlyThroughApiPorts` restringindo `bi` a `export`, `logistics`, `finance`, `integration` e `compliance` pelas portas `api`, no mesmo padrão já aplicado a `logistics`/`compliance`.
