# Design Document — Logística e Compliance: Navios, Containers, Compliance & Licenças (produção)

## Decisões adotadas sem pausa para revisão

O usuário aprovou os requisitos ("manda ver") e pediu design e tasks em sequência. As decisões abaixo valem como parte do contrato desta feature. Onde o requisito deixa uma lacuna, a lacuna está marcada como **Ponto de atenção** e a decisão tomada está escrita ao lado.

1. **Convenção de nomes**: DTO Java e Tipo_TS usam os mesmos nomes em `camelCase`. `src/types/navios.ts`, `containers.ts` e `licencas.ts` são reescritos para seguir o Contrato_DTO (Requisito 21.3 e 21.4).
2. **Migrations**: começam em **V60**, uma ou mais por tela, sem editar V1–V59. Nenhuma migration de produção contém dados de exemplo. O único conteúdo "de dados" em produção é o catálogo de órgãos reguladores (dado de referência, Requisito 21.8).
3. **Relógio injetado**: o Motor_Indicadores e o Motor_Compliance recebem a data de consulta (`LocalDate consulta`) como parâmetro. Os serviços de aplicação obtêm essa data de um `java.time.Clock` injetado, para que testes e propriedades controlem o tempo.
4. **Integrações regulatórias**: continuam somente leitura (`DueLookupApi`, `LpcoLookupApi`, `PtaxLookupApi`). "Sincronizar" é uma consulta GET. ANVISA e demais órgãos sem integração devolvem Sem_Dados com o motivo "Órgão sem integração".
5. **IA**: gera apenas texto de resumo, a partir de indicadores já calculados. Nenhum score, risco, status ou bloqueio vem da IA.
6. **Coluna "Score IA"**: passa a se chamar "Score Compliance" (decisão 8 dos requisitos). O rótulo original pode voltar sem impacto no cálculo.

### Pontos de atenção (lacunas dos requisitos e decisão adotada)

| # | Lacuna | Decisão no design | Onde |
|---|---|---|---|
| A1 | Requisito 1.2 define `EM_TRANSITO`, `NO_PORTO` e `SEM_VIAGEM`, mas não cobre a Viagem_Atual `PLANEJADO` sem ATA, e o invariante 1.8 exige que os três status cubram todos os navios. | Viagem_Atual `PLANEJADO` sem ATA é classificada como `SEM_VIAGEM` (viagem ainda não iniciada). A aba Viagem Atual continua mostrando o embarque planejado. Isso estende a definição literal de `SEM_VIAGEM`, que fala em "sem Embarque_Ativo". | Fórmula F1 |
| A2 | O embarque usa `containerType` com `20GP`, `40HC`, `40HQ`, `BULK` (decisão fixada na spec anterior). Esta feature define `size` e `equipmentType` com outro vocabulário. | O vocabulário legado do embarque não muda. As colunas novas `tamanho` e `tipo_equipamento` guardam o vocabulário novo. Uma função total mapeia os dois lados (tabela em "Vocabulários"). A tela Containers é a fonte de verdade de tamanho e tipo. | Data Models |
| A3 | Requisito 16.1 exige verificação Validade `CONFORME` somente com validade **posterior** à consulta, enquanto o Requisito 15.1 só marca `VENCIDA` quando a validade é **anterior** à consulta. | No dia exato da validade a licença é `ATIVA` e a verificação Validade é `NAO_CONFORME`. O design segue os dois textos. | Fórmulas F6 e F8 |
| A4 | O Requisito 15.8 manda devolver Sem_Dados para score e risco sem verificação, e o 15.7 manda elevar o risco a `CRITICO` quando a licença está `VENCIDA`, `SUSPENSA` ou `CANCELADA`. | A elevação tem precedência: licença nessas situações tem risco `CRITICO` mesmo sem verificação. Sem_Dados só vale para as demais. | Fórmula F9 |
| A5 | O Requisito 3.7 pede "data de chegada (ATA ou ETA) e data de saída (ETD)" por escala, mas o embarque só tem ETD na origem e ATA/ETA no destino. | Origem: saída = ETD, chegada = Sem_Dados. Transbordo: ambas Sem_Dados. Destino: chegada = ATA (ou ETA se não houver ATA), saída = Sem_Dados. "Escala registrada" é a linha de destino com ATA. | Fórmula F2 |
| A6 | O Requisito 18.1 fala em "exportação não concluída", mas o módulo `export` guarda `status` (texto) e `shipped` (boolean). | "Não concluída" = `shipped = false` e status diferente de cancelado. O vocabulário exato do status é lido na implementação e fixado em `docs/licencas-contract.md`. | Fórmula F12 |

## Overview

A feature liga três telas do EIP, hoje sobre mocks, ao backend real e à GCP:

- **Navios** (`/home-logged/logistica/navios`): lista, KPIs, cadastro "Rastrear Navio", detalhe em quatro abas, CSV e PDF.
- **Containers** (`/logistica/containers`): lista, KPIs, chips de status, cadastro "Novo Container", detalhe com demurrage determinístico, CSV e PDF.
- **Compliance & Licenças** (`/home-logged/compliance/licencas`): KPIs, painel de restrições, lista, cadastro, detalhe em sete abas, renovar/suspender/cancelar, validar licença, validar exportação, sincronizar, exportações bloqueadas e PDF.

Três ideias organizam o design:

1. **Dois motores puros e determinísticos.** O `MotorIndicadoresService` (módulo `logistics`, já existente) ganha as fórmulas de navio e container. O novo `MotorCompliance` (módulo `compliance`) calcula status efetivo, verificações, score, risco, KPIs e bloqueios. Nenhum dos dois faz I/O nem chama IA. A IA só resume o que eles calcularam.
2. **Um cadastro por entidade.** Navio, container, licença e embarque são estendidos por `ALTER TABLE`. Tabelas novas existem só para o que não existe (restrição, verificação, plano de ação, documento, timeline, sequência, cache de consulta oficial, insights e catálogo de órgãos).
3. **Um caminho de cálculo.** Navios, Containers, Embarques, Portos, Transportadoras e dashboard principal leem as mesmas funções do Motor_Indicadores. Licenças, Validar Exportação, KPI de bloqueadas e dashboard leem as mesmas funções do Motor_Compliance (Requisitos 18.4, 27.1 e 27.9).

## Architecture

```mermaid
graph TB
    subgraph Frontend_EIP
        NV[navios.component + diálogos]
        CT[containers.component + diálogos]
        LC[licencas.component + diálogos]
    end
    subgraph logistics["Backend_EIP — módulo logistics"]
        NBC[NaviosBffController]
        CBC[ContainersBffController]
        NSvc[NavioApplicationService]
        CSvc[ContainerApplicationService]
        MI[MotorIndicadoresService<br/>puro, sem I/O, sem IA]
        HIST[HistoricoAlteracoesRepository]
        LAI[LogisticsAiService]
    end
    subgraph compliance["Backend_EIP — módulo compliance"]
        LBC[LicencasBffController<br/>+ RestricoesBffController]
        LSvc[LicencaApplicationService]
        VSvc[ValidacaoExportacaoService]
        SSvc[SincronizacaoLicencasService]
        MC[MotorCompliance<br/>puro, sem I/O, sem IA]
        TL[TimelineLicencaRepository]
        CAI[ComplianceAiService]
        PORTS[api: ExportacaoBloqueadaPort<br/>LicencaIndicadoresPort]
    end
    subgraph outros["Outros módulos (somente portas api)"]
        CUST[customs.api<br/>CertificadosVigentesPort, DocumentosEmbarquePort]
        EXP[export.api<br/>ExportacaoLeituraPort]
        REF[reference.api<br/>OrgaoReguladorPort, países, portos]
        INTG[integration.api<br/>DueLookupApi, LpcoLookupApi, PtaxLookupApi]
        GCP[StoragePort + OcrExtractionUseCase + AnalyzeUseCase]
    end
    DASH[Dashboard principal]
    DB[(PostgreSQL com RLS)]
    NV --> NBC
    CT --> CBC
    LC --> LBC
    NBC --> NSvc --> MI
    CBC --> CSvc --> MI
    NSvc --> HIST
    CSvc --> HIST
    NSvc --> LAI
    CSvc --> LAI
    CSvc --> GCP
    LBC --> LSvc --> MC
    LBC --> VSvc --> MC
    LBC --> SSvc
    LSvc --> TL
    LSvc --> CAI
    LSvc --> GCP
    SSvc --> INTG
    VSvc --> EXP
    LSvc --> CUST
    LSvc --> REF
    CSvc --> CUST
    PORTS --> MC
    DASH --> PORTS
    DASH --> MI
    NSvc --> DB
    CSvc --> DB
    LSvc --> DB
    MI -.não chama IA.-> DB
    MC -.não chama IA.-> DB
```

