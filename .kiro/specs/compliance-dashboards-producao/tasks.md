# Implementation Plan: Compliance & Dashboards — Regulamentações, Due Diligence, Sanções e Dashboards (produção)

## Overview

A ordem segue o design: primeiro as fundações compartilhadas (vocabulários, portas novas, regra ArchUnit, catálogo de métricas), depois cada tela por completo na ordem Regulamentações, Due Diligence, Sanções, Dashboards (Criar + Meus Dashboards juntos, porque compartilham o Catalogo_Metricas), e por fim a integração final. Backend em Java/Spring Boot (módulos `compliance` e `bi`), migrations Flyway a partir de V78, testes de propriedade com **jqwik**. Frontend em Angular/TypeScript, testes de propriedade com **fast-check** (Karma/Jasmine). Todos os arquivos novos são gravados em UTF-8 sem BOM (os arquivos de exportação CSV gerados em runtime continuam UTF-8 **com** BOM, conforme o Requisito 29.5 — isso não se aplica ao código-fonte).

Tarefas pequenas: cada tarefa é dimensionada para ser concluída em até 45 minutos por um agente de codificação. Tarefas marcadas com `*` são sub-tarefas opcionais de propriedade (jqwik/fast-check) e **são implementadas** (não são testes de integração nem de componente). Não há sub-tarefas opcionais de teste de integração com banco nem de teste de componente — essas ficam fora da árvore de tarefas, no mesmo critério das specs anteriores. A verificação final de Docker (`mvn verify`, `ng build`, Karma) é uma única tarefa, ao final de tudo.

Esta spec continua `logistica-compliance-navios-containers-licencas-producao` e `logistica-embarques-portos-transportadoras-producao`, e reaproveita `MotorCompliance`, `ComplianceAlertCountPort`, `ExportacaoBloqueadaPort`, `LicencaIndicadoresPort`, `CertificadosVigentesPort`, `ComplianceAiService`/`ComplianceAiGuard`/`ComplianceInsightStore`, `ComplianceExceptionHandler`, `LicencaPdfRenderer`, `DashboardAnalyticsService`, `RentabilidadeService`, `MotorIndicadoresService`, `PtaxLookupApi`, `ref-autocomplete`, `InputMaskDirective`, `date-utils.ts`, `ReferenciasHttpService`, `ErrorInterceptor` e `scripts/check-no-mocks.mjs`. Nada disso é recriado.

## Tasks

- [x] 1. Fundações compartilhadas (vocabulários, portas, ArchUnit, catálogo)
  - [x] 1.1 Criar V78 e V79 (tabela `regulamentacao` e produtos/NCM afetados)
    - Criar `V78__compliance_regulamentacao.sql` com a tabela `regulamentacao` (campos do design: `numero_oficial`, `titulo`, `pais_codigo`, `orgao_regulador_id` FK `orgao_regulador`, `categoria`, `tipo`, `status`, `criticidade`, vigência, fonte, URL, `version`), `CHECK` por vocabulário fechado, RLS `ENABLE`/`FORCE`, política de isolamento e grants `eip_app`, no padrão V61/V71
    - Criar `V79__compliance_regulamentacao_produto_ncm.sql` com `regulamentacao_produto` e `regulamentacao_ncm`, chaves compostas e índices por `regulamentacao_id`
    - _Requirements: 20.3, 20.4, 20.5, 2.6, 2.7, 2.8_

  - [x] 1.2 Criar V80, V81 e V82 (histórico, anexos e insight de IA de Regulamentacao)
    - Criar `V80__compliance_regulamentacao_historico.sql` (append-only: só `SELECT`/`INSERT`), `V81__compliance_regulamentacao_arquivo.sql` (mesma forma de `licenca_documento`) e `V82__compliance_regulamentacao_ai_insight.sql` (mesma forma de `licenca_ai_insight`)
    - _Requirements: 20.4, 20.5, 25.1, 26.5_

  - [x] 1.3 Criar V83 e V84 (evolução de `screening` e verificações)
    - Criar `V83__compliance_screening_evolucao.sql` estendendo `screening` com `tipo_screening`, `entidade_pais`, `entidade_tipo_pessoa`, `analista_id`, `prazo_sla`, `resolucao`, `justificativa`, `resolvido_em`, `resolvido_por`, `version`, `updated_at`; migrar em transação `APROVADO`→`CONCLUIDO`+`resolucao=APROVAR` e `REPROVADO`→`CONCLUIDO`+`resolucao=REJEITAR`, mantendo `PENDENTE`/`EM_ANALISE`, sem perda de linhas
    - Criar `V84__compliance_screening_verificacao.sql` (append-only: `tipo_verificacao`, `status` incluindo `NAO_CONFIGURADO`, `motivo`, `verificado_em`)
    - _Requirements: 8.9, 20.9, 8.5, 8.6_

  - [ ]* 1.4 Escrever teste de migração (jqwik/JUnit) para a V83
    - Carregar um dataset com `screening` em `APROVADO`/`REPROVADO`/`PENDENTE` anterior à V83 e confirmar que a contagem de linhas e os mapeamentos de status/resolução são exatamente os esperados após a migração
    - _Requirements: 20.9_

  - [x] 1.5 Criar V85, V86, V87, V88 e V89 (listas, entradas, verificações e histórico de Sanções)
    - Criar `V85__compliance_lista_sancoes.sql`, `V86__compliance_entrada_lista.sql` (com `nome_normalizado` gerado/indexado e a `UNIQUE` funcional do Requisito 10.9), `V87__compliance_verificacao_sancao.sql`, `V88__compliance_sancoes_historico.sql` (append-only) e `V89__compliance_sancoes_arquivo.sql`, todas com RLS `ENABLE`/`FORCE`, política de isolamento e grants `eip_app`
    - _Requirements: 20.3, 20.4, 20.5, 10.1, 10.9, 11.6_

  - [x] 1.6 Criar V90 e V91 (layout, colunas, compartilhamento e Widget com métrica)
    - Criar `V90__bi_dashboard_layout.sql` estendendo `dashboard` com `colunas` (padrão `2`) e `compartilhado` (padrão `false`), sem editar a V14
    - Criar `V91__bi_dashboard_widget_metrica.sql` estendendo `dashboard_widget` com `metric_code`, `posicao`, `largura`, `parametros jsonb`, ampliando o `CHECK` de `tipo` para os 6 valores do vocabulário
    - _Requirements: 16.1, 16.2, 20.3, 20.4_

  - [x] 1.7 Definir os vocabulários únicos novos como enums Java
    - Criar `RegulamentacaoCategoria`, `RegulamentacaoTipo`, `RegulamentacaoStatus`, `Criticidade` (reaproveitar `Risco` existente onde aplicável); `TipoScreening`, `TipoEntidadePessoa`, `Resolucao` (`StatusEfetivoScreening` reaproveita a derivação já existente no domínio); `TipoEntidadeSancao`, `StatusVerificacaoSancao`, `OrigemLista`; `TipoWidgetBi` (os 6 valores do vocabulário de Widget)
    - _Requirements: 20.6, 20.7, 2.4, 8.10, 12.13_

  - [x] 1.8 Criar `RegulamentacaoIndicadoresPort` e `SancoesIndicadoresPort` em `compliance.api`
    - Declarar as interfaces (sem implementação ainda) com os records de retorno descritos no design, para uso pelo `bi` e pelo dashboard principal
    - _Requirements: 13.6, 27.6_

  - [x] 1.9 Criar `FinanceIndicadoresPort` em `finance.api`
    - Declarar a interface que expõe `PagamentoService.resumo` (Contas a Receber / Pagamentos Pendentes) e implementá-la sobre o `GerenciarPagamentosUseCase` existente, sem o `bi` acessar `Pagamento` diretamente
    - _Requirements: 14.2, 14.3_

  - [x] 1.10 Estender a regra ArchUnit de `compliance` e criar a regra de `bi`
    - Adicionar `finance` à lista de módulos guardados por `complianceUsesOtherModulesOnlyThroughApiPorts`
    - Criar `biUsesOtherModulesOnlyThroughApiPorts`, restringindo `bi` a `export`, `logistics`, `finance`, `integration` e `compliance` pelas portas `api`, no padrão da regra de `logistics`
    - _Requirements: 27.6, 27.7_

  - [x] 1.11 Adicionar `ComplianceInsightKind.REGULAMENTACAO` e `.SANCAO`
    - Estender o enum existente sem alterar `LICENCA`; confirmar que `ComplianceAiService`/`ComplianceAiGuard` funcionam sem alteração de contrato para os novos tipos
    - _Requirements: 26.1, 26.5_

  - [ ]* 1.12 Escrever teste de propriedade (jqwik) para round-trip de layout de dashboard
    - **Property 9: Round-trip do layout JSON de dashboard**
    - **Validates: Requirements 16.3**

  - [x] 1.13 Estender `scripts/check-no-mocks.mjs` para as cinco telas novas
    - Adicionar `components/compliance/regulamentacoes`, `components/compliance/due-diligence`, `components/compliance/sancoes`, `components/compliance/dialogs` (diálogos `nova-screening-dialog`, `resolucao-dialog`, `regulamentacao-detail-dialog`), `components/dashboards/dashboards-criar` e `components/dashboards/meus-dashboards` à lista de diretórios varridos
    - _Requirements: 19.9_