**Decisões de arquitetura**

- `MotorCompliance` é uma classe de funções puras em `compliance.domain.motor`, exposta ao resto do sistema pelas portas de `compliance.api` (`ExportacaoBloqueadaPort` e `LicencaIndicadoresPort`). `ComplianceAlertCountPort` (contagem de `screening`) não muda de significado (Requisito 18.6).
- Os serviços de aplicação **carregam** os dados (licença, verificações, exigências, certificados vigentes, restrições, status da DU-E), montam um objeto de entrada imutável e chamam o motor. O motor nunca consulta banco, relógio ou rede.
- `compliance` e `logistics` só acessam `customs`, `export`, `reference`, `integration` e `document` pelas portas `api` (Requisito 28.8). A tarefa de fundação adiciona a regra ArchUnit de `compliance`, no padrão da regra de `logistics`.
- O `LogisticsAiService` (já existente) atende Navios e Containers. O módulo `compliance` ganha `ComplianceAiService` com a mesma estrutura: entrada somente com indicadores calculados, instrução "Sem informação", guarda que descarta trechos com número, data ou código ausente da entrada, cache por hash e registro no ledger (Requisito 26).
- **Caminhos que mudam de forma**: `GET /bff/logistica/navios` hoje devolve a lista simples usada pelos combos (`LogisticsRegistrosHttpService`). A lista paginada da tela passa a ocupar esse caminho. Os combos migram para `GET /bff/logistica/navios/opcoes` (formato `RefOption`), com permissão `logistica/navios` `view` **ou** `logistica/embarque` `view`. O `NaviosBffController` novo substitui o mapeamento de navios do `RegistrosBffController`. Do mesmo modo, `GET /bff/compliance/licencas` passa a devolver página; a tarefa de licenças procura consumidores do formato antigo antes de alterá-lo.

## Components and Interfaces

### Backend — módulo `logistics`

| Componente | Responsabilidade |
|---|---|
| `NaviosBffController` (novo) | `/bff/logistica/navios`: lista, KPIs, detalhe, escalas, embarques vinculados, IA, cadastro, edição, opções, CSV e PDF. |
| `ContainersBffController` (novo) | `/bff/logistica/containers`: lista, resumo (KPIs e chips), detalhe, demurrage, cadastro, edição, mudança de status, anexos, IA, opções, CSV e PDF. O `EmbarqueContainerBffController` existente continua servindo a aba Containers do embarque, sobre a mesma tabela. |
| `NavioApplicationService` | Validação (IMO, capacidade, unicidade), versão otimista, Viagem_Atual, escalas, KPIs, histórico, IA. |
| `ContainerApplicationService` | Validação (ISO 6346, consistência com o embarque, datas, pesos), mudança de status com data exigida, anexos e OCR, KPIs e chips, histórico, IA. |
| `MotorIndicadoresService` (estendido) | Novas funções puras: `derivarStatusNavio`, `selecionarViagemAtual`, `calcularKpisNavios`, `montarEscalas`, `localizarNavio`, `calcularDiasDemurrage`, `calcularCustos`, `calcularProjecao`, `classificarRiscoDemurrage`, `calcularKpisContainers`, `contarChipsStatus`, `derivarLocalizacaoContainer`, `validarImo`. |
| `ImoValidator` (novo, domínio) | Valida os 7 dígitos e o dígito verificador. Usado pelo serviço e pelo teste de propriedade. |
| `Iso6346` (existente) | Reaproveitado sem alteração. |
| `ContainerPesosValidator` (existente) | Reaproveitado (peso bruto menor que a tara é 422). |
| `HistoricoAlteracoesRepository` (existente) | Passa a aceitar `entity_type` `NAVIO` e `CONTAINER`. |
| `LogisticsExceptionHandler` (existente) | Reaproveitado; novos códigos de erro de navio e container. |
| `NavioCsvWriter`, `ContainerCsvWriter`, `*PdfRenderer` | Reaproveitam o escritor de CSV e o renderizador de PDF do relatório de Embarques. |

### Backend — módulo `compliance`

| Componente | Responsabilidade |
|---|---|
| `LicencasBffController` (estendido) | `/bff/compliance/licencas`: lista, KPIs, detalhe e abas, cadastro, edição, renovar, suspender, cancelar, validar, sincronizar, validar exportação, exportações bloqueadas, PDF, opções. |
| `RestricoesBffController` (novo) | `/bff/compliance/restricoes`: lista de vigentes, cadastro, encerramento. |
| `LicencaApplicationService` | Cadastro, edição com `version`, ciclo de vida, abas, planos de ação, documentos, OCR, geração do número `LIC-AAAA-NNNNN`. |
| `ValidacaoExportacaoService` | Monta a entrada do `MotorCompliance` para uma exportação e devolve `score`, `issues` e `canProceed`. |
| `SincronizacaoLicencasService` | Consulta somente leitura via `LpcoLookupApi`, com limite de 5 minutos por licença, e grava o resultado em `licenca_consulta_oficial`. |
| `MotorCompliance` (novo, puro) | `calcularStatusEfetivo`, `executarVerificacoes`, `calcularScore`, `derivarRisco`, `calcularKpis`, `classificarBloqueio`, `validarExportacao`. |
| `NumeroLicencaGenerator` (novo) | `LIC-AAAA-NNNNN` por sequência atômica por Tenant e ano. |
| `TimelineLicencaRepository` (novo) | Somente insert e leitura paginada. Publica também em `AuditEvent`. |
| `ComplianceAiService` (novo) | Wrapper de IA do módulo `compliance`, com guarda, cache em `licenca_ai_insight` e ledger. |
| `ComplianceExceptionHandler` (novo) | Envelope `{code,message,correlationId,errors}` para 422, 409, 403 e 404 (Requisito 21.12). |
| `ExportacaoBloqueadaPort`, `LicencaIndicadoresPort` (novas, `compliance.api`) | Consumidas pelo dashboard principal e pela Tela_Embarques (Requisitos 18.6 e 27.9). |

### Portas `api` de outros módulos

| Porta | Módulo | Uso |
|---|---|---|
| `CertificadosVigentesPort` (nova) | `customs.api` | Certificado vigente por exportação, país e NCM, pela regra de `export_certificate.expiry_date` (Requisitos 15.12 e 27.7). |
| `ExportacaoLeituraPort` (nova) | `export.api` | Exportação por id (referência, país de destino, produto, NCM, cliente, `shipped`, status), lista de combo e exportações não concluídas. |
| `OrgaoReguladorPort` (nova) | `reference.api` | Catálogo de órgãos reguladores (global mais os do Tenant). |
| `DueLookupApi`, `LpcoLookupApi`, `PtaxLookupApi` | `integration.api` | Já existem. Somente GET. |
| `StoragePort`, `OcrExtractionUseCase`, `AnalyzeUseCase` | GCP | Já existem. |

### Frontend — componentes afetados

| Componente | Mudança |
|---|---|
| `navios.component`, `navio-detail-dialog`, `novo-navio-dialog` | Trocam `NaviosMockService` por `NaviosHttpService`. Bandeira e operador viram `Combo_Referencia`; IMO vira Campo_Mascarado de 7 dígitos com validador. |
| `containers.component`, `container-detail-dialog`, `novo-container-dialog` | Trocam `ContainersMockService` por `ContainersHttpService`. CSV e PDF passam a ser baixados do servidor; `ExportService` sai desta tela. Chips usam contagens do servidor. Todos os campos de cadastro viram `Combo_Referencia`. |
| `licencas.component`, `licenca-detail-dialog`, `licenca-dialog` | Trocam `LicencasMockService` por `LicencasHttpService`. Remove `Math.random()` da geração do número. Colunas e rótulos seguem o Contrato_DTO. |
| `src/types/navios.ts`, `containers.ts`, `licencas.ts` | Reescritos conforme o Contrato_DTO. |
| `LogisticsRegistrosHttpService` | `getNavios` passa a usar `/bff/logistica/navios/opcoes`. |
| `scripts/check-no-mocks.mjs` | Passa a varrer também `components/logistica/navios`, `components/logistica/containers`, `components/compliance/licencas` e os dois diálogos de `components/logistica/dialogs`. |
| `src/services/{navios,containers,licencas}MockService.ts` | Removidos. `exportService.ts` só é removido se nenhum outro consumidor o usa (verificado por busca na tarefa). |

### Reaproveitamento explícito do que existe

- `ref-autocomplete`, `ReferenciasHttpService`, `InputMaskDirective`, `br-document.validators.ts`, `date-utils.ts`, datepicker Material pt-BR e `ErrorInterceptor`: sem componente novo.
- `LogisticsAiService`, `HistoricoAlteracoesRepository`, `LogisticsException` e seu handler, `Iso6346`, `ContainerPesosValidator`, escritor de CSV e PDF de Embarques, `certificate_number_sequence` (padrão da sequência), `*_ai_insight` (padrão do cache de IA).
- Testes de snapshot de chaves: `embarque.contract.spec.ts`, `portos-keys.contract.spec.ts`, `transportadoras-keys.contract.spec.ts` e seus pares Java são o molde para os três novos.

## Data Models

### Migrations (Flyway, a partir de V60)

Todas as tabelas novas têm `organization_id`, RLS `ENABLE` e `FORCE`, a política de isolamento no padrão V9/V48 e o bloco `DO $$ ... GRANT ... TO eip_app ... END $$` dos arquivos V54 e V55. Tabelas append-only (`licenca_timeline_evento`, `licenca_verificacao`) recebem apenas `SELECT` e `INSERT`.

| Versão | Tela | Conteúdo |
|---|---|---|
| **V60** `rbac_navios_containers_licencas` | Fundação | **Condicional.** A tarefa de fundação lê `AccessPolicyService`. Se as concessões ficam em tabela, V60 cria as telas `logistica/navios`, `logistica/containers` e `compliance/licencas` com as ações `view`, `create`, `edit`, `delete`, `export`, `validate` e copia as concessões de `compliance/painel` para as ações equivalentes de `compliance/licencas` (`view→view`, `create→create`, `edit→edit`; `validate` e `export` seguem `edit` e `view`), sem remover o acesso de quem já tem permissão. Se o catálogo está em código, o ajuste é feito lá e V60 não é usada (lacuna de numeração é aceita; V56 já é uma). |
| **V61** `reference_orgao_regulador` | Fundação | Tabela `orgao_regulador` (`id`, `organization_id` nulo para global, `sigla`, `nome`, `pais_codigo`, `tipo`, `integracao` com `SISCOMEX`, `MAPA` ou `NENHUMA`). RLS com política que permite ler linhas globais (`organization_id IS NULL`) e as do Tenant, e escrever só as do Tenant. Carga de referência com os órgãos federais reais (por exemplo MAPA/Vigiagro, ANVISA, IBAMA, Receita Federal, INMETRO, Polícia Federal, Exército, ANP, ANM). |
| **V62** `logistics_navio_fields` | Navios | Estende `navio` com `tipo`, `capacidade`, `unidade_capacidade`, `transportadora_id` (operador), `proprietario`, `ano_construcao`, `comprimento`, `boca`, `calado`, `arqueacao_bruta`, `porte_bruto`, `numero_viagem`, `bandeira_legado`, `version`, `created_at`, `updated_at`, todas anuláveis. `bandeira` passa a guardar o código ISO do país; valores antigos sem correspondência exata vão para `bandeira_legado`. Índice único parcial `(organization_id, imo) WHERE imo IS NOT NULL`. Estende a restrição de `entity_type` do histórico com `NAVIO` e `CONTAINER`, se houver `CHECK`. |
| **V63** `logistics_embarque_eta_original` | Navios | `embarque.eta_original date`, anulável. Carga retroativa a partir do primeiro valor de `eta` em `logistics_historico_alteracao`, quando existir; sem histórico, fica nulo (Sem_Dados). O serviço de embarque grava o valor uma única vez, quando o ETA é informado pela primeira vez. |
| **V64** `logistics_navio_ai_insight` | Navios | `navio_ai_insight` (`navio_id` PK, `organization_id`, `payload jsonb`, `input_hash`, `model`, `generated_at`). |
| **V65** `logistics_container_fields` | Containers | Estende `container` com `tamanho`, `tipo_equipamento`, `status` (padrão `RESERVADO`), `navio_id`, `booking_number`, `bill_of_lading_id`, `commodity_id`, `shipper_id`, `consignee_id`, `porto_origem_id`, `porto_destino_id`, `free_days`, `taxa_demurrage`, `moeda` (padrão `USD`), `free_days_detention`, `taxa_detention`, `data_gate_in`, `data_embarque`, `data_descarga`, `data_gate_out`, `data_devolucao`, `version`, `updated_at`, `created_by`. Torna `tipo` (legado) anulável. Preenche `status` das linhas existentes a partir do embarque (`EM_TRANSITO→EM_TRANSITO`, `ENTREGUE→CHEGOU`, demais `RESERVADO`) e `tamanho`/`tipo_equipamento` pelo mapa legado→novo. Índice único parcial `(organization_id, numero) WHERE status <> 'DEVOLVIDO'`. Mantém `UNIQUE (embarque_id, numero)`. |
| **V66** `logistics_container_arquivo` | Containers | `container_arquivo` no padrão de `embarque_arquivo` (V59): chave GCS, tipo, tamanho, sugestões de OCR. |
| **V67** `logistics_container_ai_insight` | Containers | `container_ai_insight`, mesma forma de V64. |
| **V68** `compliance_licenca_fields` | Licenças | Estende `licenca` com `numero_oficial`, `empresa_id`, `product_id`, `codigo_produto`, `pais_destino`, `orgao_regulador_id`, `orgao_legado`, `responsavel_id`, `export_id`, `contrato_id`, `observacoes`, `score_compliance`, `score_calculado_em`, `risco`, `status_oficial`, `status_oficial_fonte`, `status_oficial_ambiente`, `status_oficial_consultado_em`, `updated_at`, `created_by`, `updated_by`. Amplia os valores aceitos de `status` e `tipo`. Migra `orgao` (texto) para `orgao_regulador_id` por correspondência exata com sigla ou nome; sem correspondência, o texto vai para `orgao_legado`. Índice único parcial `(organization_id, orgao_regulador_id, numero_oficial)`. Os tipos antigos que não existem no vocabulário novo são mapeados para `OUTRAS` e o valor original fica registrado em `observacoes`. |
| **V69** `compliance_licenca_numero_sequence` | Licenças | `licenca_numero_sequence (organization_id, ano, ultimo_valor)`, chave primária `(organization_id, ano)`. Incremento por `INSERT ... ON CONFLICT DO UPDATE ... RETURNING`. |
| **V70** `compliance_licenca_verificacao` | Licenças | Histórico append-only: `tipo`, `status`, `aplicavel`, `pontuacao_risco`, `origem jsonb` (ids e tipos dos registros), `observacoes`, `verificado_em`, `verificado_por`. A leitura pega a mais recente por `(licenca_id, tipo)`. |
| **V71** `compliance_restricao_regulatoria` | Licenças | `pais_codigo`, `product_id`, `tipo`, `severidade`, `descricao`, `data_inicio`, `data_fim`, `fonte`, `fonte_url`, `version`, `created_by`. `CHECK (data_fim IS NULL OR data_fim >= data_inicio)`. |
| **V72** `compliance_licenca_plano_acao` | Licenças | `licenca_plano_acao` (título, descrição, responsável, prazo, prioridade, status, `version`) e `licenca_plano_acao_evidencia` (chave GCS, nome, tipo, tamanho). |
| **V73** `compliance_licenca_documento` | Licenças | `licenca_documento` (chave GCS, nome, tipo, tamanho, `ocr_status`, `ocr_sugestoes jsonb`, `enviado_por`, `enviado_em`). |
| **V74** `compliance_licenca_timeline_evento` | Licenças | Append-only: `evento`, `ocorrido_em`, `usuario_id`, `origem` (`EIP` ou nome do órgão), `detalhes jsonb`. |
| **V75** `compliance_licenca_consulta_oficial` | Licenças | Cache da sincronização: `licenca_id`, `payload jsonb`, `fonte`, `ambiente`, `queried_at`. Regra de 5 minutos no serviço. |
| **V76** `compliance_licenca_ai_insight` | Licenças | `licenca_ai_insight`, mesma forma de V64. |

Todas as colunas novas são anuláveis ou têm valor padrão, e nenhuma migration apaga linhas. O teste de migração (Requisito 29.9) carrega linhas anteriores a V62, V63, V65 e V68 e confere que nenhuma se perde.

### Vocabulários únicos (definidos nos três `docs/*-contract.md`)