- [x] 2. Checkpoint - Fundações compartilhadas
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 3. Tela Regulamentações
  - [x] 3.1 Implementar `MotorRegulatorio.calcularStatusEfetivo` e `calcularKpis`
    - Implementar as Fórmulas R1 e R2 em `compliance.domain.regulamentacao.MotorRegulatorio`, função pura com `Data_Consulta` como parâmetro
    - _Requirements: 1.3, 1.4, 1.6, 1.7, 1.8, 1.9, 2.13_

  - [ ]* 3.2 Escrever teste de propriedade (jqwik) para status efetivo e invariante de KPIs
    - **Property 1: Status efetivo da Regulamentacao e invariante de KPIs**
    - **Validates: Requirements 1.3, 2.13, 30.2**

  - [x] 3.3 Implementar `MotorRegulatorio.calcularMotorImpacto`
    - Implementar a Fórmula R3 (critério de afetação por país/NCM/produto/vigência e classificação de cobertura de exigência), recebendo as listas já carregadas de exportações, embarques, licenças e certificados
    - _Requirements: 4.2, 4.3, 4.4, 4.6_

  - [ ]* 3.4 Escrever teste de propriedade (jqwik) para o Motor_Impacto
    - **Property 3: Motor_Impacto é determinístico e respeita o critério de afetação**
    - **Validates: Requirements 4.2, 4.3, 4.8**

  - [-] 3.5 Implementar `MotorRegulatorio.calcularMatrizPaisProduto`
    - Implementar a Fórmula R4 (permitido, certificados, licenças, risco, compliance por par país×produto), incluindo o caso Sem_Dados sem regra cadastrada
    - _Requirements: 5.1, 5.2, 5.3, 5.4, 5.5, 5.6, 5.9_

  - [ ]* 3.6 Escrever teste de propriedade (jqwik) para a classificação da matriz
    - **Property 4: Classificação da Matriz País × Produto**
    - **Validates: Requirements 5.2, 5.5, 5.6**

  - [~] 3.7 Criar os DTOs de Regulamentacao em `camelCase` e reescrever `src/types/regulamentacoes.ts`
    - Criar `RegulamentacaoDTO`, `RegulamentacaoKpisDTO`, `MatrizPaisProdutoLinhaDTO`, `MotorImpactoResultadoDTO` com nomes idênticos aos tipos TS do design
    - Reescrever `src/types/regulamentacoes.ts` com os tipos do design, removendo os vocabulários em inglês/com acento divergentes
    - _Requirements: 20.1, 19.6, 19.7_

  - [~] 3.8 Backend: gerar o snapshot das chaves JSON dos DTOs de Regulamentacao
    - Teste que serializa os DTOs de Regulamentacao com todos os campos preenchidos e grava `backend/src/test/resources/contract/regulamentacoes-keys.json`, no molde de `LicencaDtoKeysContractTest`
    - _Requirements: 20.2_

  - [~] 3.9 Frontend: checar as chaves do backend contra os tipos TS de Regulamentacao
    - Teste Karma (`regulamentacoes-keys.contract.spec.ts`) que lê o snapshot e compara com `satisfies Record<keyof Regulamentacao..., true>` para cada tipo, no molde de `licencas-keys.contract.spec.ts`
    - _Requirements: 20.2_

  - [ ]* 3.10 Escrever teste de propriedade (jqwik) para ida e volta de serialização de `RegulamentacaoDTO`
    - **Property 15: Ida e volta de serialização de DTO** (parte de Regulamentacao)
    - **Validates: Requirements 20.8**

  - [~] 3.11 Publicar `docs/regulamentacoes-contract.md`
    - Endpoints, ação de RBAC, DTOs, vocabulários, Fórmulas R1–R4, formato do CSV/PDF e regras de erro
    - _Requirements: 20.6_

  - [~] 3.12 Implementar `RegulamentacoesBffController` e `RegulamentacaoApplicationService`: cadastro
    - `POST /bff/compliance/regulamentacoes` com validação dos campos obrigatórios, unicidade (país, órgão, número oficial), URL `http`/`https`, `version` inicial e gravação em `Historico_Alteracoes`
    - _Requirements: 2.1, 2.6, 2.7, 2.8, 2.9_

  - [~] 3.13 Implementar a edição com concorrência otimista
    - `PUT /{id}` com `version`, HTTP 409 em divergência, gravação de cada campo alterado (valor anterior/novo) no Historico_Alteracoes
    - _Requirements: 2.10, 2.11_

  - [~] 3.14 Implementar `GET /bff/compliance/regulamentacoes` (lista, filtros e KPIs)
    - Filtros Buscar/Categoria/Tipo/Status/País/Produto com E lógico, busca sem acento/caixa, paginação 20/100 ordenada por vigência decrescente; `GET /kpis` pelo `MotorRegulatorio`
    - _Requirements: 3.1, 3.2, 3.3, 1.2_

  - [~] 3.15 Implementar `GET /{id}` (detalhe) e o estado vazio da lista
    - Detalhe com histórico, produtos/NCM afetados, operações afetadas (Motor_Impacto) e anexos; `Sem_Dados` nos KPIs sem dado real
    - _Requirements: 3.5, 3.6, 1.10_

  - [~] 3.16 Implementar `GET /matriz` (Matriz_Pais_Produto)
    - Endpoint paginado com filtros País/Produto, devolvendo as referências de origem de cada linha
    - _Requirements: 5.1, 5.7, 5.9, 5.10_

  - [~] 3.17 Implementar `POST /{id}/analisar-impacto` e o impacto consolidado
    - Executa o `MotorImpactoService` (carrega dados reais e chama `MotorRegulatorio.calcularMotorImpacto`); sem Regulamentacao selecionada, consolida sobre todas as ativas; grava no Historico_Alteracoes
    - _Requirements: 4.1, 4.5, 4.9_

  - [~] 3.18 Ligar `ComplianceAiService` ao resumo de impacto
    - `AnaliseImpactoService` chama `ComplianceAiService.generate` com `ComplianceInsightKind.REGULAMENTACAO`, só com os dados já calculados pelo Motor_Impacto
    - _Requirements: 4.7, 26.2, 26.4_

  - [~] 3.19 Implementar upload de PDF da Regulamentacao com sugestão de OCR
    - `POST /{id}/anexos` grava no Servico_Armazenamento; `Servico_OCR` extrai título/número/órgão/datas como sugestão, sem gravar sem confirmação do usuário; `Nao_Configurado` fora do profile `cloud`
    - _Requirements: 25.1, 25.2, 25.3, 25.4_

  - [~] 3.20 Implementar `GET /relatorio.pdf`
    - PDF no servidor com KPIs, Matriz_Pais_Produto e lista, com os filtros em vigor e a Data_Consulta, reaproveitando o padrão de `LicencaPdfRenderer`
    - _Requirements: 29.1_

  - [~] 3.21 Frontend: `regulamentacoes-http.service.ts`
    - Implementar todos os métodos consumidos pela tela (KPIs, lista, detalhe, matriz, cadastro, analisar impacto, PDF) sobre o Contrato_DTO, no padrão de `licencas-http.service.ts`
    - _Requirements: 19.2_

  - [~] 3.22 Frontend: `regulamentacoes.component.ts` — trocar o serviço de dados
    - Substituir `RegulamentacoesMockService` por `RegulamentacoesHttpService`; remover os snackbars simulados de "Nova Regulamentação"/"Analisar Impacto"/"Exportar PDF"; ligar os botões aos métodos reais
    - _Requirements: 19.1, 19.5_

  - [~] 3.23 Frontend: diálogo de cadastro de Regulamentacao
    - Criar o diálogo com os campos do Requisito 2.1 em grade 2/1 colunas, `Combo_Referencia` para país/órgão/produtos/NCM, `Campo_Data` para as três datas, validação de URL e do intervalo de vigência
    - _Requirements: 2.1, 2.2, 2.5, 21.2, 23.1, 23.6_

  - [~] 3.24 Frontend: `regulamentacao-detail-dialog` — matriz, impacto e histórico
    - Exibir detalhe, linha do tempo, Matriz_Pais_Produto com filtros País/Produto em `Combo_Referencia`, painel de impacto com links para cada registro afetado, e "Sugestão da IA" separada dos dados calculados
    - _Requirements: 3.7, 5.7, 5.10, 4.10, 26.4_

  - [~] 3.25 Frontend: remover `RegulamentacoesMockService` e confirmar ausência de mocks
    - Excluir `src/services/regulamentacoesMockService.ts` e importações restantes; executar `lint:mocks`
    - _Requirements: 19.1, 19.3_