| Vocabulário | Valores |
|---|---|
| `tipo` do navio | `BULK_CARRIER`, `CONTAINER_SHIP`, `TANKER`, `REEFER`, `RORO`, `GENERAL_CARGO` |
| `status` do navio (derivado) | `EM_TRANSITO`, `NO_PORTO`, `SEM_VIAGEM` |
| `unidadeCapacidade` | `DWT`, `TEU`, `MT` |
| `status` do container | `RESERVADO`, `GATE_IN`, `CARREGADO`, `EM_TRANSITO`, `CHEGOU`, `GATE_OUT`, `DEVOLVIDO`, `RETIDO` |
| `tamanho` do container | `20FT`, `40FT`, `40HC`, `45HC` |
| `tipoEquipamento` do container | `DRY`, `REEFER`, `OPEN_TOP`, `FLAT_RACK`, `TANK` |
| `status` da licença | `ATIVA`, `PENDENTE`, `EM_RENOVACAO`, `SUSPENSA`, `VENCIDA`, `CANCELADA` |
| `tipo` da licença | `EXPORTACAO`, `REGISTRO_ESPECIAL`, `SANITARIA`, `FITOSSANITARIA`, `AMBIENTAL`, `PRODUTOS_CONTROLADOS`, `OUTRAS` |
| `risco` | `MUITO_BAIXO`, `BAIXO`, `MEDIO`, `ALTO`, `CRITICO` |
| `status` da verificação | `CONFORME`, `NAO_CONFORME`, `PENDENTE`, `EM_ANALISE` |
| tipo da verificação | `DOCUMENTACAO`, `VALIDADE`, `DADOS_OBRIGATORIOS`, `EXIGENCIAS_PAIS`, `RESTRICOES`, `STATUS_OFICIAL` |
| severidade e tipo da restrição | `BAIXA`/`MEDIA`/`ALTA`/`CRITICA`; `EMBARGO`, `PROIBICAO`, `RESTRICAO_SANITARIA`, `RESTRICAO_FITOSSANITARIA`, `SANCAO`, `OUTRA` |
| plano de ação | prioridade `BAIXA`/`MEDIA`/`ALTA`/`CRITICA`; status `ABERTO`/`EM_ANDAMENTO`/`CONCLUIDO`/`CANCELADO` |

**Mapa entre o vocabulário legado do embarque e o da tela Containers** (Ponto de atenção A2):

| Embarque (`containerType`) → tela | Tela (`tamanho`) → embarque |
|---|---|
| `20GP` → `20FT` / `DRY` | `20FT` → `20GP` |
| `40HC` → `40HC` / `DRY` | `40FT` → `40HC` |
| `40HQ` → `40HC` / `DRY` | `40HC` → `40HQ` |
| `BULK` → tamanho e tipo nulos (Sem_Dados) | `45HC` → `40HQ` |

A coluna `tipo` legada só é gravada quando o container nasce ou é editado pela tela Containers, pelo mapa da direita, para que a aba Containers do embarque continue exibindo um valor dos quatro permitidos. O vocabulário do embarque não muda.

### DTOs (Backend, `camelCase`) ↔ Tipo_TS (Frontend, `camelCase`)

Os nomes abaixo são o contrato. Os arquivos `docs/navios-contract.md`, `docs/containers-contract.md` e `docs/licencas-contract.md` os repetem com endpoints, ações de RBAC, parâmetros, vocabulários, fórmulas e pesos. Datas viajam como `aaaa-MM-dd`; datas e horas como ISO-8601 com fuso.

```ts
// src/types/navios.ts
export type NavioTipo = 'BULK_CARRIER' | 'CONTAINER_SHIP' | 'TANKER' | 'REEFER' | 'RORO' | 'GENERAL_CARGO';
export type NavioStatus = 'EM_TRANSITO' | 'NO_PORTO' | 'SEM_VIAGEM';
export type UnidadeCapacidade = 'DWT' | 'TEU' | 'MT';
export interface SemDado { motivo: string }                  // Sem_Dados: traço e motivo
export interface NavioResumo {
  id: string; name: string; imoNumber: string;
  flagCode?: string; flagName?: string;
  vesselType?: NavioTipo; capacity?: number; capacityUnit?: UnidadeCapacidade;
  operatorId?: string; operatorName?: string;
  location?: string;                      // "Último porto registrado"; ausente => Sem_Dados
  eta?: string; status: NavioStatus; delayed: boolean; delayDays: number;
  linkedShipmentsCount: number; version: number;
}
export interface NavioKpis { totalRastreados: number; emTransito: number; noPorto: number; semViagem: number; comAlertaAtraso: number }
export interface NavioPagina { content: NavioResumo[]; page: number; size: number; totalElements: number }
export interface NavioDetalhe extends NavioResumo {
  especificacoes: { owner?: string; operatorName?: string; yearBuilt?: number; length?: number; beam?: number; draft?: number; grossTonnage?: number; deadweight?: number; capacity?: number; capacityUnit?: UnidadeCapacidade };
  viagemAtual?: { voyageNumber?: string; originPortName?: string; destinationPortName?: string; eta?: string; etaOriginal?: string; etd?: string; shipmentId: string; shipmentNumber: string };
  semDados: Record<string, string>;       // campo => motivo ("Sem fonte AIS", ...)
  ia?: { text?: string; model?: string; generatedAt?: string; cached?: boolean; aiNotice?: string };
}
export interface NavioEscala { shipmentId: string; shipmentNumber: string; portName: string; countryName?: string; role: 'ORIGEM' | 'TRANSBORDO' | 'DESTINO'; arrivalDate?: string; arrivalKind?: 'ATA' | 'ETA'; departureDate?: string }
export interface NavioEmbarqueVinculado { shipmentId: string; shipmentNumber: string; shipmentStatus: string; exporterName?: string; importerName?: string; portOriginName?: string; portDestinationName?: string; etd?: string; eta?: string; delayDays: number; containerCount: number; containers: { id: string; containerNumber: string; size?: string; status: string }[] }
export interface NavioEntrada { name: string; imoNumber: string; flagCode: string; vesselType: NavioTipo; capacity: number; capacityUnit: UnidadeCapacidade; operatorId: string; voyageNumber?: string; version?: number }
```

```ts
// src/types/containers.ts
export type ContainerStatus = 'RESERVADO' | 'GATE_IN' | 'CARREGADO' | 'EM_TRANSITO' | 'CHEGOU' | 'GATE_OUT' | 'DEVOLVIDO' | 'RETIDO';
export type ContainerSize = '20FT' | '40FT' | '40HC' | '45HC';
export type EquipmentType = 'DRY' | 'REEFER' | 'OPEN_TOP' | 'FLAT_RACK' | 'TANK';
export interface ContainerResumo {
  id: string; containerNumber: string; size?: ContainerSize; equipmentType?: EquipmentType; status: ContainerStatus;
  location?: string; vesselId?: string; vesselName?: string; bookingNumber?: string;
  shipmentId?: string; shipmentNumber?: string;
  freeDays: number; freeDaysRemaining: number; demurrageRisk: boolean; updatedAt: string; version: number;
}
export interface ContainerKpis { totalAtivos: number; riscoDemurrage: number; custoDemurrageTotal: number; custoMoeda: 'USD'; dwellTimeMedio?: number /* ausente => Sem_Dados */ }
export interface ContainerChips { todos: number; porStatus: Record<ContainerStatus, number> }
export interface ContainerResumoLista { kpis: ContainerKpis; chips: ContainerChips }
export interface ContainerDetalhe extends ContainerResumo {
  informacoes: { shipperId?: string; shipperName?: string; consigneeId?: string; consigneeName?: string; commodityId?: string; commodityName?: string; grossWeight?: number; sealNumber?: string; billOfLadingId?: string; billOfLadingNumber?: string; originPortId?: string; originPortName?: string; destinationPortId?: string; destinationPortName?: string; exportId?: string; exportReference?: string };
  datas: { gateInDate?: string; loadDate?: string; dischargeDate?: string; gateOutDate?: string; returnDate?: string; updatedAt: string };
  demurrage: { freeDays: number; daysUsed: number; freeDaysRemaining: number; excessDays: number; demurrageDailyRate: number; demurrageCost: number; detentionDays: number; detentionCost: number; accumulatedCost: number; projectedCost?: number; currency: 'USD'; semDados: Record<string, string> };
  ia?: { text?: string; model?: string; generatedAt?: string; cached?: boolean; aiNotice?: string };
}
export interface ContainerEntrada { containerNumber: string; size: ContainerSize; equipmentType: EquipmentType; shipmentId?: string; vesselId: string; bookingNumber: string; billOfLadingId?: string; commodityId: string; shipperId: string; consigneeId: string; grossWeight?: number; sealNumber?: string; originPortId?: string; destinationPortId?: string; freeDays: number; demurrageDailyRate: number; detentionDailyRate?: number; detentionFreeDays?: number; version?: number }
```

```ts
// src/types/licencas.ts
export type LicencaStatus = 'ATIVA' | 'PENDENTE' | 'EM_RENOVACAO' | 'SUSPENSA' | 'VENCIDA' | 'CANCELADA';
export type LicencaTipo = 'EXPORTACAO' | 'REGISTRO_ESPECIAL' | 'SANITARIA' | 'FITOSSANITARIA' | 'AMBIENTAL' | 'PRODUTOS_CONTROLADOS' | 'OUTRAS';
export type Risco = 'MUITO_BAIXO' | 'BAIXO' | 'MEDIO' | 'ALTO' | 'CRITICO';
export interface LicencaResumo {
  id: string; licenseNumber: string; officialNumber?: string; licenseType: LicencaTipo;
  companyId?: string; companyName?: string; productId?: string; productName?: string;
  destinationCountryCode?: string; destinationCountryName?: string;
  regulatoryBodyId?: string; regulatoryBodyAcronym?: string;
  effectiveStatus: LicencaStatus; expiryDate?: string; daysToExpiry?: number;
  complianceScore?: number; risk?: Risco;        // ausentes => Sem_Dados
  officialStatus?: { status: string; source: string; environment: string; queriedAt: string };
  version: number;
}
export interface LicencaKpis { ativas: number; vencidas: number; vencendo30Dias: number; naoConformidades: number; exportacoesBloqueadas: number; scoreComplianceMedio?: number }
export interface LicencaPagina { content: LicencaResumo[]; page: number; size: number; totalElements: number }
export interface Verificacao { type: string; status: 'CONFORME' | 'NAO_CONFORME' | 'PENDENTE' | 'EM_ANALISE'; applicable: boolean; riskPoints: number; sources: { kind: string; id: string }[]; checkedAt: string; checkedBy?: string; notes?: string }
export interface LicencaDetalhe extends LicencaResumo { issueDate?: string; responsibleId?: string; responsibleName?: string; exportId?: string; exportReference?: string; contractId?: string; productCode?: string; notes?: string; scoreCalculatedAt?: string; verificacoes: Verificacao[] }
export interface ExigenciaPais { certificateType: string; level: 'OBRIGATORIO' | 'RECOMENDADO' | 'OPCIONAL'; issuingBody?: string; estimatedDays?: number; validityMonths?: number; currentCertificateId?: string; missing: boolean }
export interface Restricao { id: string; countryCode: string; countryName: string; productId: string; productName: string; type: string; severity: 'BAIXA' | 'MEDIA' | 'ALTA' | 'CRITICA'; description: string; startDate: string; endDate?: string; source: string; sourceUrl?: string }
export interface PlanoAcao { id: string; title: string; description?: string; responsibleId: string; responsibleName?: string; dueDate: string; priority: string; status: 'ABERTO' | 'EM_ANDAMENTO' | 'CONCLUIDO' | 'CANCELADO'; version: number }
export interface TimelineEvento { event: string; occurredAt: string; userName?: string; origin: string; details?: string }
export interface ValidacaoExportacao { score?: number; canProceed: boolean; issues: { type: string; description: string; sourceKind: string; sourceId: string }[] }
export interface ExportacaoBloqueada { exportId: string; exportReference: string; reasons: { rule: string; description: string; sourceKind: string; sourceId: string }[] }
export interface SincronizacaoResumo { consulted: number; updated: number; withoutIntegration: number; failed: number; notConfigured: boolean }
export interface LicencaEntrada { officialNumber?: string; licenseType: LicencaTipo; companyId: string; productId: string; destinationCountryCode: string; regulatoryBodyId: string; issueDate?: string; expiryDate?: string; responsibleId?: string; exportId?: string; contractId?: string; notes?: string; version?: number }
```

Chaves de DTO Java têm exatamente esses nomes. As abas devolvem listas paginadas ou vazias (`[]`) quando não há registros, nunca registros fixos.

### Endpoints (resumo; o texto completo vai para os contratos)

| Tela | Método e caminho | Ação RBAC |
|---|---|---|
| Navios | `GET /bff/logistica/navios` (filtros `q`, `tipo`, `status`, `bandeira`, `page`, `size`) | `logistica/navios` `view` |
| Navios | `GET /kpis`, `GET /{id}`, `GET /{id}/escalas`, `GET /{id}/embarques`, `GET /{id}/ia` | `view` |
| Navios | `POST` (cadastro), `PUT /{id}` | `create`, `edit` |
| Navios | `GET /relatorio.csv`, `GET /relatorio.pdf` | `export` |
| Navios | `GET /opcoes` | `logistica/navios` `view` ou `logistica/embarque` `view` |
| Containers | `GET /bff/logistica/containers` (filtros `q`, `tamanho`, `tipo`, `navioId`, `status`, `sort`, `page`, `size`), `GET /resumo`, `GET /{id}`, `GET /{id}/ia`, `GET /{id}/arquivos` | `logistica/containers` `view` |
| Containers | `POST`, `PUT /{id}`, `POST /{id}/status`, `POST /{id}/arquivos` | `create`, `edit` |
| Containers | `GET /relatorio.csv`, `GET /relatorio.pdf` | `export` |
| Containers | `GET /opcoes/{embarques,navios,bls,produtos,clientes,portos}` | `view` |
| Licenças | `GET /bff/compliance/licencas`, `GET /kpis`, `GET /{id}`, abas `GET /{id}/{validacoes,exigencias,restricoes,planos-acao,timeline,documentos,ia}`, `GET /exportacoes-bloqueadas` | `compliance/licencas` `view` |
| Licenças | `POST`, `PUT /{id}`, `POST /{id}/renovar`, `/suspender`, `/cancelar`, `POST/PUT /{id}/planos-acao`, `POST /{id}/documentos`, `POST /{id}/documentos/{docId}/ocr`, `POST /{id}/documentos/{docId}/aplicar-sugestao`, `POST /sincronizar` | `create`, `edit` |
| Licenças | `POST /{id}/validar`, `POST /validar-exportacao` | `validate` |
| Licenças | `GET /relatorio.pdf` | `export` |
| Restrições | `GET /bff/compliance/restricoes`, `POST`, `POST /{id}/encerrar` | `view`, `edit` |
| Referência | `GET /bff/referencias/orgaos-reguladores` | autenticado (formato `RefOption`) |

### Fórmulas do Contrato_DTO

Todas as funções recebem a data de consulta `hoje` como parâmetro. `dias(a, b)` é a quantidade de dias corridos de `a` até `b` (`ChronoUnit.DAYS`). Todo valor monetário usa `BigDecimal` com duas casas e `RoundingMode.HALF_UP`.

**F1 — Status do navio (Requisito 1.2 e 1.3, Ponto de atenção A1)**
- `viagemAtual(navio)` = o Embarque_Ativo do navio de menor `eta`. Embarques sem `eta` ordenam por último. Empate resolvido por `shipmentNumber` e depois por `id`.
- `status = SEM_VIAGEM` se não há `viagemAtual` ou se a `viagemAtual` está `PLANEJADO` sem `ata`.
- `status = NO_PORTO` se a `viagemAtual` tem `ata` e o status do embarque não é `ENTREGUE`.
- `status = EM_TRANSITO` se a `viagemAtual` está `EM_TRANSITO` e não tem `ata`.
- `alertaAtraso = viagemAtual != null && calcularDiasAtraso(viagemAtual, hoje) > 0`.
- Invariante: `emTransito + noPorto + semViagem = totalRastreados`.

**F2 — Escalas e localização (Requisitos 1.5, 3.7, 3.8 e 4.4; Ponto de atenção A5)**
- Cada embarque do navio gera até três linhas: origem (`departureDate = etd`), transbordo (sem datas) e destino (`arrivalDate = ata ?? eta`, `arrivalKind` conforme o caso).
- Ordenação por data decrescente (`arrivalDate ?? departureDate`), linhas sem data por último, paginação de 50.
- Escala registrada = linha de destino com `ata`. `localizacao` = porto da escala registrada de maior `ata`; sem escala registrada, Sem_Dados.

**F3 — IMO (Requisito 2.4)**
`imo` é válido se e somente se tem exatamente 7 dígitos e `(d1*7 + d2*6 + d3*5 + d4*4 + d5*3 + d6*2) mod 10 = d7`.

**F4 — Demurrage, detention e projeção (Requisito 7)**
- `diasUsados = descarga == null ? 0 : max(0, dias(descarga, gateOut ?? hoje))`
- `freeRestantes = max(0, freeDays - diasUsados)`; `excedentes = max(0, diasUsados - freeDays)`
- `custoDemurrage = excedentes × taxaDemurrage`
- `diasDetention = gateOut == null ? 0 : max(0, dias(gateOut, devolucao ?? hoje))`
- `custoDetention = max(0, diasDetention - freeDaysDetention) × taxaDetention` (taxa ausente vale 0)
- `custoAcumulado = custoDemurrage + custoDetention`
- `projecao = descarga == null ? Sem_Dados : custoAcumulado(hoje + 7 dias)`, com as mesmas datas e taxas.
- Moeda: USD, sem conversão manual (Requisito 7.13). Valor cobrado por armador ou terminal: Sem_Dados com o motivo "Sem fonte do armador ou terminal".