- [~] 4. Checkpoint - Tela Regulamentações
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 5. Tela Due Diligence
  - [x] 5.1 Implementar `MotorScreening.calcularStatusEfetivo`, `calcularRisco` e `calcularSla`
    - Implementar a Fórmula R5 em `compliance.domain.motor` (evolução do pacote existente), incluindo a precedência completa e o cálculo de `prazoSla` a partir do SLA configurável por tipo
    - _Requirements: 8.1, 8.2, 7.8_

  - [ ]* 5.2 Escrever teste de propriedade (jqwik) para status efetivo, risco e SLA do Screening
    - **Property 5: Status efetivo, risco e SLA do Screening (idempotência e determinismo)**
    - **Validates: Requirements 8.1, 8.7**

  - [x] 5.3 Implementar `MotorScreening.calcularKpis`
    - KPIs Total/Pendentes/Sinalizados/Concluídos/Expirados/Tempo Médio Resolução, com o invariante de soma e `Sem_Dados` sem screening concluído
    - _Requirements: 6.1, 6.2, 6.3_

  - [ ]* 5.4 Escrever teste de propriedade (jqwik) para o invariante de soma dos KPIs de Screening
    - **Property 2: Invariante de soma de KPIs por domínio (Screening e Dashboards)** (parte de Screening)
    - **Validates: Requirements 6.2, 30.2**

  - [~] 5.5 Criar os DTOs de Screening em `camelCase` e reescrever `src/types/due-diligence.ts`
    - Criar `ScreeningDTO`, `ScreeningKpisDTO` com nomes idênticos aos tipos TS do design; migrar o vocabulário para português (`PENDENTE`, `EM_ANALISE`, `CONCLUIDO`, `SINALIZADO`, `EXPIRADO`, `PESSOA`, `EMPRESA`, `PEP`, `KYC`, `AML`, `SANCOES`)
    - _Requirements: 8.10, 19.6_

  - [~] 5.6 Backend: gerar o snapshot das chaves JSON dos DTOs de Screening
    - Teste que serializa `ScreeningDTO`/`ScreeningKpisDTO` com todos os campos preenchidos e grava `backend/src/test/resources/contract/due-diligence-keys.json`
    - _Requirements: 20.2_

  - [~] 5.7 Frontend: checar as chaves do backend contra os tipos TS de Screening
    - Teste Karma (`due-diligence-keys.contract.spec.ts`) no molde de `licencas-keys.contract.spec.ts`
    - _Requirements: 20.2_

  - [~] 5.8 Publicar `docs/due-diligence-contract.md`
    - Endpoints, DTOs, vocabulário único, Fórmula R5, SLA padrão por tipo, regras de erro
    - _Requirements: 20.6_

  - [~] 5.9 Implementar `GET /bff/compliance/screening` (lista, filtros, abas, KPIs)
    - Filtros Buscar/Tipo Screening/Nível de Risco com E lógico, abas Pendentes/Concluídos/Sinalizados/Expirados, paginação 20/100 ordenada por criação decrescente; `GET /kpis`
    - _Requirements: 6.1, 6.4, 6.5, 6.6, 6.7, 6.8, 6.9_

  - [~] 5.10 Implementar `POST /bff/compliance/screening` (Nova Screening)
    - Validação de CPF/CNPJ/Tax ID, atribuição de analista, `createdAt`/`prazoSla`, HTTP 409 para screening em aberto duplicado, gravação no Historico_Alteracoes
    - _Requirements: 7.6, 7.7, 7.8, 7.9, 7.10, 7.11_

  - [ ]* 5.11 Escrever teste de propriedade (jqwik) para rejeição de screening duplicado em aberto
    - **Property 12: Filtro nunca aumenta o resultado (metamórfica)** — caso de borda de unicidade coberto como teste de exemplo, não propriedade; mover para a tarefa 5.10 como teste de unidade
    - _Requirements: 7.9_
    - Nota: esta sub-tarefa é substituída por um teste de unidade dentro da 5.10; mantida aqui apenas como lembrete de cobertura, sem artefato próprio.

  - [~] 5.12 Implementar `POST /{id}/resolucao` (Resolução de Screening)
    - `APROVAR`/`REJEITAR`/`ESCALAR`, justificativa com mínimo de 20 caracteres após trim, concorrência otimista, HTTP 409 em screening já concluído, gravação no Historico_Alteracoes
    - _Requirements: 9.2, 9.3, 9.4, 9.5, 9.7, 9.9_

  - [~] 5.13 Implementar upload de evidência de resolução
    - `POST /{id}/resolucao/evidencia` grava no Servico_Armazenamento e vincula a URI ao registro
    - _Requirements: 9.8_

  - [~] 5.14 Implementar `GET /relatorio.csv` de Due Diligence
    - CSV no servidor com os filtros e a aba em vigor, sem limitar à página, BOM UTF-8, separador `;`, prefixo de apóstrofo em célula perigosa
    - _Requirements: 6.11, 29.2, 29.5, 29.6_

  - [ ]* 5.15 Escrever teste de propriedade (jqwik) para escape de injeção de fórmula no CSV de Due Diligence
    - **Property 13: Escape de injeção de fórmula no CSV** (parte de Due Diligence)
    - **Validates: Requirements 29.6, 30.9**

  - [~] 5.16 Frontend: `due-diligence-http.service.ts`
    - Implementar todos os métodos consumidos pela tela (KPIs, lista por aba, Nova Screening, Resolução, CSV) sobre o Contrato_DTO
    - _Requirements: 19.2_

  - [~] 5.17 Frontend: `due-diligence.component.ts` — trocar o serviço de dados
    - Substituir `DueDiligenceMockService` por `DueDiligenceHttpService`; CSV passa a ser baixado do servidor, removendo o uso de `ExportService` nesta tela
    - _Requirements: 19.1, 29.10_

  - [~] 5.18 Frontend: `nova-screening-dialog.component.ts`
    - Campos do Requisito 7.1 com `Combo_Referencia` para Nome da Entidade/País, preenchimento automático ao escolher entidade cadastrada, opção "Entidade não cadastrada", Tax ID/CPF/CNPJ como `Campo_Mascarado` conforme o país
    - _Requirements: 7.1, 7.2, 7.3, 7.4, 7.5, 21.3_

  - [~] 5.19 Frontend: `resolucao-dialog.component.ts`
    - Resumo do screening, Verificacao_Sancao encontradas, campo de resolução e justificativa com contador de caracteres e mensagem de erro
    - _Requirements: 9.1, 9.2_

  - [~] 5.20 Frontend: remover `DueDiligenceMockService` e confirmar ausência de mocks
    - Excluir `src/services/dueDiligenceMockService.ts` e importações restantes; executar `lint:mocks`
    - _Requirements: 19.1, 19.3_