**F5 — Risco, KPIs e localização do container (Requisitos 5.7, 7.10 a 7.12)**
- `emRisco = ativo && descarga != null && gateOut == null && freeRestantes <= 2`.
- `Container_Ativo` = status diferente de `DEVOLVIDO`.
- `totalAtivos` = contagem de Container_Ativo; `riscoDemurrage` = contagem de `emRisco`; `custoDemurrageTotal` = soma de `custoAcumulado` dos ativos; `dwellTimeMedio` = média, com uma casa decimal HALF_UP, de `dias(gateIn, gateOut ?? hoje)` dos ativos com `gateIn`, ou Sem_Dados se não há nenhum.
- Chips: contagem por status sobre o conjunto filtrado por busca, tamanho, tipo e navio, sem o filtro de status. `todos` = tamanho desse conjunto.
- Localização por status: `RESERVADO` e `GATE_IN` no porto de origem; `CARREGADO` no porto de origem "a bordo do navio"; `EM_TRANSITO` "Em trânsito, a bordo do navio"; `CHEGOU`, `GATE_OUT` e `DEVOLVIDO` no porto de destino; `RETIDO` no último porto da movimentação registrada. Dado ausente vira Sem_Dados.
- Ordem das datas de movimentação: `gateIn ≤ embarque ≤ descarga ≤ gateOut ≤ devolucao`, comparando apenas as datas informadas. Data exigida por status: `GATE_IN→gateIn`, `CARREGADO→embarque`, `CHEGOU→descarga`, `GATE_OUT→gateOut`, `DEVOLVIDO→devolucao`.

**F6 — Status efetivo da licença (Requisito 15.1)**
`statusEfetivo = VENCIDA` se `statusPersistido ∈ {ATIVA, PENDENTE, EM_RENOVACAO}` e `validade != null` e `validade < hoje`; caso contrário `statusPersistido`.

**F7 — KPIs de licenças (Requisitos 15.2 a 15.5)**
- `ativas` = contagem com `statusEfetivo = ATIVA`; `vencidas` = contagem com `VENCIDA`.
- `vencendo30Dias` = contagem com `statusEfetivo = ATIVA` e `hoje ≤ validade ≤ hoje + 30`.
- `naoConformidades` = contagem das verificações mais recentes por `(licença, tipo)` com status `NAO_CONFORME`, em licenças com `statusEfetivo ≠ CANCELADA`.
- `scoreComplianceMedio` = média aritmética, uma casa decimal HALF_UP, dos scores das licenças `ATIVA` ou `EM_RENOVACAO` que têm score; Sem_Dados se nenhuma tem.
- Invariante: soma das quantidades por `statusEfetivo` = total de licenças.

**F8 — Verificações, pesos e score (Requisitos 15.6 e 16)**

| Verificação | Peso | Regra de `CONFORME` | Aplicável |
|---|---|---|---|
| `DOCUMENTACAO` | 15 | existe ao menos um documento anexado | sempre |
| `VALIDADE` | 25 | `validade > hoje` (Ponto de atenção A3) | sempre |
| `DADOS_OBRIGATORIOS` | 15 | empresa, produto, país, órgão, emissão e validade preenchidos | sempre |
| `EXIGENCIAS_PAIS` | 25 | cada exigência `OBRIGATORIO` do país e do NCM tem certificado vigente | só se há exigência cadastrada |
| `RESTRICOES` | 15 | nenhuma Restricao_Regulatoria vigente com severidade `ALTA` ou `CRITICA` para país e produto | sempre |
| `STATUS_OFICIAL` | 5 | status oficial lido compatível com o status da licença | só se o órgão tem integração e há status oficial lido; senão `PENDENTE` e não aplicável |

- Verificação não conforme ou pendente e aplicável entra no denominador e não entra no numerador.
- `score = round_HALF_UP(100 × Σ peso(CONFORME e aplicável) / Σ peso(aplicável))`. Sem verificação aplicável: Sem_Dados.
- Pontuação de risco por verificação (inteiro de 0 a 100, Requisito 16.6): `CONFORME=0`, `EM_ANALISE=40`, `PENDENTE=50`, `NAO_CONFORME=100`.
- Compatibilidade do status oficial: `ATIVA` do EIP é compatível com status oficial "vigente/ativo/deferido"; a tabela exata de equivalência vai em `docs/licencas-contract.md`. Divergência gera evento na Timeline_Licenca e não altera o status persistido (Requisito 17.9).

**F9 — Risco (Requisito 15.7, Ponto de atenção A4)**
Se `statusEfetivo ∈ {VENCIDA, SUSPENSA, CANCELADA}` então `CRITICO`. Senão, sem score: Sem_Dados. Com score: `MUITO_BAIXO` para 90–100, `BAIXO` para 75–89, `MEDIO` para 60–74, `ALTO` para 40–59, `CRITICO` para 0–39.

**F10 — Recalculo e cache (Requisitos 16.4 e 27.5)**
Cada leitura de lista ou detalhe carrega as entradas das verificações (documentos, certificados vigentes, restrições, status oficial) e calcula `hashEntrada = hash(entradas, hoje)`. Se o hash difere do último calculado, o serviço roda o `MotorCompliance`, grava novas linhas em `licenca_verificacao`, atualiza `score_compliance`, `risco` e `score_calculado_em` e registra na Timeline_Licenca cada verificação que mudou de status (status anterior e novo). KPIs de lista usam cache de no máximo 60 segundos por Tenant.

**F11 — Número da licença (Requisito 11.7)**
`LIC-` + ano de emissão do cadastro (ano da data atual) + `-` + sequência de 5 dígitos com zeros à esquerda, obtida por incremento atômico em `licenca_numero_sequence`. A sequência passa de 99999 sem erro (o formato cresce para mais dígitos).

**F12 — Bloqueio de exportação e `canProceed` (Requisitos 14.4 e 18.1, Ponto de atenção A6)**
Uma exportação não concluída é Exportacao_Bloqueada se e somente se ao menos uma das regras ocorre:
1. `RESTRICAO`: existe Restricao_Regulatoria vigente do tipo `EMBARGO` ou `PROIBICAO` para país de destino e produto da exportação.
2. `LICENCA`: existe licença vinculada à exportação com `statusEfetivo ∈ {VENCIDA, SUSPENSA, CANCELADA}`.
3. `CERTIFICADO`: existe exigência `OBRIGATORIO` do país e do NCM sem certificado vigente vinculado à exportação.

`canProceed = !bloqueada`. `Validar Exportação` e o KPI Exportações Bloqueadas chamam a mesma função `classificarBloqueio`. O `score` da validação é o score agregado das verificações aplicáveis da exportação (mesmos pesos de F8, aplicados às licenças vinculadas, certificados exigidos, restrições e status da DU-E). Cada motivo e cada pendência carrega `sourceKind` e `sourceId` para a tela abrir o registro.

### Segurança e isolamento

- Cada endpoint tem `@PreAuthorize("@rbac.can(tela, ação)")`. Identificador de outro Tenant resolve para 404 por RLS e por checagem explícita na camada de aplicação.
- Toda entrada é validada nos limites da API; consultas usam parâmetros.
- Exportações, validações, sincronizações e mudanças de status entram no log de auditoria com usuário, Tenant e parâmetros.
- Segredos, tokens e JWT nunca aparecem em respostas, logs ou mensagens de erro.

## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system—essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

**Reflexão de redundância**: as propriedades de determinismo de navio (1.x), container (7.15) e licença (15.9) foram generalizadas em uma única **Propriedade 11**, parametrizada pelo motor e pela função. A classificação de bloqueio (18.1/18.4) e a validação de exportação (14.3/14.4) usam a mesma função `classificarBloqueio`; a **Propriedade 14** cobre as duas facetas (lista de motivos e `canProceed`) em um único enunciado, evitando duplicar. A consistência entre Navios/Containers/Embarques (3.9, 27.2–27.4) e a exposição ao dashboard (27.9) foram generalizadas na **Propriedade 16**, parametrizada pela origem da leitura, no mesmo padrão da Propriedade 12 da spec anterior. As propriedades de máscara de documento/telefone, formatação de data e busca normalizada em Combo_Referencia **não são repetidas aqui**: são as mesmas Propriedades 14, 15 e 17 da spec `logistica-embarques-portos-transportadoras-producao`, que continuam valendo porque os componentes (`InputMaskDirective`, `date-utils.ts`, `ref-autocomplete`) são reaproveitados sem alteração; a Testing Strategy não cria testes duplicados para eles. As verificações individuais de compliance (16.1–16.3) não geram uma propriedade por verificação: a **Propriedade 10** cobre o cálculo de score de forma agregada, e cada verificação específica recebe um teste de unidade.

### Property 1: Status do navio deriva exaustivamente da Viagem_Atual

*For any* navio e qualquer conjunto de embarques vinculados a ele por `navio_id`, com status e ATA gerados aleatoriamente, o status devolvido pelo Motor_Indicadores é exatamente um entre `EM_TRANSITO`, `NO_PORTO` e `SEM_VIAGEM`, segue a Fórmula F1, e o alerta de atraso é verdadeiro se e somente se a Viagem_Atual existe e `calcularDiasAtraso` da Viagem_Atual é maior que zero.

**Validates: Requirements 1.2, 1.3**

### Property 2: Invariante de soma dos KPIs de navios

*For any* conjunto de navios do Tenant e qualquer combinação válida de filtros, a soma de Em Trânsito, No Porto e Sem Viagem é igual a Total Rastreados.

**Validates: Requirements 1.8**

### Property 3: Montagem e ordenação do Histórico de Escalas

*For any* navio e conjunto de embarques vinculados com portos de origem, transbordo e destino gerados aleatoriamente, o Histórico de Escalas contém exatamente uma linha de origem, uma de transbordo (quando há porto de transbordo) e uma de destino por embarque, cada linha com `arrivalDate`/`arrivalKind`/`departureDate` conforme a Fórmula F2, está ordenado por data decrescente com as linhas sem data por último, e a localização do navio é o porto da escala registrada de maior ATA, ou Sem_Dados quando não existe escala registrada.

**Validates: Requirements 1.5, 3.7, 3.8, 4.4**

### Property 4: Validação do dígito verificador IMO

*For any* string candidata a número IMO, o validador aceita a string se e somente se ela tem exatamente 7 dígitos e o dígito verificador calculado pela Fórmula F3 coincide com o sétimo dígito.

**Validates: Requirements 2.4**

### Property 5: Invariante de soma dos chips de status de containers

*For any* conjunto de containers do Tenant e qualquer combinação válida de filtros (exceto status), a soma das contagens de `RESERVADO`, `GATE_IN`, `CARREGADO`, `EM_TRANSITO`, `CHEGOU`, `GATE_OUT`, `DEVOLVIDO` e `RETIDO` é igual à contagem do chip Todos.

**Validates: Requirements 5.3**

### Property 6: KPIs de containers consistentes com o conjunto filtrado

*For any* conjunto de containers do Tenant com datas, taxas e status gerados aleatoriamente, Total Ativos é igual à quantidade de Container_Ativo, Risco Demurrage é igual à quantidade de containers classificados em risco pela Fórmula F5, Custo Demurrage Total é igual à soma dos custos acumulados dos Container_Ativo, e Dwell Time Médio é a média correta em dias dos Container_Ativo com gate-in, ou Sem_Dados quando nenhum Container_Ativo tem gate-in.

**Validates: Requirements 5.1, 7.11, 7.12**

### Property 7: Localização do container é uma função total do status

*For any* container com status e portos (origem, destino, última movimentação) gerados aleatoriamente, a localização devolvida segue exatamente o mapeamento da Fórmula F5 para cada um dos oito valores de status, e é Sem_Dados apenas quando o porto exigido pelo mapeamento não está disponível.

**Validates: Requirements 5.7**

### Property 8: Validação ISO 6346 do número de container

*For any* string candidata a número de container, o validador `Iso6346` aceita a string se e somente se ela tem 4 letras, 7 dígitos e o dígito verificador calculado pelo algoritmo ISO 6346 coincide com o informado.

**Validates: Requirements 6.4**

### Property 9: Consistência de pesos e de datas de movimentação do container

*For any* container com peso tara, peso bruto e peso líquido gerados aleatoriamente, a validação aceita o container se e somente se peso bruto é igual à soma de tara e líquido dentro da tolerância do contrato; e *for any* conjunto de datas de movimentação (gate-in, embarque, descarga, gate-out, devolução) em que algumas podem estar ausentes, a validação aceita o conjunto se e somente se as datas informadas respeitam a ordem gate-in ≤ embarque ≤ descarga ≤ gate-out ≤ devolução.

**Validates: Requirements 6.6, 7.9**

### Property 10: Cálculo agregado de score de compliance

*For any* licença com um subconjunto de verificações aplicáveis gerado aleatoriamente, cada uma com status `CONFORME`, `NAO_CONFORME`, `PENDENTE` ou `EM_ANALISE`, o score devolvido pelo Motor_Compliance é exatamente `round_HALF_UP(100 × Σ peso(CONFORME e aplicável) / Σ peso(aplicável))` pela Fórmula F8, e é Sem_Dados quando não há verificação aplicável.

**Validates: Requirements 15.6, 15.8, 16.1**

### Property 11: Determinismo dos motores de cálculo

*For any* entrada válida (navios e embarques para o Motor_Indicadores; licenças, verificações, certificados, restrições e status oficial para o Motor_Compliance) aplicada duas vezes à mesma função do motor com a mesma data de consulta, as duas execuções produzem exatamente a mesma saída.

**Validates: Requirements 7.15, 15.9, 26.2**

### Property 12: Status efetivo da licença por data de consulta

*For any* licença com status persistido e data de validade gerados aleatoriamente, e qualquer data de consulta, o `Status_Efetivo_Licenca` segue exatamente a Fórmula F6: `VENCIDA` quando o status persistido é `ATIVA`, `PENDENTE` ou `EM_RENOVACAO`, a validade existe e é anterior à data de consulta; o status persistido nos demais casos.

**Validates: Requirements 15.1**

### Property 13: Monotonicidade de licenças vencidas e da classificação de risco de demurrage ao longo do tempo

*For any* conjunto de licenças, avançar a data de consulta em um ou mais dias mantém ou aumenta a quantidade de licenças com `Status_Efetivo_Licenca = VENCIDA`; e *for any* container Container_Ativo com data de descarga, sem gate-out e com dias excedentes maiores que zero na data de consulta, avançar a data de consulta em um dia aumenta o custo de demurrage exatamente pela taxa de demurrage por dia.

**Validates: Requirements 7.16, 15.11**

### Property 14: Bloqueio de exportação equivale a `canProceed` falso

*For any* exportação não concluída com licenças vinculadas, restrições vigentes, exigências de certificado e status de DU-E gerados aleatoriamente, o Motor_Compliance classifica a exportação como Exportacao_Bloqueada se e somente se ao menos uma das três regras da Fórmula F12 ocorre, cada motivo de bloqueio devolvido referencia um registro de origem existente na entrada, e `canProceed` da validação de exportação é verdadeiro se e somente se a exportação não é Exportacao_Bloqueada.

**Validates: Requirements 14.3, 14.4, 18.1, 18.4**

### Property 15: Exigências por país cobertas por certificado vigente ou "Ausente"

*For any* país, prefixo de NCM e conjunto de certificados vigentes gerados aleatoriamente, toda exigência de nível `OBRIGATORIO` do país e do NCM aparece com um certificado vigente correspondente quando ele existe na entrada, e aparece como "Ausente" quando não existe nenhum certificado vigente para aquela exigência.

**Validates: Requirements 12.3**

### Property 16: Consistência de valores entre telas e dashboard

*For any* embarque vinculado a um navio e a containers, os campos número, status, ETA, ATA, dias de atraso e `containerCount` devolvidos pela Tela_Navios (aba Embarques Vinculados), pela Tela_Containers e pelo detalhe do embarque são iguais; e *for any* conjunto de licenças do Tenant, as quantidades de licenças vencidas, vencendo em 30 dias, não conformidades e exportações bloqueadas expostas ao dashboard principal pela porta `api` do módulo `compliance` são iguais às calculadas pelo Motor_Compliance para a Tela_Licencas.

**Validates: Requirements 3.9, 27.2, 27.3, 27.4, 27.9**

### Property 17: Ida e volta de serialização de DTO

*For any* instância válida de `NavioDTO`, `ContainerDTO` ou `LicencaDTO`, serializar para JSON e desserializar de volta produz um objeto igual ao original campo a campo.

**Validates: Requirements 21.10**

### Property 18: Aceitação de upload por tipo e tamanho

*For any* arquivo candidato a anexo com tipo e tamanho gerados aleatoriamente, o Servico_Armazenamento aceita o arquivo se e somente se o tipo é PDF, PNG ou JPEG e o tamanho não excede 15 MB.

**Validates: Requirements 22.2, 22.3**

### Property 19: Geração e unicidade do número da licença