- [~] 6. Checkpoint - Tela Due Diligence
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 7. Tela Sanções
  - [x] 7.1 Implementar `MotorCorrespondencia.normalizar` e `similaridade`
    - Normalização de nome (minúsculas, sem acento, sem pontuação, formas jurídicas removidas) e similaridade por Jaro-Winkler, puro e determinístico
    - _Requirements: 11.1, 11.2_

  - [ ]* 7.2 Escrever teste de propriedade (jqwik) para normalização e simetria da similaridade
    - **Property 6: Normalização e simetria da similaridade do Motor_Correspondencia**
    - **Validates: Requirements 11.9, 11.10**

  - [x] 7.3 Implementar `MotorCorrespondencia.verificar`
    - Gera `Verificacao_Sancao` por limiar de similaridade ou identificador igual (confiança 100%), preservando `FALSO_POSITIVO` para o mesmo par (entidade, Entrada_Lista) inalterada
    - _Requirements: 11.3, 11.4, 11.5, 11.11, 11.12_

  - [ ]* 7.4 Escrever teste de propriedade (jqwik) para persistência de Falso_Positivo
    - **Property 7: Persistência de Falso_Positivo entre re-verificações**
    - **Validates: Requirements 11.11**

  - [x] 7.5 Implementar `ImportadorSancoes` e `PrinterSancoes`
    - Parser do CSV de lista de sanções no layout documentado e pretty printer correspondente, com rejeição de linha inválida reportando número e motivo
    - _Requirements: 10.2, 10.7, 10.8_

  - [ ]* 7.6 Escrever teste de propriedade (jqwik) para round-trip do parser/printer de sanções
    - **Property 8: Round-trip do parser/printer de lista de sanções**
    - **Validates: Requirements 10.6**

  - [-] 7.7 Criar os DTOs de Sanções em `camelCase` e reescrever `src/types/sancoes.ts`
    - Criar `ListaSancoesDTO`, `VerificacaoSancaoDTO`, `SancoesKpisDTO`; remover `BR_COAF` e os demais valores sem fonte real do vocabulário
    - _Requirements: 12.13, 19.6_

  - [~] 7.8 Backend: gerar o snapshot das chaves JSON dos DTOs de Sanções
    - Teste que serializa os DTOs de Sanções com todos os campos preenchidos e grava `backend/src/test/resources/contract/sancoes-keys.json`
    - _Requirements: 20.2_

  - [~] 7.9 Frontend: checar as chaves do backend contra os tipos TS de Sanções
    - Teste Karma (`sancoes-keys.contract.spec.ts`) no molde de `licencas-keys.contract.spec.ts`
    - _Requirements: 20.2_

  - [ ]* 7.10 Escrever teste de propriedade (jqwik) para ida e volta de serialização de `VerificacaoSancaoDTO`
    - **Property 15: Ida e volta de serialização de DTO** (parte de Sanções)
    - **Validates: Requirements 20.8**

  - [~] 7.11 Publicar `docs/sancoes-contract.md`
    - Endpoints, DTOs, layout do CSV de importação, limiar de similaridade padrão, vocabulário, limite de tamanho de arquivo/resposta, regras de erro
    - _Requirements: 20.6_

  - [~] 7.12 Implementar `SancoesBffController`: cadastro e importação de listas
    - `POST /bff/compliance/sancoes/listas` (cadastro) e `POST /{id}/importar` (upload CSV, grava original no Servico_Armazenamento, aplica o Importador_Sancoes); HTTP 413 acima do tamanho máximo
    - _Requirements: 10.1, 10.2, 10.10, 10.11_

  - [~] 7.13 Implementar a leitura de Fonte_Oficial_Configurada
    - `SancoesApplicationService` consulta a URL configurada somente por GET, com validação de HTTPS e bloqueio de host de rede privada/loopback, antes de abrir a conexão
    - _Requirements: 10.3, 24.5, 24.6_

  - [~] 7.14 Implementar `GET /bff/compliance/sancoes` (KPIs, filtros, tabela)
    - KPIs Entidades Monitoradas/Matches Encontrados/Listas Ativas/Última Verificação; filtros Buscar/Lista/Status/Tipo Entidade; paginação 20/100; `Nao_Configurado` sem nenhuma Lista_Sancoes
    - _Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.6, 10.4_

  - [~] 7.15 Implementar `POST /nova-verificacao` e `POST /{id}/reverificar`
    - Executa `MotorCorrespondencia.verificar`, grava `Verificacao_Sancao` com data, mantém histórico das anteriores
    - _Requirements: 11.6, 11.7, 11.8_

  - [~] 7.16 Implementar `GET /{id}` (Ver detalhes) e a decisão do analista
    - Detalhe com Entrada_Lista de origem, histórico de verificações e decisões; `PUT /{id}/decisao` para `EM_ANALISE`/`MATCH_CONFIRMADO`/`FALSO_POSITIVO` com justificativa mínima de 20 caracteres
    - _Requirements: 12.7, 11.13_

  - [~] 7.17 Ligar o risco do Screening ao resultado da decisão de Sanções
    - `MotorScreening` reclassifica o risco do Screening vinculado para `CRITICO` em `MATCH_CONFIRMADO`, e recalcula sem o match descartado em `FALSO_POSITIVO`
    - _Requirements: 13.3, 13.4_

  - [~] 7.18 Implementar `SancoesIndicadoresPort`
    - Expor contagens de Matches Encontrados e entidades com `MATCH_CONFIRMADO` para uso por dashboards e pelo Motor_Compliance
    - _Requirements: 13.6_

  - [ ]* 7.19 Escrever teste de propriedade (jqwik) para consistência entre Sanções e Due Diligence
    - **Property 11: Consistência entre as cinco telas e as Funcoes_Canonicas** (parte Sanções × Due Diligence)
    - **Validates: Requirements 13.2**

  - [~] 7.20 Ligar `ComplianceAiService` ao resumo de matches e implementar auto-refresh
    - Resumo de matches com `ComplianceInsightKind.SANCAO`; indicador "Auto-refresh ativo" na tela com o intervalo documentado no contrato
    - _Requirements: 12.8, 12.9, 26.2_

  - [~] 7.21 Implementar `GET /relatorio.csv` e `GET /relatorio.pdf` de Sanções
    - Arquivos no servidor com os filtros em vigor, BOM UTF-8, separador `;`, prefixo de apóstrofo em célula perigosa, no padrão de `LicencaPdfRenderer`
    - _Requirements: 29.3, 29.5, 29.6_

  - [ ]* 7.22 Escrever teste de propriedade (jqwik) para escape de injeção de fórmula no CSV de Sanções
    - **Property 13: Escape de injeção de fórmula no CSV** (parte de Sanções)
    - **Validates: Requirements 29.6, 30.9**

  - [~] 7.23 Frontend: `sancoes-http.service.ts`
    - Implementar todos os métodos consumidos pela tela (listas, importação, nova verificação, re-verificação, detalhe, decisão, KPIs, CSV, PDF)
    - _Requirements: 19.2_

  - [~] 7.24 Frontend: `sancoes.component.ts` — trocar o serviço de dados
    - Substituir `SancoesMockService` por `SancoesHttpService`; remover os snackbars simulados de "Nova Verificação"/"Re-verificar"/"Ver detalhes"; CSV/PDF do servidor
    - _Requirements: 19.1, 19.5, 29.10_

  - [~] 7.25 Frontend: diálogo "Nova Verificação" com `Combo_Referencia` e `taxid`
    - Entidade/País/Tipo de Entidade/Lista(s), opção "Entidade não cadastrada" com documento mascarado; aplica `appMask="taxid"` quando o país não é Brasil
    - _Requirements: 11.6, 21.4, 22.3_

  - [~] 7.26 Frontend: remover `SancoesMockService` e confirmar ausência de mocks
    - Excluir `src/services/sancoesMockService.ts` e importações restantes; executar `lint:mocks`
    - _Requirements: 19.1, 19.3_

- [~] 8. Checkpoint - Tela Sanções
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 9. Dashboards (Criar Dashboard Personalizado + Meus Dashboards)
  - [x] 9.1 Implementar `MetricaCatalogService` (Catalogo_Metricas)
    - Definir o catálogo fechado (Exportações, Financeiro, Logística, Rentabilidade, Contas a Receber, Pagamentos Pendentes, Câmbio) mapeando cada `metricCode` para a Função_Canonica de origem; HTTP 422 para `metricCode` fora do catálogo
    - _Requirements: 14.1, 14.2, 14.3, 14.5_

  - [x] 9.2 Implementar `WidgetDataService.dados`
    - Resolve `metricCode` + parâmetros para a chamada real (`DashboardAnalyticsService`, `MotorIndicadoresService.calcularCustoPorTonelada`, `RentabilidadeService`, `FinanceIndicadoresPort`, `PtaxLookupApi`), sem SQL dinâmico; `Sem_Dados` quando a métrica não tem dado no período; `variacaoPercentual` só com valor anterior existente e diferente de zero
    - _Requirements: 14.4, 14.6, 14.7, 14.8_

  - [ ]* 9.3 Escrever teste de propriedade (jqwik) para consistência do Catalogo_Metricas
    - **Property 10: Consistência do Catalogo_Metricas com a Função_Canonica de origem**
    - **Validates: Requirements 14.3, 14.10**

  - [-] 9.4 Implementar o Widget do tipo `MAPA`
    - Valores por país de destino a partir da mesma agregação do `DashboardAnalyticsService`; `Sem_Dados` sem exportação no período
    - _Requirements: 14.9_

  - [~] 9.5 Criar os DTOs de Dashboard/Widget em `camelCase` e criar `src/types/dashboards.ts`
    - Criar `DashboardDTO`, `WidgetDTO`, `MetricaCatalogoDTO`, `WidgetDadoDTO`, `DashboardsKpisDTO`; criar `src/types/dashboards.ts` conforme o design (arquivo novo, não existia um tipo único antes)
    - _Requirements: 20.1, 19.6_

  - [~] 9.6 Backend: gerar o snapshot das chaves JSON dos DTOs de Dashboard
    - Teste que serializa os DTOs de Dashboard com todos os campos preenchidos e grava `backend/src/test/resources/contract/dashboards-keys.json`
    - _Requirements: 20.2_

  - [~] 9.7 Frontend: checar as chaves do backend contra os tipos TS de Dashboard
    - Teste Karma (`dashboards-keys.contract.spec.ts`) no molde de `licencas-keys.contract.spec.ts`
    - _Requirements: 20.2_

  - [ ]* 9.8 Escrever teste de propriedade (jqwik) para ida e volta de serialização de `DashboardDTO`/`WidgetDTO`
    - **Property 15: Ida e volta de serialização de DTO** (parte de Dashboard)
    - **Validates: Requirements 20.8**

  - [~] 9.9 Publicar `docs/dashboards-contract.md`
    - Endpoints, DTOs, Catalogo_Metricas completo (código, grupo, unidade, parâmetros, tipos compatíveis), esquema versionado do layout, limite de Widgets por dashboard, regras de erro
    - _Requirements: 20.6_

  - [~] 9.10 Implementar `GET /bff/bi/metricas`
    - Expõe o Catalogo_Metricas (código, grupo, rótulo, unidade, tipos compatíveis, parâmetros), marcando `semFonteReal = false` só para as métricas confirmadas no design (Requisito 14.2)
    - _Requirements: 14.1_

  - [~] 9.11 Estender `DashboardBffController`: cadastro com Widgets e colunas
    - `POST`/`PUT` aceitando `colunas` (1/2/3), lista de Widgets com `metricCode`/posição/largura/parâmetros; HTTP 422 para dashboard sem Widget, nome vazio/>100 caracteres, Widgets acima do limite; HTTP 409 para nome duplicado por usuário
    - _Requirements: 15.9, 15.10, 15.11, 15.12, 15.13, 16.1, 16.2_

  - [ ]* 9.12 Escrever teste de propriedade (jqwik) para invariante de soma de Widgets de Meus Dashboards
    - **Property 2: Invariante de soma de KPIs por domínio (Screening e Dashboards)** (parte de Dashboards)
    - **Validates: Requirements 17.2, 17.10, 30.2**

  - [~] 9.13 Implementar `GET /{id}/widgets/{widgetId}/dados`
    - Chama `WidgetDataService.dados` com o período e os filtros do Widget, devolvendo `WidgetDadoDTO`
    - _Requirements: 14.4, 15.7_

  - [~] 9.14 Implementar compartilhamento e concorrência otimista de Dashboard
    - `POST /{id}/compartilhar` e `/descompartilhar`; leitura por qualquer usuário do Tenant com `dashboards/meus` `view` enquanto compartilhado; edição/exclusão só pelo dono ou administrador; HTTP 409 em `version` divergente
    - _Requirements: 16.4, 16.5, 16.6, 16.7, 16.9_

  - [~] 9.15 Implementar `GET /bff/bi/dashboards` (Meus Dashboards): KPIs e lista
    - KPIs Total Dashboards/Total Widgets/Compartilhados/Último Update; paginação 20/100 ordenada por atualização decrescente
    - _Requirements: 17.1, 17.2, 17.9_

  - [~] 9.16 Implementar `DELETE /{id}` e `GET /relatorio.csv` de Meus Dashboards
    - Exclusão com gravação no Historico_Alteracoes; CSV com nome/descrição/Widgets/colunas/compartilhado/atualização, BOM UTF-8, separador `;`, prefixo de apóstrofo em célula perigosa
    - _Requirements: 17.7, 29.4, 29.5, 29.6_

  - [ ]* 9.17 Escrever teste de propriedade (jqwik) para escape de injeção de fórmula no CSV de Dashboards
    - **Property 13: Escape de injeção de fórmula no CSV** (parte de Dashboards)
    - **Validates: Requirements 29.6, 30.9**

  - [~] 9.18 Frontend: `dashboards-http.service.ts`
    - Implementar todos os métodos consumidos pelas duas telas (catálogo de métricas, CRUD de dashboard, dados de Widget, compartilhar, CSV), estendendo o padrão de `dashboard-http.service.ts` existente
    - _Requirements: 19.2_

  - [~] 9.19 Frontend: `dashboards-criar.component.ts` — construtor sobre dados reais
    - Remover o template inline com valores fixos ("R$ 2.4M", "+15.2%", tabela Soja/Milho/Café); paleta de componentes e fontes de dados a partir de `GET /bff/bi/metricas`; geração de id de Widget pelo servidor (sem `Math.random()`)
    - _Requirements: 15.1, 15.2, 15.8, 15.14_

  - [~] 9.20 Frontend: configuração de Widget e templates
    - Título/métrica/período/filtros de país-produto-cliente em `Combo_Referencia`/`Campo_Data`; remover/reordenar Widgets; aplicar Template_Dashboard com confirmação quando já há Widgets
    - _Requirements: 15.3, 15.4, 15.5, 15.6, 21.5_

  - [~] 9.21 Frontend: "Visualizar" e "Salvar" do construtor
    - Exibe cada Widget com os dados reais e `Sem_Dados` quando aplicável; "Salvar" navega para Meus Dashboards; confirmação ao saída com alterações não salvas
    - _Requirements: 15.7, 15.9, 15.16_

  - [~] 9.22 Frontend: `meus-dashboards.component.ts` — trocar o serviço de dados
    - Substituir `DashboardBuilderMockService` por `DashboardsHttpService`; cards com nome/descrição/Widgets/colunas/atualização/chip "Compartilhado"; confirmação de exclusão com o nome do dashboard
    - _Requirements: 19.1, 17.4, 17.5, 17.6_

  - [~] 9.23 Frontend: diálogo "Novo Dashboard" e preview real
    - Nome/descrição/Layout com preview visual; ao confirmar, abre a Tela_Dashboards_Criar para edição; preview do dashboard selecionado remove os valores fixos atuais ("Contas a Receber R$ 8.2M" etc.) e usa só Widgets persistidos
    - _Requirements: 18.1, 18.2, 18.3, 18.4, 18.5, 18.6_

  - [~] 9.24 Frontend: remover `DashboardBuilderMockService` e confirmar ausência de mocks
    - Excluir `src/services/dashboardBuilderMockService.ts` e importações restantes; confirmar que `dashboard-http.service.ts` (Dashboard Principal) não é afetado; executar `lint:mocks`
    - _Requirements: 19.1, 19.3_