*For any* sequência de chamadas ao gerador de número de licença para o mesmo Tenant e ano, cada número gerado segue o formato `LIC-AAAA-NNNNN` da Fórmula F11, e todos os números gerados na sequência são distintos entre si.

**Validates: Requirements 11.7, 11.8**

### Property 20: Invariante de soma por status efetivo e Dado_Real nunca inventado

*For any* conjunto de licenças do Tenant e qualquer combinação válida de filtros, a soma das quantidades por `Status_Efetivo_Licenca` é igual ao total de licenças devolvido; e *for any* conjunto de Restricao_Regulatoria com datas de início e fim geradas aleatoriamente, o painel "Restrições e Embargos Ativos" contém exatamente as restrições cuja vigência inclui a data de consulta, ordenadas por severidade decrescente e depois por data de início decrescente.

**Validates: Requirements 9.2, 9.3, 10.9**

## Error Handling

- **Validação de entrada (HTTP 422)**: todo endpoint de escrita usa `@Valid` e um `ExceptionHandler` por módulo (`LogisticsExceptionHandler` estendido; `ComplianceExceptionHandler` novo no mesmo padrão), devolvendo `{code, message, correlationId, errors:[{field, message}]}`. Cobre: IMO inválido (2.4), capacidade ≤ 0 (2.6), número de container fora de ISO 6346 ou pesos inconsistentes (6.4, 6.6, 6.9), Free Days/taxas negativos (6.8), campo divergente do embarque vinculado (6.7), data de movimentação fora de ordem (7.9) ou ausente para o status (7.8), data fim de restrição anterior à data início (9.6), data início de filtro posterior à data fim (10.4), validade anterior à emissão da licença (11.9), nova validade não posterior à atual na renovação (13.2), arquivo maior que 15 MB ou fora de PDF/PNG/JPEG (22.3).
- **Conflito (HTTP 409)**: IMO duplicado (2.5), container já ativo com o mesmo número (6.5), número oficial duplicado para o mesmo órgão (11.10), licença cancelada não pode ser renovada (13.4), `version` divergente em edição concorrente de navio, container ou licença (2.9, 6.14, 11.15) — resolvidos recarregando o registro atual e pedindo nova tentativa ao usuário.
- **Autorização (HTTP 403) e isolamento (HTTP 404)**: `@PreAuthorize("@rbac.can(tela, ação)")` em cada endpoint novo das telas `logistica/navios`, `logistica/containers` e `compliance/licencas` (Requisito 28.1); identificador de outro Tenant resolve para 404 por RLS mais checagem explícita na aplicação (1.13, 3.12, Requisito 28.4), nunca por filtro só no frontend.
- **Falha de integrações externas (Siscomex/MAPA)**: `SincronizacaoLicencasService` nunca propaga exceção para a tela; devolve o código de erro estável do Gateway_Regulatorio e preserva o último status oficial registrado com a sua data (17.5, 17.6). Órgão sem integração (ANVISA e outros) devolve Sem_Dados com o motivo "Órgão sem integração" (17.4, 25.5), nunca um status inventado.
- **Falha de IA/OCR**: se `LogisticsAiService` ou `ComplianceAiService` está indisponível ou a franquia está esgotada, a tela mantém score, alertas e indicadores calculados pelo motor correspondente e mostra a mensagem do motivo, sem bloquear a tela (Requisito 26.11). Falha do Servico_OCR mantém o arquivo gravado e informa que a extração não ocorreu (22.10). Trechos de IA com número, data ou código ausente da entrada são descartados antes de chegar à tela (Requisito 26.6), com o descarte registrado para auditoria.
- **Erros do Frontend_EIP**: todo erro HTTP é mapeado para mensagem em pt-BR com `correlationId` visível, sem preencher a tela com dado fictício (Requisito 20.4); lista ou aba vazia mostra o estado vazio da tela, nunca registro fixo (Requisito 20.5, 12.12).
- **Dados sem fonte real**: todo indicador sem Dado_Real (posição AIS, velocidade, rota em tempo real, demurrage cobrado por terceiros, exigência sem cadastro, score sem verificação aplicável) é Sem_Dados com o motivo explícito, nunca um valor calculado por aproximação ou inventado pela IA.

## Testing Strategy

**Abordagem dupla**: testes de unidade para casos concretos, bordas e integração; testes de propriedade para as 20 propriedades acima, que são aplicáveis porque o Motor_Indicadores, o Motor_Compliance, os validadores (IMO, ISO 6346, pesos, upload, datas) e as funções de resumo/KPI são funções puras com comportamento que varia por entrada.

**Reaproveitamento de propriedades já implementadas**: as propriedades de ida e volta e idempotência de máscara de documento/telefone, ida e volta de formatação de data e busca normalizada em Combo_Referencia (Propriedades 14, 15 e 17 de `logistica-embarques-portos-transportadoras-producao`) continuam cobrindo esta feature sem novo teste, porque os componentes `InputMaskDirective`, `date-utils.ts` e `ref-autocomplete` são reaproveitados sem alteração de comportamento. A tarefa de fundação confirma essa cobertura com um teste de integração leve, em vez de recriar a propriedade.

**Casos fora de PBT** (exemplo, edge-case ou integração):
- Preenchimento de campos de navio/container/licença na leitura (1.4, 3.2, 11.2): teste de unidade por forma de DTO.
- Filtros combinados com E lógico e paginação (1.6, 1.7, 5.4, 10.2 exceto o intervalo de validade): testes de integração parametrizados sobre poucas combinações representativas.
- Unicidade de IMO, CNPJ e número oficial e controle de versão otimista (2.5, 2.9, 6.5, 6.14, 11.10, 11.15): testes de integração com PostgreSQL real (dependem de concorrência e de `UNIQUE`).
- RBAC (403) e isolamento de Tenant (404): testes de integração parametrizados sobre a matriz finita de telas × ações × perfis, complementados pela propriedade de isolamento por RLS já usada na spec anterior.
- Cache de sincronização de 5 minutos e estado "Não configurado" (17.5, 17.7): teste de unidade com relógio controlado.
- Discrepância de OCR sem correspondência de cadastro e data inválida sem sugestão (22.6, 22.7): testes de unidade com poucos exemplos representativos.
- Migração de dados existentes sem perda de linhas (Requisito 29.9): teste de integração com dataset fixo anterior às migrations V62, V63, V65 e V68.
- Verificação estática de mocks (`Math.random`, `console.log("Mock`, `*MockService`) nas três telas novas: smoke test de build/lint (`lint:mocks`), não PBT.

**Biblioteca de PBT**: `jqwik` no backend (Java/JUnit 5, já em uso) e `fast-check` no frontend (Angular/Karma, já em uso). Nenhuma implementação própria de gerador aleatório.

**Configuração de cada teste de propriedade**:
- Mínimo de 100 iterações por propriedade.
- Tag no teste: `// Feature: logistica-compliance-navios-containers-licencas-producao, Property {numero}: {texto da propriedade}`.
- Cada propriedade do design tem exatamente um teste de propriedade correspondente.

**Testes de unidade** (exemplos e bordas, complementares às propriedades):
- Um caso por fórmula do Contrato_DTO (F1–F12), incluindo os limites de faixa de risco (score 39/40, 59/60, 74/75, 89/90), data ausente, free days zero e amostra sem Container_Ativo.
- Cada verificação de compliance isoladamente (Documentação, Validade, Dados Obrigatórios, Exigências do País, Restrições, Status Oficial), incluindo o caso "sem integração" da verificação Status Oficial.
- Mapa de vocabulário legado↔novo de tamanho/tipo de container (Ponto de atenção A2).
- Migração de `licenca.orgao` para `orgao_regulador_id` com e sem correspondência exata.

**Testes de integração**:
- RLS com PostgreSQL real, dois Tenants, nas tabelas novas V60–V76.
- Sincronização com Siscomex/MAPA via stub HTTP, cobrindo indisponibilidade, credencial ausente e órgão sem integração.
- Upload e OCR fim a fim de documento de licença e de container, com `StoragePort`, `OcrExtractionUseCase` reais em ambiente de teste.
- Consistência de números entre Tela_Navios, Tela_Containers, Tela_Embarques e dashboard principal (complementa a Propriedade 16, que roda com dados gerados).

**Testes de componente (Frontend_EIP)**: formulários das três telas cobrindo `Campo_Mascarado`, `Campo_Data`, `Combo_Referencia` e estados de carregamento, vazio e erro, usando os componentes existentes sem reimplementação.

**Testes de arquitetura**: regra ArchUnit nova para o módulo `compliance` (no padrão da regra já existente de `logistics`), mantendo as dependências de `logistics` e `compliance` restritas às portas `api` de `customs`, `export`, `reference`, `integration` e `document`.