- [~] 10. Checkpoint - Dashboards
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 11. Integração final
  - [~] 11.1 Ligar o dashboard principal aos indicadores novos
    - Dashboard principal passa a consumir `RegulamentacaoIndicadoresPort` e `SancoesIndicadoresPort` para regulamentações ativas/não conformidades/matches, sem alterar o contrato de `ComplianceAlertCountPort`
    - _Requirements: 27.1, 27.6_

  - [ ]* 11.2 Escrever teste de propriedade (jqwik) para consistência entre Regulamentações/Dashboards e as Funcoes_Canonicas
    - **Property 11: Consistência entre as cinco telas e as Funcoes_Canonicas** (parte Regulamentações × licenças/certificados e Dashboards × Dashboard Principal/Embarques)
    - **Validates: Requirements 27.2, 27.3, 27.4**

  - [ ]* 11.3 Escrever teste de propriedade (jqwik) para filtros metamórficos
    - **Property 12: Filtro nunca aumenta o resultado (metamórfica)**
    - Parametrizar sobre lista de Regulamentacao, Screening e Verificacao_Sancao
    - **Validates: Requirements 30.5**

  - [~] 11.4 Frontend: aplicar o tipo `taxid` ao `InputMaskDirective`
    - Estender `MaskType` com `'taxid'`, aceitando 4 a 30 caracteres alfanuméricos/hífen/ponto/barra, convertendo para maiúsculas e descartando os demais caracteres
    - _Requirements: 22.2_

  - [ ]* 11.5 Escrever teste de propriedade (jqwik/fast-check) para ida e volta e idempotência da máscara `taxid`
    - **Property 14: Ida e volta e idempotência da máscara de Tax ID**
    - **Validates: Requirements 22.2, 22.6, 30.7**

  - [~] 11.6 Backend: validar CPF/CNPJ/Tax ID no servidor
    - Repetir a validação de dígito verificador de CPF/CNPJ e o tamanho normalizado de Tax ID (4 a 30) no `ComplianceExceptionHandler`, persistindo documentos sem máscara
    - _Requirements: 22.4, 22.5, 22.7_

  - [~] 11.7 Frontend: aplicar `Campo_Mascarado`/`Campo_Data`/`Combo_Referencia` aos campos restantes
    - Telefone de analista/contato, datas de vigência/publicação/período de Widget, e os `Combo_Referencia` ainda pendentes das cinco telas (analista, cliente, produto em filtros de Widget)
    - _Requirements: 21.1, 21.3, 23.1, 23.2, 23.4_

  - [~] 11.8 Confirmar reaproveitamento das propriedades de máscara/data/busca normalizada já existentes
    - Teste de integração leve confirmando que `InputMaskDirective`, `date-utils.ts` e `ref-autocomplete` cobrem os novos campos das cinco telas sem alteração de comportamento, sem recriar as propriedades já existentes de CPF/CNPJ/telefone e de data `dd/MM/aaaa`
    - _Requirements: 21.6, 21.7, 23.3, 23.5_

  - [~] 11.9 Confirmar o uso somente leitura das integrações regulatórias
    - Revisão de código confirmando que nenhum endpoint desta feature chama Siscomex/MAPA/BACEN com método diferente de GET; adicionar o teste estático que falha a suíte se isso ocorrer
    - _Requirements: 24.1, 24.8_

  - [~] 11.10 Registrar consultas externas e publicar eventos de auditoria sensíveis
    - Cada consulta externa grava no Historico_Alteracoes/registro de consulta oficial (origem, data, resultado, sem credenciais); `AuditEventPublisherPort` publicado para resolução de screening, confirmação de match, importação de lista e exclusão de dashboard
    - _Requirements: 24.7, 28.7_

  - [~] 11.11 Confirmar RBAC e nomes de tela alinhados
    - Confirmar em código que `compliance/regulamentacoes`, `compliance/due-diligence`, `compliance/sancoes`, `dashboards/criar` e `dashboards/meus` seguem o mesmo critério de `AccessPolicyService` (papel + `mod.compliance`/módulo correspondente) e que `compliance/painel` continua concedendo acesso equivalente; atualizar `docs/rbac-guia-permissoes.md`
    - _Requirements: 28.1, 28.2, 28.3_

  - [ ]* 11.12 Escrever testes de integração do backend das cinco telas
    - RLS com PostgreSQL real e dois Tenants nas tabelas V78–V91; matriz RBAC (403) por ação; 404 para identificador de outro Tenant; consulta HTTPS a Fonte_Oficial_Configurada simulada cobrindo host de rede privada e timeout
    - _Requirements: 28.5, 24.5, 24.6_

  - [~] 11.13 Frontend: limpeza final dos mocks e consistência de flags
    - Confirmar que as cinco telas não dependem de nenhuma flag de ambiente; remover qualquer importação residual de `*MockService` fora das cinco telas que só elas usavam; confirmar que `exportacaoMockService.ts` e os demais `*MockService` usados por outras telas permanecem intactos
    - _Requirements: 19.1, 19.2, 19.3, 19.8_

  - [~] 11.14 Rodar `lint:mocks` no CI para as cinco telas
    - Confirmar no pipeline (`.github/workflows/ci.yml`) que `npm run lint:mocks` cobre os diretórios adicionados na tarefa 1.13 e falha a build em caso de regressão
    - _Requirements: 19.9_

  - [~] 11.15 Verificação final única (Docker): `mvn verify`, `ng build`, Karma
    - Executar `mvn verify` no `backend` (inclui testes de unidade, propriedade jqwik, ArchUnit e snapshots de chaves), `ng build` e a suíte Karma no frontend, confirmando que a imagem Docker do `backend/Dockerfile` e o build de produção do frontend concluem sem erro; nenhuma outra tarefa de implementação depende desta — é a validação final de tudo
    - _Requirements: 20.1 a 30.10 (verificação consolidada de todas as tarefas anteriores)_

- [~] 12. Checkpoint final - Ensure all tests pass
  - Ensure all tests pass, ask the user if questions arise.

## Notes

- Tarefas com `*` são sub-tarefas opcionais de **propriedade** (jqwik/fast-check) e são implementadas, porque validam `Motor_Regulatorio`, `Motor_Screening`, `Motor_Correspondencia`, o `WidgetDataService` e os parsers/validadores centrais do domínio. Não há sub-tarefas opcionais de teste de integração com banco nem de teste de componente neste plano, no mesmo critério das duas specs anteriores.
- A sub-tarefa 5.11 é uma nota de cobertura, não um teste de propriedade novo: a rejeição de screening duplicado é testada como exemplo dentro da tarefa 5.10, porque o comportamento esperado ("rejeitar quando já existe um em aberto") não varia com o input de forma que justifique 100 iterações.
- As checagens de chaves JSON (3.8/3.9, 5.6/5.7, 7.8/7.9, 9.6/9.7) não são opcionais, porque protegem o contrato entre backend e frontend, no mesmo critério das specs anteriores.
- Todo arquivo novo (`.java`, `.ts`, `.sql`, `.md`) é gravado em UTF-8 sem BOM. Isso não se aplica ao conteúdo dos arquivos CSV gerados em runtime pelas tarefas 5.14, 7.21 e 9.16, que usam UTF-8 **com** BOM por exigência do Requisito 29.5.
- Cada requisito é referenciado por tarefa para rastreabilidade; os checkpoints validam o trabalho de forma incremental.
- Testes de propriedade usam no mínimo 100 iterações e a tag `// Feature: compliance-dashboards-producao, Property {n}: {texto}`. Há exatamente um teste por propriedade do design.
- `dashboards-http.service.ts` (tarefa 9.18) estende o padrão já usado por `dashboard-http.service.ts` (Dashboard Principal); são serviços distintos para telas distintas, nenhum dos dois substitui o outro.
- Nenhuma tarefa escreve em Siscomex, MAPA ou BACEN; toda consulta regulatória desta feature é GET, incluindo a leitura de Fonte_Oficial_Configurada de sanções.
- A verificação final de Docker (tarefa 11.15) é a única tarefa de validação consolidada do plano; nenhuma tarefa anterior depende dela.

## Task Dependency Graph

```json
{
  "waves": [
    { "id": 0, "tasks": ["1.1", "1.2", "1.3", "1.5", "1.6", "1.7"] },
    { "id": 1, "tasks": ["1.4", "1.8", "1.9", "1.11", "1.13"] },
    { "id": 2, "tasks": ["1.10"] },
    { "id": 3, "tasks": ["1.12"] },
    { "id": 4, "tasks": ["2"] },
    { "id": 5, "tasks": ["3.1", "5.1", "7.1", "7.5", "9.1"] },
    { "id": 6, "tasks": ["3.2", "3.3", "5.2", "5.3", "7.2", "7.3", "7.6", "9.2"] },
    { "id": 7, "tasks": ["3.4", "3.5", "5.4", "7.4", "7.7", "9.3", "9.4"] },
    { "id": 8, "tasks": ["3.6", "3.7", "5.5", "7.8", "9.5"] },
    { "id": 9, "tasks": ["3.8", "3.11", "5.6", "7.9", "9.6"] },
    { "id": 10, "tasks": ["3.9", "3.10", "5.7", "5.8", "7.10", "7.11", "9.7", "9.8", "9.9"] },
    { "id": 11, "tasks": ["3.12", "5.9", "7.12", "9.10"] },
    { "id": 12, "tasks": ["3.13", "5.10", "7.13", "9.11"] },
    { "id": 13, "tasks": ["3.14", "5.11", "7.14", "9.12"] },
    { "id": 14, "tasks": ["3.15", "5.12", "7.15", "9.13"] },
    { "id": 15, "tasks": ["3.16", "5.13", "7.16", "9.14"] },
    { "id": 16, "tasks": ["3.17", "5.14", "7.17", "9.15"] },
    { "id": 17, "tasks": ["3.18", "5.15", "7.18", "9.16"] },
    { "id": 18, "tasks": ["3.19", "5.16", "7.19", "9.17"] },
    { "id": 19, "tasks": ["3.20", "5.17", "7.20", "9.18"] },
    { "id": 20, "tasks": ["3.21", "5.18", "7.21", "9.19"] },
    { "id": 21, "tasks": ["3.22", "5.19", "7.22", "9.20"] },
    { "id": 22, "tasks": ["3.23", "5.20", "7.23", "9.21"] },
    { "id": 23, "tasks": ["3.24", "7.24", "9.22"] },
    { "id": 24, "tasks": ["3.25", "7.25", "9.23"] },
    { "id": 25, "tasks": ["7.26", "9.24"] },
    { "id": 26, "tasks": ["4"] },
    { "id": 27, "tasks": ["6"] },
    { "id": 28, "tasks": ["8"] },
    { "id": 29, "tasks": ["10"] },
    { "id": 30, "tasks": ["11.1", "11.4", "11.6", "11.9"] },
    { "id": 31, "tasks": ["11.2", "11.3", "11.5", "11.7", "11.10", "11.11"] },
    { "id": 32, "tasks": ["11.8", "11.12", "11.13"] },
    { "id": 33, "tasks": ["11.14"] },
    { "id": 34, "tasks": ["11.15"] },
    { "id": 35, "tasks": ["12"] }
  ]
}
```

## Itens adicionados (Requisitos 31 a 33)

- [ ] 13. Console de IA e geradores
  - [ ] 13.1 Backend: `PreenchimentoIaService` (extração para sugestões de formulário) e endpoint `POST /bff/ai/forms/{formKind}/sugestoes` (Req 31)
  - [ ] 13.2 Frontend: componente `preencher-com-ia` reutilizável nos diálogos de cadastro (Req 31)
  - [ ] 13.3 V93: `tela_gerada` (tenant, RLS, versão) e `GeradorTelaService` com validação de esquema fechado (Req 32)
  - [ ] 13.4 Frontend: console do gerador de telas + 5 exemplos (Req 32)
  - [ ] 13.5 `GeradorDashboardService` sobre o Catalogo_Metricas + 5 exemplos no construtor (Req 33)

## Andamento (sessão de integração)

- Regulamentações, Due Diligence, Sanções, Criar Dashboard e Meus Dashboards integrados ao BFF real; `lint:mocks` OK para as cinco telas.
- Backend: `RegulamentacoesBffController`, `DueDiligenceBffController` (`/bff/compliance/due-diligence`), `SancoesBffController`, `MeusDashboardsBffController` (`/bff/bi`), V92 (histórico/evidências de screening e cache de IA de sanções), métricas COMPLIANCE no catálogo, OCR `REGULAMENTACAO`.
- 13.1/13.2 (Preencher com IA): componente `app-preencher-com-ia` e endpoint em Regulamentações. Falta ligar nas demais telas de cadastro do EIP.
- 13.5 (gerador de dashboards + 5 exemplos): feito.
- 13.3/13.4 (gerador de telas por tenant): feito. Módulo `construtor` (V93, `/bff/construtor`, 5 modelos), telas nova-tela, minhas-telas, templates e `construtor/tela/:id` sem mock.
- Pendente: testes de integração com PostgreSQL (migrations V78–V92 e RLS), PBTs jqwik marcados com `*`.
- Rodada 3: Dashboards Compartilhados (V95, permissões LEITURA/EDICAO), Automação (V96, módulo `automacao`: Criar Regra com IA e 5 exemplos, Regras Ativas, Histórico, worker agendado e webhook de entrada) e Clientes Visão 360 (V94 sobre `customer`, OCR `CADASTRO_EMPRESA`) integrados ao BFF real. Mocks `regrasAtivasMockService`, `historicoAutomacaoMockService` e `dashboardBuilderMockService` removidos; `lint:mocks` cobre as novas pastas. Contratos em `docs/automacao-contract.md` e `docs/clientes-360-contract.md`.
- Corrigido: usuários do tenant via `organization_membership` (`app_user` não tem `organization_id`) em Due Diligence e Regulamentações.
- Pendente: testes de integração com PostgreSQL para V93-V96 e validação com Vertex AI real (perfil local usa IA mock).
- Rodada 4: Contatos, Oportunidades, Fornecedores, ESG & Sustentabilidade e Command Center integrados ao BFF real (V97; módulos `supplychain`, `esg`, `commandcenter`; `/bff/clientes/contatos`, `/bff/clientes/oportunidades`). Console de IA por texto (`PreencherFormularioUseCase`) somado ao OCR no `app-preencher-com-ia`. Mocks de CRM, fornecedores, ESG e Command Center removidos. Contratos em `docs/contatos-oportunidades-contract.md`, `docs/fornecedores-contract.md`, `docs/esg-contract.md` e `docs/command-center-contract.md`. 527 testes OK.
- Rodada 5: Central de Notificações (V98, leitura individual, sino do cabeçalho real), Marketplace (catálogo fechado, estado lido das integrações), Central de Conhecimento (12 artigos globais + artigos do Tenant, IA com fontes e rascunho por IA), Data Explorer (catálogo fechado, consulta por IA, Excel) e Relatório de Exportações (PDF/Excel no servidor). Mocks removidos; contratos em `docs/rodada5-contracts.md`. 533 testes OK.
- Rodada 6: Relatórios de Rentabilidade, Compliance (requisitos calculados) e Logístico (OTIF, transit, custo/container), Configurações do Sistema (V99 `tenant_configuracao`, catálogo fechado com efeito real) e Trilha de Auditoria (gravação automática via `AuditoriaInterceptor`, leitura de `audit_event` + `security_event`). Mocks removidos; contrato em `docs/relatorios-configuracoes-auditoria-contract.md`. 545 testes OK.
- Rodada 7: Perfis de Acesso aplicados de fato no RBAC (papel `PERFIL:<id>`, `CatalogoTelas` espelhado no frontend), Usuários da Equipe (convite sem CPF, remoção, troca de perfil, franquia real), SaaS Command Center (MRR/churn/funil/unit economics reais, custos de IA via PTAX, análise Gemini, alterar plano/suspender/reativar, parâmetros), Eventos de Produto (derivados das tabelas de origem, cross-tenant) e CMS Intelligence (agendamento, rejeição retira da vitrine, análise de impacto por IA). V100; contrato em `docs/rodada7-contracts.md`. 555 testes OK.
- Rodada 8: Publicidade (anunciantes com OCR de cartão CNPJ, campanhas com CPM/CPC/fixo, criativo por IA, entrega pública PATROCINADO com impressões/cliques reais na home), Leads do SaaS (`saas_lead` sincronizado com demonstrações, cadastros, trials e faturas pagas; UTM capturada no site; console de IA e OCR), Conversão por Canal (origem/canal, período, análise Gemini), Conteúdo Institucional (dados validados, revisão de textos por IA, links com combos, ordem e exclusão) e Meu Perfil (dados reais, foto no Cloud Storage, tema, troca de senha). V101; contrato em `docs/rodada8-contracts.md`. 563 testes OK.
- Rodada 9: Exportações (lista e painel consolidados com pendências documentais reais, Siscomex somente leitura via DU-E e teste de conexão, stepper gravando campos de tela, Preencher com IA por texto/OCR, assistente Gemini), Contratos (importador do cadastro, custos informados, transições de status, PDF no lugar de 'Enviar p/ Receita'), Templates (código único, versão, risco e texto por IA), Catálogo de Produtos (NCM na nomenclatura oficial do Portal Único, câmbio real, criação e enriquecimento por IA, importação CSV) e Lotes/Rastreabilidade (combos reais, bloqueio/reserva/vínculo à exportação, inspeções, etapas de campo, relatórios PDF/Excel). V102; contrato em `docs/rodada9-contracts.md`. 583 testes OK.
- Rodada 10: varredura do frontend inteiro (home deslogada, home logada, menu e toolbars). Tokens sempre reais e mocks removidos; site público (feed, cotações, planos, Fale Conosco), Intelligence (watchlist/alertas), Trial, Classificação NCM, Simulador e Cenários de Rentabilidade e Trade Finance no backend real; OCR genérico TRANSCRICAO para Preencher com IA; Acompanhar Status com dados reais. V103; contrato em `docs/rodada10-contracts.md`. 593 testes OK.
