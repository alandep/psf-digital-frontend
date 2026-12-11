# Requirements Document

## Introduction

Esta feature leva para produção cinco telas do EIP (Export Intelligence Platform): **Regulamentações** (`/home-logged/compliance/regulamentacoes`), **Due Diligence — Screening KYC/AML** (`/home-logged/compliance/due-diligence`), **Sanções — Screening** (`/home-logged/compliance/sancoes`), **Criar Dashboard Personalizado** (`/home-logged/dashboards/criar`) e **Meus Dashboards** (`/home-logged/dashboards/meus`). Hoje as cinco telas rodam sobre mocks ou sobre valores escritos no próprio template. A entrega as liga ao backend real e à GCP (Storage, OCR, Vertex AI), sem nenhum mock, e faz com que os mesmos números de licenças, certificados, DU-E, embarques, exportações, screenings e sanções apareçam iguais em todo o EIP (dashboards, KPIs e matriz usam as mesmas funções determinísticas dos motores existentes).

Esta feature continua as specs `logistica-compliance-navios-containers-licencas-producao`, `logistica-embarques-portos-transportadoras-producao` e `dashboard-principal-integracao`, e reaproveita o que elas entregaram: Motor_Compliance, Motor_Indicadores, `ExportacaoBloqueadaPort`, `CertificadosVigentesPort`, `ComplianceAlertCountPort`, `ComplianceAiService`, Restricao_Regulatoria (V71), catálogo de órgãos reguladores (V61), tabelas `Cert*` (V45), `DashboardAnalyticsService`, DTOs em camelCase, teste de snapshot de chaves JSON backend × frontend, `ref-autocomplete`, `InputMaskDirective`, `date-utils.ts`, `PT_BR_DATE_PROVIDERS`, `ErrorInterceptor`, `LicencaPdfRenderer` e o Gateway_Regulatorio somente leitura. Nada disso é recriado.

### Diagnóstico do que existe (inspeção do código): mock × backend

**Frontend**

- `regulamentacoes.component.ts` injeta `RegulamentacoesMockService` (`src/services/regulamentacoesMockService.ts`). O botão "Nova Regulamentação" mostra o snackbar "Cadastro de nova regulamentação disponível em breve (dados simulados no momento)". "Analisar Impacto" mostra o snackbar "Análise de impacto em andamento..." sem efeito. "Exportar PDF" mostra apenas um snackbar. O tipo `ImpactAnalysis` traz `estimatedCost` e `adaptationDeadline`, que não têm fonte real. A matriz `CountryProductMatrix` e os 8 KPIs são calculados sobre dados fixos em memória.
- `due-diligence.component.ts` injeta `DueDiligenceMockService` e gera o CSV no navegador com `ExportService`. Os diálogos `nova-screening-dialog.component.ts` e `resolucao-dialog.component.ts` ficam em `components/compliance/dialogs`. O vocabulário do Tipo_TS está em inglês (`PENDING`, `IN_PROGRESS`, `COMPLETED`, `FLAGGED`, `EXPIRED`, `INDIVIDUAL`, `COMPANY`, `SANCTIONS`), diferente do backend (`PENDENTE`, `EM_ANALISE`, `APROVADO`, `REPROVADO`).
- `sancoes.component.ts` injeta `SancoesMockService`. "Nova Verificação", "Re-verificar" e "Ver detalhes" só abrem snackbars simulados. CSV e PDF são gerados no navegador. O tipo `SanctionListType` inclui `BR_COAF`, sem fonte real configurada.
- `dashboards-criar.component.ts` (template inline, 32 KB) não injeta serviço de dados. O template contém valores escritos à mão: KPI "R$ 2.4M" com "+15.2%" e uma tabela fixa Soja/Milho/Café. O identificador do widget vem de `Math.random()` e o botão Salvar não chama o backend.
- `meus-dashboards.component.ts` injeta `DashboardBuilderMockService` (`src/services/dashboardBuilderMockService.ts`), que mantém dashboards fixos (por exemplo "Financeiro Detalhado" com "Contas a Receber R$ 8.2M" e "Câmbio USD/BRL" sem fonte). "Compartilhar" apenas copia um link para a área de transferência e mostra snackbar. O CSV é gerado no navegador.
- Já existem e serão reaproveitados: `ref-autocomplete`, `InputMaskDirective` (tipos `cpf`, `cnpj`, `telefone`, `cep`, `cartao`, `validade`, `cvv`, `imo`, `container`; não existe máscara de Tax ID estrangeiro), `br-document.validators.ts`, `date-utils.ts`, o padrão de serviço real por token (`DASHBOARD_SERVICE`, `dashboard-http.service.ts`, `licencas-http.service.ts`), `ErrorInterceptor` e os testes de contrato de chaves (`embarque.contract.spec.ts`, `portos-keys.contract.spec.ts`).

**Backend**

- Módulo `compliance`: a tabela `screening` (V11) tem `entity_name`, `entity_type` (`CUSTOMER`/`SUPPLIER`/`PARTNER`/`OTHER`), `document`, `status` (`PENDENTE`/`EM_ANALISE`/`APROVADO`/`REPROVADO`), `risk_level` (`BAIXO`/`MEDIO`/`ALTO`/`CRITICO`), `lists_checked` e `result_summary` em texto livre. `ScreeningBffController` (`/bff/compliance/screening`, permissão `compliance/painel`) oferece listar por status, buscar, criar, analisar, aprovar e reprovar. Não existem país, tipo de screening, analista, prazo de SLA, justificativa estruturada, matches, nem lista de sanções, nem cadastro de resultados.
- `ComplianceAlertCountPort.contarAlertas` conta `screening` pendente, em análise, de risco alto ou de risco crítico, e alimenta o Dashboard Principal. Essa definição precisa continuar válida.
- Não existe módulo, tabela ou controller de **sanções** nem de **regulamentações**. O mais próximo é `restricao_regulatoria` (V71: país, produto, tipo incluindo `SANCAO`, severidade, vigência, fonte e URL), `certificate_requirement` (V45: exigência por país × prefixo de NCM, nível `OBRIGATORIO`/`RECOMENDADO`/`OPCIONAL`), `orgao_regulador` (V61) e `licenca` (V11 e V68 a V77).
- Os motores determinísticos existentes são `MotorCompliance` (status efetivo, score, risco, janela `JANELA_VENCIMENTO_DIAS` de 30 dias, `Indicador.semDados`), `MotorIndicadoresService` (logística), `ExportacaoBloqueadaPort` (bloqueios, Fórmula F12) e `CertificadosVigentesPort` (cobertura de exigências por certificados vigentes).
- Módulo `bi`: `DashboardBffController` (`/bff/bi/dashboards`, permissão `dashboards/principal`) oferece listar, buscar, criar, atualizar, definir padrão e remover. A tabela `dashboard` (V14) tem `user_id`, `name`, `description`, `layout` (texto JSON), `is_default` e `version`. A tabela `dashboard_widget` tem `tipo`, `titulo`, `config` (texto) e `ordem`. Não existem número de colunas, indicador de compartilhamento, catálogo de métricas nem endpoint que devolva os dados de um widget. A V14 contém seed de desenvolvimento (dashboard "Visao Geral") que não é alterado.
- Módulo `export`: `DashboardAnalyticsService` compõe KPIs e séries por mês, país e produto a partir de agregações com RLS, e usa `ComplianceAlertCountPort`. Há custo e lucro por exportação (V25), rentabilidade (V38, `RentabilidadeService`), frete na invoice (V46) e embarques com ETD, ETA, ATA e `delay_risk_score` (V9, V49).
- Módulo `integration`: `DueLookupApi`, `LpcoLookupApi` (Siscomex e MAPA via LPCO) e `PtaxLookupApi` (BACEN), todos somente leitura. Não existe integração com listas de sanções.
- GCP: `StoragePort` (Cloud Storage), `OcrExtractionUseCase` (Gemini multimodal, profile `cloud`), `AnalyzeUseCase` (Vertex AI) e `ComplianceAiService` com `ComplianceAiGuard` e `ComplianceInsightStore`.
- A última migration é V77. As novas começam em V78.

### Decisões já adotadas (não são perguntas em aberto)

1. Os campos têm o mesmo nome em camelCase no DTO Java e no Tipo_TS.
2. As migrations novas começam em V78 e não editam V1 a V77. Nenhuma migration de produção contém seed de exemplo. Catálogos de referência reais (por exemplo vocabulários fechados e nomes oficiais de listas) são permitidos.
3. Tudo o que não tem fonte real vira Sem_Dados ou Nao_Configurado, com o motivo exibido.
4. Sem bases pagas de sanções. O screening de sanções usa listas importadas ou cadastradas pelo Tenant, ou uma fonte oficial pública configurável. A correspondência é determinística (normalização de texto e similaridade com limiar documentado). A IA apenas resume.
5. Regulamentações têm modelo real (país, órgão, categoria, tipo, status, vigência, produtos e NCM afetados, fonte e URL), cadastrado pelo Tenant.
6. "Analisar Impacto" é um cálculo determinístico das exportações, embarques, licenças e certificados afetados (por país e NCM), com resumo de IA opcional.
7. A Matriz País × Produto é a junção determinística de regulamentações, `certificate_requirement`, certificados vigentes, licenças e Restricao_Regulatoria.
8. Os widgets de dashboard vêm de um catálogo fechado de métricas reais (consultas parametrizadas, com RLS), sem valores fixos.
9. O dashboard salvo persiste layout, widgets e compartilhamento por Tenant e usuário.
10. A permissão de cada tela passa a ter o nome da tela do frontend: `compliance/regulamentacoes`, `compliance/due-diligence`, `compliance/sancoes`, `dashboards/criar` e `dashboards/meus`, na mesma lógica de `AccessPolicyService` usada por `compliance/licencas`.

### Premissas assumidas nesta spec (registradas, sujeitas a ajuste na revisão)

1. Na tela Due Diligence e na Nova Verificação de Sanções, a entidade é escolhida em Combo_Referencia sobre os cadastros existentes (importador/cliente, transportadora, empresa). Para um alvo ainda sem cadastro (prospect), o diálogo oferece a opção "Entidade não cadastrada", que habilita nome e documento digitados, com documento obrigatório, mascarado e validado.
2. O estado "Expirado" de um screening é derivado pelo Motor_Screening a partir do prazo de SLA e da data de consulta; não é gravado.
3. O sistema nunca confirma um match de sanção por conta própria. A correspondência gera `MATCH_POTENCIAL`; `MATCH_CONFIRMADO` e `FALSO_POSITIVO` são decisões de um analista, com justificativa.
4. As métricas de Contas a Receber, Pagamentos Pendentes e Câmbio USD/BRL do preview atual entram no catálogo apenas se a fonte real existir (módulo `finance` e PTAX); sem fonte, o widget mostra Sem_Dados.

### Escopo e fora de escopo

- Dentro: as cinco telas, os endpoints, tabelas, DTOs, parsers de importação, motores determinísticos, exportações CSV e PDF no servidor e as integrações de leitura necessárias.
- Fora: escrita em Siscomex, MAPA/Vigiagro ou BACEN (proibida); bases pagas de sanções; integração com órgãos sem fonte real; cálculo de score, risco, status ou match por IA; tela "Dashboards Compartilhados" (`dashboards/compartilhados`), que apenas continua funcionando com o novo modelo de compartilhamento.

## Glossary

- **EIP**: Export Intelligence Platform, a aplicação como um todo.
- **Frontend_EIP**: aplicação Angular do EIP.
- **Backend_EIP**: aplicação Spring Boot do EIP, acessada pelo prefixo `/bff`.
- **Tela_Regulamentacoes**: tela `/home-logged/compliance/regulamentacoes`, com banner, KPIs, Matriz_Pais_Produto, filtros, lista e detalhe.
- **Tela_DueDiligence**: tela `/home-logged/compliance/due-diligence`, com KPIs, abas, tabela e diálogos "Nova Screening" e "Resolução de Screening".
- **Tela_Sancoes**: tela `/home-logged/compliance/sancoes`, com KPIs, filtros e a tabela "Resultados de Screening".
- **Tela_Dashboards_Criar**: tela `/home-logged/dashboards/criar`, com o construtor sem programação.
- **Tela_Meus_Dashboards**: tela `/home-logged/dashboards/meus`, com KPIs, cards, diálogo "Novo Dashboard" e preview.
- **Servico_Regulamentacoes**: serviços do Backend_EIP no módulo `compliance` que expõem `/bff/compliance/regulamentacoes`.
- **Servico_DueDiligence**: serviços do Backend_EIP no módulo `compliance` que expõem `/bff/compliance/screening` (evoluído) e endpoints associados.
- **Servico_Sancoes**: serviços do Backend_EIP no módulo `compliance` que expõem `/bff/compliance/sancoes`.
- **Servico_Dashboards**: serviços do Backend_EIP no módulo `bi` que expõem `/bff/bi/dashboards` (evoluído) e `/bff/bi/metricas`.
- **Motor_Compliance**: componente determinístico do módulo `compliance` (`MotorCompliance`) que calcula status efetivo, score, risco, verificações, KPIs e bloqueios, sem uso de IA. Esta feature o estende, sem duplicar regras.
- **Motor_Regulatorio**: extensão determinística do Motor_Compliance que calcula status efetivo de regulamentação, KPIs, Motor_Impacto e Matriz_Pais_Produto.
- **Motor_Impacto**: função determinística que calcula as exportações, embarques, licenças e certificados afetados por uma Regulamentacao.
- **Motor_Screening**: função determinística que calcula status efetivo, risco, SLA e KPIs de Screening.
- **Motor_Correspondencia**: função determinística que compara o nome e o documento de uma entidade com as entradas das listas de sanções (normalização e similaridade).
- **Motor_Indicadores**: componente determinístico do módulo `logistics` (`MotorIndicadoresService`) para embarques, navios e containers.
- **Funcoes_Canonicas**: o conjunto de funções determinísticas que são a única fonte de cada número do EIP: Motor_Compliance, Motor_Regulatorio, Motor_Screening, Motor_Correspondencia, Motor_Indicadores, `ExportacaoBloqueadaPort`, `CertificadosVigentesPort`, `ComplianceAlertCountPort` e `DashboardAnalyticsService`.
- **Regulamentacao**: norma cadastrada pelo Tenant, com país, órgão regulador, categoria, tipo, status, vigência, produtos e NCM afetados, fonte e URL.
- **Matriz_Pais_Produto**: bloco "Matriz País × Produto" da Tela_Regulamentacoes, com uma linha por par país × produto.
- **Restricao_Regulatoria**: restrição ou embargo de um país sobre um produto, cadastrado com fonte e vigência (V71).
- **Screening**: verificação de uma entidade (pessoa ou empresa) quanto a PEP, KYC, AML ou sanções.
- **Tipo_Screening**: `PEP`, `KYC`, `AML` ou `SANCOES`.
- **Status_Efetivo_Screening**: status do Screening calculado pelo Motor_Screening na data de consulta (Requisito 8).
- **Prazo_SLA**: data limite para resolver um Screening, gravada na criação.
- **Lista_Sancoes**: lista de sanções (por exemplo OFAC SDN, UE, ONU, UK) importada, cadastrada pelo Tenant ou lida de uma Fonte_Oficial_Configurada.
- **Entrada_Lista**: registro de uma entidade sancionada dentro de uma Lista_Sancoes (nome, aliases, tipo, país, identificadores, motivo e data de inclusão).
- **Fonte_Oficial_Configurada**: URL pública oficial de uma lista de sanções, com formato suportado, configurada pelo Tenant.
- **Verificacao_Sancao**: resultado do Motor_Correspondencia para uma entidade contra uma Lista_Sancoes, com confiança e status.
- **Limiar_Similaridade**: valor mínimo de similaridade a partir do qual o Motor_Correspondencia gera um `MATCH_POTENCIAL`; o padrão é documentado no Contrato_DTO e pode ser ajustado pelo Tenant.
- **Catalogo_Metricas**: lista fechada de métricas reais que um Widget pode exibir, cada uma com fonte, parâmetros e unidade definidos no Contrato_DTO.
- **Widget**: componente de um dashboard (`GRAFICO_LINHA`, `GRAFICO_BARRA`, `GRAFICO_PIZZA`, `KPI`, `TABELA`, `MAPA`), ligado a uma métrica do Catalogo_Metricas.
- **Template_Dashboard**: conjunto pré-definido de Widgets (Export Overview, Financial Dashboard, Logistics Control, Analytics Pro) que referencia apenas métricas do Catalogo_Metricas.
- **Dashboard_Compartilhado**: dashboard marcado como compartilhado, visível em leitura para os usuários do mesmo Tenant.
- **Historico_Alteracoes**: registro append-only de quem alterou o quê e quando, com detalhes legíveis.
- **Gateway_Regulatorio**: módulo `integration` do Backend_EIP, que consulta Siscomex (DU-E, LPCO), MAPA (via LPCO) e BACEN (PTAX), somente leitura.
- **Importador_Sancoes**: parser que lê o arquivo CSV de lista de sanções e produz Entrada_Lista.
- **Printer_Sancoes**: pretty printer que formata Entrada_Lista de volta no layout CSV documentado.
- **Servico_Armazenamento**: `StoragePort` do Backend_EIP sobre o Google Cloud Storage.
- **Servico_OCR**: `OcrExtractionUseCase` do Backend_EIP.
- **Servico_IA**: `AnalyzeUseCase` do Backend_EIP, sobre o Vertex AI, usado por meio do `ComplianceAiService` e do `ComplianceAiGuard`.
- **Combo_Referencia**: campo de seleção com busca (`ref-autocomplete` ou equivalente) que aceita apenas itens de uma lista de cadastro.
- **Campo_Mascarado**: campo de texto com máscara de digitação (`InputMaskDirective`) e validador.
- **Campo_Data**: campo de data com calendário (datepicker) que abre ao clicar e também aceita digitação no formato `dd/MM/aaaa`.
- **Contrato_DTO**: documento `docs/<tela>-contract.md` com endpoints, DTOs, vocabulários, fórmulas e regras, no padrão dos contratos existentes (`regulamentacoes-contract.md`, `due-diligence-contract.md`, `sancoes-contract.md`, `dashboards-contract.md`).
- **DTO**: objeto de transferência do Backend_EIP (record Java) serializado em JSON com chaves em camelCase.
- **Tipo_TS**: interface TypeScript do Frontend_EIP que representa um DTO.
- **Dado_Real**: dado persistido no banco do Backend_EIP, lido de órgão regulador ou extraído de documento do Servico_Armazenamento.
- **Sem_Dados**: estado visual (traço e motivo) que informa que não há Dado_Real para o indicador, em lugar de um valor inventado.
- **Nao_Configurado**: estado visual e valor de API que informa que a fonte necessária (lista de sanções, integração) não foi configurada pelo Tenant.
- **Data_Consulta**: data de referência injetada pelo chamador em todos os cálculos que dependem de "hoje", para que o resultado seja reproduzível.
- **RBAC**: controle de acesso por perfil via `@rbac.can(tela, ação)`.
- **RLS**: Row Level Security do PostgreSQL por organização.
- **Tenant**: organização do usuário autenticado.

## Requirements

### Requirement 1: Regulamentações — banner, KPIs e consistência

**User Story:** Como gestor de compliance, quero ver os KPIs regulatórios calculados sobre dados reais, para acompanhar o risco regulatório das minhas operações.

#### Acceptance Criteria

1. WHEN o usuário abre a Tela_Regulamentacoes, THE Frontend_EIP SHALL exibir o banner "Regulamentações — Centro de comando regulatório com inteligência artificial" com os botões "Nova Regulamentação", "Analisar Impacto" e "Exportar PDF".
2. WHEN o usuário abre a Tela_Regulamentacoes, THE Servico_Regulamentacoes SHALL devolver os 8 KPIs Regulamentações Ativas, Alterações Recentes, Operações Impactadas, Não Conformidades, Riscos Críticos, Obrigações Próx. Vencimento, Países Monitorados e Produtos com Pendências, calculados pelo Motor_Regulatorio sobre os dados do Tenant na Data_Consulta.
3. THE Motor_Regulatorio SHALL calcular Regulamentações Ativas como a contagem de Regulamentacao com status `ATIVA` cuja vigência contém a Data_Consulta.
4. THE Motor_Regulatorio SHALL calcular Alterações Recentes como a contagem de Regulamentacao com evento de alteração no Historico_Alteracoes dentro dos últimos 30 dias anteriores à Data_Consulta.
5. THE Motor_Regulatorio SHALL calcular Operações Impactadas como a contagem de exportações não concluídas e embarques ativos afetados por Regulamentacao ativa, pelo mesmo Motor_Impacto do Requisito 4.
6. THE Motor_Regulatorio SHALL calcular Não Conformidades como a contagem de pares (exportação não concluída, exigência obrigatória) em que a exigência de uma Regulamentacao ativa ou de `certificate_requirement` com nível `OBRIGATORIO` não tem certificado vigente nem licença vigente, usando `CertificadosVigentesPort` e o Motor_Compliance.
7. THE Motor_Regulatorio SHALL calcular Riscos Críticos como a contagem de Regulamentacao ativa com criticidade `CRITICA`.
8. THE Motor_Regulatorio SHALL calcular Obrigações Próx. Vencimento como a soma de licenças com Status_Efetivo_Licenca `A_VENCER` (mesma contagem do Motor_Compliance), certificados vigentes com `expiry_date` dentro de `JANELA_VENCIMENTO_DIAS` e Regulamentacao ativa com data de fim de vigência dentro de `JANELA_VENCIMENTO_DIAS`.
9. THE Motor_Regulatorio SHALL calcular Países Monitorados como a contagem de países distintos das Regulamentacao ativas e Produtos com Pendências como a contagem de produtos distintos com ao menos uma Não Conformidade.
10. WHEN o Tenant não tem Dado_Real para um KPI, THE Frontend_EIP SHALL exibir o KPI com valor zero ou Sem_Dados conforme o Contrato_DTO, e nenhum valor inventado.
11. IF o usuário não tem a permissão `compliance/regulamentacoes` `view`, THEN THE Backend_EIP SHALL responder HTTP 403.

### Requirement 2: Regulamentações — cadastro (Nova Regulamentação)

**User Story:** Como analista de compliance, quero cadastrar uma regulamentação com fonte e vigência, para que o EIP calcule o impacto sobre minhas operações.

#### Acceptance Criteria

1. WHEN o usuário aciona "Nova Regulamentação", THE Tela_Regulamentacoes SHALL abrir o diálogo de cadastro com os campos código/número oficial*, título*, descrição, país*, órgão regulador*, categoria*, tipo*, status*, criticidade*, data de publicação, início da vigência*, fim da vigência, produtos afetados, NCM afetados, fonte oficial* e URL oficial*, em grade de 2 colunas em tela larga e 1 coluna em tela estreita.
2. THE Tela_Regulamentacoes SHALL apresentar país como Combo_Referencia alimentado pelo cadastro de países, órgão regulador como Combo_Referencia alimentado por `orgao_regulador` (V61) filtrado pelo país escolhido, produtos afetados como Combo_Referencia múltiplo alimentado pelo cadastro de produtos e NCM afetados como Combo_Referencia múltiplo alimentado pela classificação de NCM.
3. THE Servico_Regulamentacoes SHALL aceitar a categoria `ADUANEIRA`, `FISCAL`, `SANITARIA`, `FITOSSANITARIA`, `AMBIENTAL`, `CAMBIAL`, `SEGURANCA_ALIMENTAR`, `QUALIDADE`, `ESG`, `CERTIFICACOES`, `ROTULAGEM` ou `EMBALAGEM`.
4. THE Servico_Regulamentacoes SHALL aceitar o tipo `LEI`, `DECRETO`, `RESOLUCAO`, `PORTARIA`, `INSTRUCAO_NORMATIVA`, `NORMA_TECNICA`, `ACORDO_COMERCIAL`, `POLITICA_INTERNA`, `EXIGENCIA_CLIENTE` ou `OUTRO`, e o status `RASCUNHO`, `EM_REVISAO`, `ATIVA`, `SUSPENSA`, `REVOGADA`, `EXPIRADA`, `SUBSTITUIDA` ou `ARQUIVADA`, com as mesmas grafias no banco, no DTO, no Tipo_TS, nos filtros e nos rótulos.
5. THE Tela_Regulamentacoes SHALL apresentar início e fim da vigência e data de publicação como Campo_Data.
6. IF o fim da vigência é anterior ao início da vigência, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `effectiveEndDate`.
7. IF o par (país, órgão regulador, código/número oficial) já existe no Tenant, THEN THE Servico_Regulamentacoes SHALL responder HTTP 409 com a mensagem "Regulamentação já cadastrada".
8. IF a URL oficial não é uma URL `http` ou `https` válida, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `officialUrl`.
9. WHEN o usuário salva uma Regulamentacao válida, THE Servico_Regulamentacoes SHALL persistir o registro com `organization_id` do Tenant, gravar o evento "Cadastro" no Historico_Alteracoes com usuário e data, e devolver o DTO criado.
10. WHEN o usuário altera uma Regulamentacao, THE Servico_Regulamentacoes SHALL controlar a concorrência por versão, incrementar a versão e gravar no Historico_Alteracoes cada campo alterado com valor anterior e valor novo.
11. IF duas edições concorrentes usam a mesma versão, THEN THE Servico_Regulamentacoes SHALL responder HTTP 409 com a mensagem "Registro alterado por outro usuário".
12. WHERE o Tenant anexa o PDF da norma, THE Servico_Regulamentacoes SHALL armazenar o arquivo no Servico_Armazenamento e gravar a URI no registro (Requisito 25).
13. THE Servico_Regulamentacoes SHALL calcular o status efetivo como `EXPIRADA` quando o status gravado é `ATIVA` e o fim da vigência é anterior à Data_Consulta.

### Requirement 3: Regulamentações — filtros, lista e detalhe

**User Story:** Como analista de compliance, quero filtrar e abrir regulamentações, para encontrar rapidamente as normas que afetam minha operação.

#### Acceptance Criteria

1. THE Servico_Regulamentacoes SHALL aceitar os filtros Buscar (código, título ou órgão), Categoria, Tipo, Status, País e Produto, combinados com E lógico, e aplicar a busca sem diferenciar maiúsculas, minúsculas e acentos.
2. THE Tela_Regulamentacoes SHALL apresentar País e Produto como Combo_Referencia, e Categoria, Tipo e Status como seleção com os valores do Contrato_DTO (por exemplo Tipo "Portaria" e Status "Suspensa").
3. THE Servico_Regulamentacoes SHALL paginar a lista com tamanho de página padrão de 20 e máximo de 100, ordenada por início da vigência decrescente.
4. WHEN o usuário aciona "Limpar", THE Tela_Regulamentacoes SHALL recarregar KPIs, matriz e lista sem filtros.
5. WHEN o usuário abre o detalhe de uma Regulamentacao, THE Servico_Regulamentacoes SHALL devolver os dados cadastrados, a linha do tempo do Historico_Alteracoes, os produtos e NCM afetados, o número de operações afetadas calculado pelo Motor_Impacto e os anexos.
6. THE Servico_Regulamentacoes SHALL calcular o score de risco da Regulamentacao de forma determinística a partir da criticidade, do status efetivo, do número de operações afetadas e das exigências obrigatórias sem cobertura, com a fórmula documentada no Contrato_DTO.
7. WHILE o usuário não tem a permissão `compliance/regulamentacoes` `edit`, THE Tela_Regulamentacoes SHALL ocultar as ações de cadastro e edição.
8. IF não existe nenhuma Regulamentacao no Tenant, THEN THE Tela_Regulamentacoes SHALL exibir o estado vazio "Nenhuma regulamentação cadastrada" com a ação "Nova Regulamentação".

### Requirement 4: Regulamentações — Analisar Impacto

**User Story:** Como gestor de compliance, quero analisar o impacto de uma regulamentação, para saber quais operações, licenças e certificados ela afeta.

#### Acceptance Criteria

1. WHEN o usuário aciona "Analisar Impacto" com uma Regulamentacao selecionada, THE Servico_Regulamentacoes SHALL executar o Motor_Impacto e devolver as contagens e as listas de exportações, embarques, licenças e certificados afetados.
2. THE Motor_Impacto SHALL considerar afetado o registro cujo país de destino é igual ao país da Regulamentacao e cujo NCM tem como prefixo algum NCM afetado, ou cujo produto está entre os produtos afetados, dentro da vigência da Regulamentacao.
3. THE Motor_Impacto SHALL classificar cada exigência da Regulamentacao como coberta ou não coberta por certificado vigente (`CertificadosVigentesPort`) e por licença vigente (Motor_Compliance) na Data_Consulta.
4. IF a Regulamentacao não tem produtos nem NCM afetados, THEN THE Servico_Regulamentacoes SHALL devolver impacto zero com a mensagem "Informe produtos ou NCM afetados para calcular o impacto".
5. WHEN o usuário aciona "Analisar Impacto" sem Regulamentacao selecionada, THE Tela_Regulamentacoes SHALL calcular o impacto consolidado de todas as Regulamentacao ativas do Tenant.
6. THE Servico_Regulamentacoes SHALL devolver custo estimado e prazo de adaptação como Sem_Dados com o motivo "Sem fonte de custo ou prazo", porque nenhuma fonte real informa esses valores.
7. WHERE a IA está habilitada para o Tenant, THE Servico_IA SHALL gerar um resumo textual do resultado do Motor_Impacto, sob as regras do Requisito 26.
8. FOR ALL Regulamentacao e Data_Consulta, THE Motor_Impacto SHALL devolver o mesmo resultado em execuções repetidas sobre os mesmos dados (idempotência).
9. THE Servico_Regulamentacoes SHALL gravar cada análise de impacto no Historico_Alteracoes com usuário, data e escopo.
10. WHEN o Motor_Impacto devolve o resultado, THE Tela_Regulamentacoes SHALL exibir o resultado em painel com links para cada exportação, embarque, licença e certificado afetado.

### Requirement 5: Regulamentações — Matriz País × Produto

**User Story:** Como gestor de compliance, quero ver a matriz de permissão por país e produto, para decidir onde posso exportar e o que falta.

#### Acceptance Criteria

1. THE Servico_Regulamentacoes SHALL devolver a Matriz_Pais_Produto com uma linha por par (país, produto) que tenha ao menos uma Regulamentacao ativa, uma exigência em `certificate_requirement` para o NCM do produto, uma Restricao_Regulatoria vigente ou uma exportação do Tenant.
2. THE Motor_Regulatorio SHALL calcular a coluna Permitido como `NAO` quando existe Restricao_Regulatoria vigente do tipo `EMBARGO` ou `PROIBICAO` para o par, como `CONDICIONAL` quando existe ao menos uma exigência obrigatória (`certificate_requirement` com nível `OBRIGATORIO` ou exigência de Regulamentacao ativa) ou licença exigida, e como `SIM` nos demais casos.
3. THE Motor_Regulatorio SHALL calcular as colunas Certificados e Licenças como a contagem de certificados vigentes e de licenças com Status_Efetivo_Licenca vigente para o par, pelo `CertificadosVigentesPort` e pelo Motor_Compliance.
4. THE Motor_Regulatorio SHALL calcular a coluna Risco pelo mesmo critério de risco do Motor_Compliance aplicado às exigências do par e às Restricao_Regulatoria vigentes.
5. THE Motor_Regulatorio SHALL calcular a coluna Compliance como `NAO_CONFORME` quando existe exigência obrigatória com cobertura vencida ou Restricao_Regulatoria vigente do tipo `EMBARGO` ou `PROIBICAO`, como `PENDENTE` quando existe exigência obrigatória sem cobertura, e como `CONFORME` nos demais casos.
6. WHEN o par não tem regulamentação, exigência nem restrição cadastrada, THE Servico_Regulamentacoes SHALL devolver Permitido como Sem_Dados com o motivo "Sem regra cadastrada" e Compliance como Sem_Dados.
7. THE Tela_Regulamentacoes SHALL exibir as colunas Produto, País, Permitido (SIM, CONDICIONAL, NÃO), Certificados, Licenças, Risco e Compliance, paginadas, com filtros País e Produto em Combo_Referencia.
8. FOR ALL Data_Consulta e Tenant, THE Matriz_Pais_Produto SHALL apresentar, para cada par, os mesmos números de certificados, licenças e bloqueios que o detalhe de licenças, o detalhe de certificados e `ExportacaoBloqueadaPort` apresentam (consistência).
9. THE Servico_Regulamentacoes SHALL devolver cada linha da matriz com as referências (identificadores) das Regulamentacao, exigências, certificados, licenças e restrições que originaram o resultado.
10. WHEN o usuário aciona uma linha da matriz, THE Tela_Regulamentacoes SHALL exibir o detalhamento dessas referências.

### Requirement 6: Due Diligence — KPIs, filtros, abas e tabela

**User Story:** Como analista de compliance, quero ver os screenings KYC/AML com KPIs, filtros e abas, para priorizar o que precisa de resolução.

#### Acceptance Criteria

1. WHEN o usuário abre a Tela_DueDiligence, THE Servico_DueDiligence SHALL devolver os 6 KPIs Total Screenings, Pendentes, Sinalizados, Concluídos, Expirados e Tempo Médio Resolução, calculados pelo Motor_Screening sobre os screenings do Tenant que atendem aos filtros em vigor e à Data_Consulta.
2. FOR ALL conjuntos de filtros, THE Motor_Screening SHALL produzir KPIs em que Pendentes somado a Sinalizados, a Concluídos e a Expirados é igual a Total Screenings (invariante), com `EM_ANALISE` contado em Pendentes.
3. THE Motor_Screening SHALL calcular Tempo Médio Resolução como a média, em dias com uma casa decimal, da diferença entre a data de resolução e a data de criação dos screenings concluídos, e Sem_Dados quando não há screening concluído.
4. THE Servico_DueDiligence SHALL aceitar os filtros Buscar (entidade ou documento), Tipo Screening e Nível de Risco, combinados com E lógico, e aplicar a busca sem diferenciar maiúsculas, minúsculas e acentos.
5. THE Tela_DueDiligence SHALL exibir as abas Pendentes, Concluídos, Sinalizados e Expirados, cada uma listando os screenings com o Status_Efetivo_Screening correspondente.
6. THE Tela_DueDiligence SHALL exibir a tabela paginada com as colunas Entidade (com o país), Tipo (Pessoa ou Empresa), Screening (PEP, KYC, AML ou SANÇÕES), Status, Risco, Analista, Criado em, SLA e ações.
7. THE Servico_DueDiligence SHALL paginar a lista com tamanho de página padrão de 20 e máximo de 100, ordenada por data de criação decrescente.
8. THE Tela_DueDiligence SHALL exibir a coluna SLA como "N dias restantes" quando o Prazo_SLA é igual ou posterior à Data_Consulta e o screening não está resolvido, como "Expirado" quando o Prazo_SLA é anterior à Data_Consulta e o screening não está resolvido, e como traço quando o screening está concluído.
9. THE Tela_DueDiligence SHALL apresentar o filtro Tipo Screening e o filtro Nível de Risco como seleção com os valores do Contrato_DTO.
10. IF o usuário não tem a permissão `compliance/due-diligence` `view`, THEN THE Backend_EIP SHALL responder HTTP 403.
11. WHEN o usuário aciona "Exportar CSV", THE Servico_DueDiligence SHALL gerar o CSV no servidor (Requisito 29) com os mesmos filtros e a aba em vigor.

### Requirement 7: Due Diligence — Nova Screening

**User Story:** Como analista de compliance, quero iniciar uma screening de uma entidade, para registrar a verificação KYC, AML, PEP ou de sanções.

#### Acceptance Criteria

1. WHEN o usuário aciona "Nova Screening", THE Tela_DueDiligence SHALL abrir o diálogo com os campos Nome da Entidade*, Tipo de Entidade* (Pessoa ou Empresa), País*, CPF/CNPJ/Tax ID* e Tipo de Screening*, em grade de 2 colunas em tela larga e 1 coluna em tela estreita.
2. THE Tela_DueDiligence SHALL apresentar Nome da Entidade como Combo_Referencia sobre os cadastros de importador/cliente, transportadora e empresa, e País como Combo_Referencia alimentado pelo cadastro de países.
3. WHEN o usuário escolhe uma entidade cadastrada, THE Tela_DueDiligence SHALL preencher Tipo de Entidade, País e CPF/CNPJ/Tax ID a partir do cadastro, mantendo os campos editáveis somente para correção do documento.
4. WHERE o usuário escolhe a opção "Entidade não cadastrada", THE Tela_DueDiligence SHALL habilitar o nome digitado e exigir o documento no formato do Requisito 22.
5. THE Tela_DueDiligence SHALL apresentar CPF/CNPJ/Tax ID como Campo_Mascarado: CPF para Pessoa no Brasil, CNPJ para Empresa no Brasil e Tax ID alfanumérico para os demais países.
6. IF o CPF ou o CNPJ falha no dígito verificador, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `taxId`, e THE Frontend_EIP SHALL exibir "CPF inválido" ou "CNPJ inválido".
7. WHEN o usuário salva uma Screening válida, THE Servico_DueDiligence SHALL persistir o registro com `organization_id`, usuário criador, `createdAt` e Prazo_SLA, executar o Motor_Screening (Requisito 8) e devolver o DTO com status e risco.
8. THE Servico_DueDiligence SHALL calcular o Prazo_SLA somando à data de criação o número de dias do SLA do Tipo_Screening, configurável pelo Tenant, com valor padrão documentado no Contrato_DTO.
9. IF já existe Screening do mesmo Tipo_Screening e do mesmo documento com status efetivo `PENDENTE`, `EM_ANALISE` ou `SINALIZADO` no Tenant, THEN THE Servico_DueDiligence SHALL responder HTTP 409 com a mensagem "Já existe screening em aberto para esta entidade".
10. THE Servico_DueDiligence SHALL atribuir o analista por Combo_Referencia sobre os usuários do Tenant com permissão `compliance/due-diligence` `edit`, e usar o usuário criador quando nenhum analista é escolhido.
11. THE Servico_DueDiligence SHALL gravar o evento "Criação" no Historico_Alteracoes com usuário e data.

### Requirement 8: Due Diligence — Motor_Screening (status, risco e SLA)

**User Story:** Como gestor de compliance, quero que status, risco e SLA dos screenings sejam calculados por regras fixas, para que o resultado seja auditável e igual em todas as telas.

#### Acceptance Criteria

1. THE Motor_Screening SHALL calcular o Status_Efetivo_Screening na Data_Consulta com a precedência `CONCLUIDO` (existe resolução), `EXPIRADO` (sem resolução e Prazo_SLA anterior à Data_Consulta), `SINALIZADO` (sem resolução, com ao menos uma Verificacao_Sancao `MATCH_POTENCIAL`, `MATCH_CONFIRMADO` ou `EM_ANALISE`, ou risco `ALTO` ou `CRITICO`), `EM_ANALISE` (gravado como em análise) e `PENDENTE`.
2. THE Motor_Screening SHALL calcular o nível de risco do Screening de forma determinística a partir das Verificacao_Sancao e das verificações cadastrais, com as regras documentadas no Contrato_DTO, no vocabulário `BAIXO`, `MEDIO`, `ALTO` e `CRITICO`.
3. WHEN o Tipo_Screening é `SANCOES`, THE Motor_Screening SHALL executar o Motor_Correspondencia (Requisito 11) sobre as Lista_Sancoes ativas do Tenant e gravar as Verificacao_Sancao resultantes.
4. WHEN o Tipo_Screening é `KYC`, THE Motor_Screening SHALL verificar o formato e o dígito verificador do documento, e o vínculo com os cadastros do Tenant, e registrar o resultado de cada verificação.
5. WHEN o Tipo_Screening é `PEP` ou `AML` e o Tenant não tem lista de PEP ou de AML configurada, THE Motor_Screening SHALL registrar a verificação como Nao_Configurado com o motivo "Lista não configurada" e manter o status `PENDENTE`.
6. THE Motor_Screening SHALL tratar a consulta cadastral de situação de CNPJ ou CPF em órgão público como Sem_Dados com o motivo "Sem fonte configurada", até existir integração real somente leitura.
7. FOR ALL Screening e Data_Consulta, THE Motor_Screening SHALL devolver o mesmo status, risco e SLA em execuções repetidas sobre os mesmos dados (idempotência).
8. THE Motor_Screening SHALL manter a mesma contagem de `ComplianceAlertCountPort.contarAlertas` antes e depois desta feature para os mesmos dados, considerando alerta o Screening com status gravado `PENDENTE` ou `EM_ANALISE`, ou risco `ALTO` ou `CRITICO`.
9. THE Backend_EIP SHALL migrar os registros existentes de `screening` mapeando `APROVADO` e `REPROVADO` para `CONCLUIDO` com resolução `APROVAR` e `REJEITAR`, sem perda de dados e sem seed de produção.
10. THE Servico_DueDiligence SHALL expor o vocabulário único em português (`PENDENTE`, `EM_ANALISE`, `CONCLUIDO`, `SINALIZADO`, `EXPIRADO`, `PESSOA`, `EMPRESA`, `PEP`, `KYC`, `AML`, `SANCOES`) em banco, DTO, Tipo_TS, filtros e rótulos.

### Requirement 9: Due Diligence — Resolução de Screening

**User Story:** Como analista de compliance, quero registrar a resolução de um screening com justificativa, para deixar a decisão auditável.

#### Acceptance Criteria

1. WHEN o usuário aciona a ação de resolver em um Screening não concluído, THE Tela_DueDiligence SHALL abrir o diálogo "Resolução de Screening" com o resumo do screening, as Verificacao_Sancao encontradas, a resolução* (`APROVAR`, `REJEITAR` ou `ESCALAR`) e a justificativa*.
2. IF a justificativa tem menos de 20 caracteres após remover espaços nas pontas, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `justification`, e THE Frontend_EIP SHALL exibir "Informe ao menos 20 caracteres" com contador de caracteres.
3. WHEN o usuário confirma uma resolução `APROVAR` ou `REJEITAR`, THE Servico_DueDiligence SHALL gravar a resolução, a justificativa, o usuário e a data, e o Motor_Screening SHALL passar o Status_Efetivo_Screening para `CONCLUIDO`.
4. WHEN o usuário confirma a resolução `ESCALAR`, THE Servico_DueDiligence SHALL manter o screening aberto, gravar o evento no Historico_Alteracoes e registrar o motivo da escalada.
5. IF o screening já está concluído, THEN THE Servico_DueDiligence SHALL responder HTTP 409 com a mensagem "Screening já resolvido".
6. IF o usuário não tem a permissão `compliance/due-diligence` `edit`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_DueDiligence SHALL ocultar a ação de resolver.
7. THE Servico_DueDiligence SHALL controlar a concorrência por versão e responder HTTP 409 com a mensagem "Registro alterado por outro usuário" quando duas resoluções usam a mesma versão.
8. WHERE o usuário anexa evidência à resolução, THE Servico_DueDiligence SHALL armazenar o arquivo no Servico_Armazenamento e vincular a URI ao registro (Requisito 25).
9. THE Servico_DueDiligence SHALL gravar cada resolução no Historico_Alteracoes com usuário, data, resolução e justificativa.

### Requirement 10: Sanções — listas, fontes e importação

**User Story:** Como gestor de compliance, quero cadastrar ou importar listas de sanções de fontes reais, para que o screening use somente dados verdadeiros.

#### Acceptance Criteria

1. THE Servico_Sancoes SHALL permitir ao Tenant cadastrar uma Lista_Sancoes com código (`OFAC_SDN`, `UE`, `ONU`, `UK` ou `OUTRA`), nome, origem (`IMPORTADA`, `CADASTRADA` ou `FONTE_OFICIAL`), data da última atualização e indicador de ativa.
2. THE Servico_Sancoes SHALL permitir importar Entrada_Lista por arquivo CSV no layout documentado no Contrato_DTO, armazenando o arquivo original no Servico_Armazenamento.
3. WHERE o Tenant configura uma Fonte_Oficial_Configurada, THE Servico_Sancoes SHALL ler a lista da URL configurada somente por consulta (GET) e importar as Entrada_Lista no formato suportado.
4. WHEN nenhuma Lista_Sancoes está configurada, THE Servico_Sancoes SHALL devolver zero listas ativas, zero matches e o estado Nao_Configurado com o motivo "Nenhuma lista de sanções configurada", e THE Tela_Sancoes SHALL exibir esse estado em vez de resultados.
5. THE Servico_Sancoes SHALL tratar as listas OFAC SDN, UE, ONU e UK como Nao_Configurado até o Tenant importar ou configurar a fonte de cada uma.
6. FOR ALL arquivos CSV válidos de lista de sanções, THE Importador_Sancoes SHALL produzir Entrada_Lista tais que imprimir as Entrada_Lista no layout documentado e importar o resultado produz Entrada_Lista equivalentes (round-trip parse → print → parse).
7. THE Printer_Sancoes SHALL formatar as Entrada_Lista de volta no layout CSV documentado do Contrato_DTO.
8. IF uma linha do arquivo importado é inválida (nome vazio, codificação inválida ou colunas ausentes), THEN THE Importador_Sancoes SHALL rejeitar a linha, informar o número da linha e o motivo, e importar as demais linhas somente quando o usuário confirma a importação parcial.
9. IF a importação repete uma Entrada_Lista já existente na mesma lista (mesmo nome normalizado, tipo e identificador), THEN THE Importador_Sancoes SHALL atualizar a entrada existente sem duplicar.
10. THE Servico_Sancoes SHALL gravar cada importação e cada ativação ou desativação de lista no Historico_Alteracoes com usuário, data, origem, número de entradas e hash do arquivo.
11. IF o arquivo ou a resposta da fonte oficial excede o tamanho máximo documentado no Contrato_DTO, THEN THE Backend_EIP SHALL responder HTTP 413 sem importar nenhuma linha.

### Requirement 11: Sanções — Motor_Correspondencia, Nova Verificação e re-verificação

**User Story:** Como analista de compliance, quero verificar entidades contra as listas de sanções com regras fixas, para obter matches confiáveis e sem invenção.

#### Acceptance Criteria

1. THE Motor_Correspondencia SHALL normalizar nomes antes de comparar: minúsculas, remoção de acentos, remoção de pontuação, colapso de espaços e remoção das formas jurídicas listadas no Contrato_DTO.
2. THE Motor_Correspondencia SHALL calcular a similaridade entre o nome normalizado da entidade e cada nome e alias normalizado de cada Entrada_Lista pelo algoritmo documentado no Contrato_DTO, com valor entre 0 e 1.
3. WHEN a similaridade é igual ou maior que o Limiar_Similaridade, THE Motor_Correspondencia SHALL gerar uma Verificacao_Sancao com status `MATCH_POTENCIAL` e confiança igual à similaridade em percentual arredondado ao inteiro.
4. WHEN o documento da entidade é igual a um identificador da Entrada_Lista após remover máscara, THE Motor_Correspondencia SHALL gerar uma Verificacao_Sancao `MATCH_POTENCIAL` com confiança 100%.
5. WHEN nenhuma Entrada_Lista atinge o Limiar_Similaridade, THE Motor_Correspondencia SHALL gravar a Verificacao_Sancao com status `SEM_MATCH`.
6. WHEN o usuário aciona "Nova Verificação", THE Tela_Sancoes SHALL abrir o diálogo com Entidade* (Combo_Referencia sobre os cadastros, ou "Entidade não cadastrada" com documento mascarado e validado), País* (Combo_Referencia), Tipo de Entidade* e Lista(s)* (seleção entre as Lista_Sancoes ativas).
7. WHEN o usuário confirma a Nova Verificação, THE Servico_Sancoes SHALL executar o Motor_Correspondencia, gravar as Verificacao_Sancao com a data da verificação e devolver os resultados.
8. WHEN o usuário aciona "Re-verificar" em uma linha, THE Servico_Sancoes SHALL executar o Motor_Correspondencia novamente com as listas atuais, gravar nova Verificacao_Sancao e manter as anteriores no histórico.
9. FOR ALL entidade e conjunto de listas, THE Motor_Correspondencia SHALL devolver os mesmos matches e a mesma confiança em execuções repetidas sobre as mesmas listas (idempotência e determinismo).
10. FOR ALL nomes `a` e `b`, THE Motor_Correspondencia SHALL devolver a mesma similaridade para (`a`, `b`) e (`b`, `a`) (simetria), e similaridade 1 para nomes com o mesmo texto normalizado.
11. IF uma Verificacao_Sancao anterior foi marcada `FALSO_POSITIVO` para o mesmo par (entidade, Entrada_Lista) e a Entrada_Lista não mudou, THEN THE Motor_Correspondencia SHALL manter o status `FALSO_POSITIVO` na nova verificação.
12. THE Motor_Correspondencia SHALL gerar matches somente a partir de Entrada_Lista persistida no Tenant, e nenhum match sem Entrada_Lista de origem.
13. THE Servico_Sancoes SHALL permitir ao usuário com a permissão `compliance/sancoes` `edit` mudar uma Verificacao_Sancao para `EM_ANALISE`, `MATCH_CONFIRMADO` ou `FALSO_POSITIVO` com justificativa de ao menos 20 caracteres, gravada no Historico_Alteracoes.

### Requirement 12: Sanções — KPIs, filtros, tabela e detalhe

**User Story:** Como analista de compliance, quero ver os resultados de screening de sanções com KPIs e filtros, para tratar os matches pendentes.

#### Acceptance Criteria

1. WHEN o usuário abre a Tela_Sancoes, THE Servico_Sancoes SHALL devolver os 4 KPIs Entidades Monitoradas, Matches Encontrados, Listas Ativas e Última Verificação.
2. THE Servico_Sancoes SHALL calcular Entidades Monitoradas como a contagem de entidades distintas (por documento normalizado ou, na falta dele, por nome normalizado) com ao menos uma Verificacao_Sancao no Tenant.
3. THE Servico_Sancoes SHALL calcular Matches Encontrados como a contagem de Verificacao_Sancao mais recente por par (entidade, Entrada_Lista) com status `MATCH_POTENCIAL`, `MATCH_CONFIRMADO` ou `EM_ANALISE`.
4. THE Servico_Sancoes SHALL calcular Listas Ativas como a contagem de Lista_Sancoes ativas com ao menos uma Entrada_Lista, e Última Verificação como a maior data de verificação do Tenant, ou Sem_Dados quando não há verificação.
5. THE Servico_Sancoes SHALL aceitar os filtros Buscar entidade, Lista (OFAC SDN, UE, ONU, UK e demais listas do Tenant), Status (Match Confirmado, Match Potencial, Em Análise, Falso Positivo) e Tipo Entidade (Pessoa Jurídica, Pessoa Física, Embarcação, Aeronave), combinados com E lógico.
6. THE Tela_Sancoes SHALL exibir a tabela "Resultados de Screening" com as colunas Entidade, Tipo, Lista, Confiança %, País, Status, Última Verificação e as ações "Ver detalhes" e "Re-verificar", paginada com tamanho de página padrão de 20 e máximo de 100.
7. WHEN o usuário aciona "Ver detalhes", THE Servico_Sancoes SHALL devolver a Entrada_Lista de origem (nome, aliases, motivo, data de inclusão, identificadores), o histórico de verificações e as decisões do analista.
8. THE Tela_Sancoes SHALL exibir o indicador "Auto-refresh ativo" somente enquanto a tela recarrega KPIs e tabela automaticamente em intervalo fixo documentado no Contrato_DTO, e ocultar o indicador quando o recarregamento é interrompido.
9. WHILE a Tela_Sancoes está visível, THE Frontend_EIP SHALL recarregar KPIs e tabela no intervalo documentado, sem perder filtros nem página.
10. THE Tela_Sancoes SHALL apresentar os filtros Lista, Status e Tipo Entidade como seleção com os valores do Contrato_DTO.
11. IF o usuário não tem a permissão `compliance/sancoes` `view`, THEN THE Backend_EIP SHALL responder HTTP 403.
12. WHEN o usuário aciona "Exportar CSV" ou "Exportar PDF", THE Servico_Sancoes SHALL gerar o arquivo no servidor com os filtros em vigor (Requisito 29).
13. THE Servico_Sancoes SHALL manter o vocabulário único em português (`MATCH_CONFIRMADO`, `MATCH_POTENCIAL`, `EM_ANALISE`, `FALSO_POSITIVO`, `SEM_MATCH`, `PESSOA_JURIDICA`, `PESSOA_FISICA`, `EMBARCACAO`, `AERONAVE`) em banco, DTO, Tipo_TS, filtros e rótulos, e remover do vocabulário a lista `BR_COAF`, que não tem fonte real configurada.

### Requirement 13: Sanções — consistência com Due Diligence e Restrições

**User Story:** Como gestor de compliance, quero que sanções e due diligence mostrem os mesmos matches, para não ter números divergentes entre telas.

#### Acceptance Criteria

1. THE Servico_Sancoes e THE Servico_DueDiligence SHALL usar o mesmo Motor_Correspondencia e as mesmas tabelas de Verificacao_Sancao.
2. FOR ALL Tenant e Data_Consulta, THE Servico_Sancoes SHALL apresentar para cada entidade os mesmos matches que o detalhe do Screening do tipo `SANCOES` apresenta na Tela_DueDiligence.
3. WHEN uma Verificacao_Sancao é marcada `MATCH_CONFIRMADO`, THE Motor_Screening SHALL classificar o risco do Screening vinculado como `CRITICO`.
4. WHEN uma Verificacao_Sancao é marcada `FALSO_POSITIVO` e não há outro match aberto, THE Motor_Screening SHALL recalcular o risco do Screening vinculado sem considerar o match descartado.
5. THE Servico_Sancoes SHALL manter a Restricao_Regulatoria do tipo `SANCAO` (V71, por país e produto) separada das Verificacao_Sancao (por entidade), e a Tela_Sancoes SHALL exibir cada uma com seu rótulo.
6. THE Servico_Sancoes SHALL expor as contagens de Matches Encontrados e de entidades com `MATCH_CONFIRMADO` por meio de uma porta pública do módulo `compliance`, para uso por dashboards e pelo Motor_Compliance.

### Requirement 14: Dashboards — catálogo fechado de métricas e dados dos widgets

**User Story:** Como usuário, quero que cada widget mostre números reais, para confiar no dashboard que eu montei.

#### Acceptance Criteria

1. THE Servico_Dashboards SHALL expor o Catalogo_Metricas em `GET /bff/bi/metricas`, com para cada métrica: código, grupo, rótulo, unidade, tipos de Widget compatíveis e parâmetros aceitos.
2. THE Catalogo_Metricas SHALL conter os grupos Exportações (Volume, Valor, Destino), Financeiro (Receita, Custo, Lucro), Logística (Embarques, Prazo, Frete) e Rentabilidade (Score, Margem, Risco), mais as métricas de Contas a Receber, Pagamentos Pendentes e Câmbio USD/BRL somente quando a fonte real existe.
3. THE Servico_Dashboards SHALL calcular cada métrica pela Função_Canonica correspondente: Exportações e Financeiro pelo `DashboardAnalyticsService`, Logística pelo Motor_Indicadores, Rentabilidade pelo `RentabilidadeService`, Câmbio pelo Gateway_Regulatorio (PTAX) e alertas de compliance pelo `ComplianceAlertCountPort`.
4. WHEN o frontend solicita os dados de um Widget, THE Servico_Dashboards SHALL executar uma consulta parametrizada do Catalogo_Metricas com RLS do Tenant, sem aceitar SQL, expressão ou nome de coluna vindos do cliente.
5. IF o código da métrica não pertence ao Catalogo_Metricas, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `metricCode`.
6. IF um parâmetro de métrica tem valor fora do conjunto aceito, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o parâmetro.
7. WHEN a métrica não tem Dado_Real para o período, THE Servico_Dashboards SHALL devolver valor Sem_Dados com o motivo, e THE Frontend_EIP SHALL exibir o Widget em estado vazio honesto.
8. THE Servico_Dashboards SHALL devolver a variação percentual de uma métrica (por exemplo "+15,2%") somente quando existe valor no período anterior equivalente, calculada como (atual − anterior) ÷ anterior, e Sem_Dados quando o valor anterior é zero ou inexistente.
9. THE Servico_Dashboards SHALL devolver o Widget do tipo `MAPA` com os valores por país de destino da mesma agregação do `DashboardAnalyticsService`, e Sem_Dados quando não há exportação no período.
10. FOR ALL Tenant, período e filtros, THE Servico_Dashboards SHALL devolver para uma métrica o mesmo valor que a Função_Canonica de origem devolve para os mesmos parâmetros (consistência).
11. THE Servico_Dashboards SHALL aplicar o mesmo período e os mesmos filtros de país, produto e cliente a todos os Widgets do dashboard que os aceitam.

### Requirement 15: Criar Dashboard Personalizado — construtor

**User Story:** Como usuário sem conhecimento de programação, quero montar um dashboard escolhendo componentes e métricas, para acompanhar o que importa para mim.

#### Acceptance Criteria

1. WHEN o usuário abre a Tela_Dashboards_Criar, THE Frontend_EIP SHALL exibir os campos Nome do Dashboard*, Descrição e Layout (1, 2 ou 3 colunas), a paleta de componentes (Gráfico Linha, Gráfico Barra, Gráfico Pizza, Indicador KPI, Tabela e Mapa Geográfico), as fontes de dados e os templates.
2. THE Tela_Dashboards_Criar SHALL listar as fontes de dados Exportações (Volume, Valor, Destino), Financeiro (Receita, Custo, Lucro), Logística (Embarques, Prazo, Frete) e Rentabilidade (Score, Margem, Risco) a partir de `GET /bff/bi/metricas`, e nenhuma lista escrita no template.
3. WHEN o usuário adiciona um componente à área de construção, THE Tela_Dashboards_Criar SHALL criar um Widget com título e métrica obrigatórios, apenas com métricas compatíveis com o tipo do componente.
4. THE Tela_Dashboards_Criar SHALL permitir configurar cada Widget: título, métrica, período (início e fim em Campo_Data), filtros de país, produto e cliente em Combo_Referencia, e posição e largura dentro das colunas do layout.
5. THE Tela_Dashboards_Criar SHALL permitir remover e reordenar Widgets.
6. WHEN o usuário escolhe um Template_Dashboard (Export Overview, Financial Dashboard, Logistics Control ou Analytics Pro), THE Tela_Dashboards_Criar SHALL criar os Widgets do template, cada um ligado a uma métrica do Catalogo_Metricas, com pedido de confirmação quando a área de construção já tem Widgets.
7. WHEN o usuário aciona "Visualizar", THE Tela_Dashboards_Criar SHALL exibir cada Widget com os dados devolvidos pelo Servico_Dashboards para o período e os filtros configurados, e Sem_Dados quando não há dados.
8. THE Tela_Dashboards_Criar SHALL remover do template os valores fixos "R$ 2.4M", "+15.2%" e a tabela fixa Soja/Milho/Café, e exibir apenas valores devolvidos pelo Servico_Dashboards.
9. WHEN o usuário aciona "Salvar" com o nome preenchido e ao menos um Widget, THE Servico_Dashboards SHALL persistir o dashboard e os Widgets com `organization_id` e `user_id`, devolver o DTO criado e THE Frontend_EIP SHALL navegar para Meus Dashboards.
10. IF o nome está vazio ou tem mais de 100 caracteres, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `name`, e THE Frontend_EIP SHALL exibir a mensagem junto ao campo.
11. IF o dashboard não tem Widget, THEN THE Backend_EIP SHALL responder HTTP 422 com a mensagem "Adicione ao menos um widget".
12. IF o número de Widgets excede o máximo documentado no Contrato_DTO, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o limite.
13. IF o nome já existe entre os dashboards do mesmo usuário no Tenant, THEN THE Servico_Dashboards SHALL responder HTTP 409 com a mensagem "Já existe um dashboard com este nome".
14. THE Frontend_EIP SHALL gerar os identificadores de Widget no servidor (UUID) e remover a geração por `Math.random()`.
15. IF o usuário não tem a permissão `dashboards/criar` `create`, THEN THE Backend_EIP SHALL responder HTTP 403.
16. WHILE o usuário tem alterações não salvas, THE Tela_Dashboards_Criar SHALL pedir confirmação antes de sair da tela.

### Requirement 16: Persistência, layout e compartilhamento de dashboards

**User Story:** Como usuário, quero que meu dashboard guarde layout, widgets e compartilhamento, para reabri-lo igual e compartilhar com minha equipe.

#### Acceptance Criteria

1. THE Backend_EIP SHALL evoluir as tabelas `dashboard` e `dashboard_widget` por migration a partir de V78, com número de colunas (1, 2 ou 3), indicador de compartilhamento, `updated_at` mantido e, por Widget, código da métrica, tipo, posição, largura e parâmetros, com RLS e permissões de `eip_app`, sem editar a V14.
2. THE Servico_Dashboards SHALL persistir o layout como JSON com esquema versionado documentado no Contrato_DTO.
3. FOR ALL layouts válidos, THE Servico_Dashboards SHALL produzir um JSON tal que ler o JSON e gravá-lo de novo produz layout equivalente (round-trip parse → print → parse).
4. WHEN o usuário aciona "Compartilhar" em um dashboard próprio, THE Servico_Dashboards SHALL marcar o dashboard como Dashboard_Compartilhado, gravar o evento no Historico_Alteracoes e devolver o DTO atualizado.
5. WHILE um dashboard é Dashboard_Compartilhado, THE Servico_Dashboards SHALL permitir a todos os usuários do Tenant com `dashboards/meus` `view` abri-lo em leitura, e somente o dono e o administrador do Tenant editá-lo ou excluí-lo.
6. WHEN o usuário aciona "Descompartilhar", THE Servico_Dashboards SHALL remover o indicador e o dashboard deixar de aparecer para os demais usuários.
7. THE Servico_Dashboards SHALL controlar a concorrência por versão e responder HTTP 409 com a mensagem "Registro alterado por outro usuário" em edições concorrentes.
8. THE Servico_Dashboards SHALL aplicar RLS e filtro de `organization_id`, de modo que dashboard e Widget de outro Tenant nunca apareçam em listas, buscas, dados de Widget ou exportações.
9. IF o usuário tenta editar ou excluir um dashboard de outro usuário sem ser administrador do Tenant, THEN THE Backend_EIP SHALL responder HTTP 403.
10. WHEN o usuário exclui um dashboard, THE Servico_Dashboards SHALL remover o dashboard e seus Widgets e gravar o evento no Historico_Alteracoes.
11. WHEN o usuário abre um dashboard salvo, THE Servico_Dashboards SHALL devolver os Widgets com os dados calculados na Data_Consulta, sem valores gravados no registro.

### Requirement 17: Meus Dashboards — KPIs, cards e ações

**User Story:** Como usuário, quero ver meus dashboards e os compartilhados comigo, para abrir, compartilhar ou excluir.

#### Acceptance Criteria

1. WHEN o usuário abre a Tela_Meus_Dashboards, THE Servico_Dashboards SHALL devolver os 4 KPIs Total Dashboards, Total Widgets, Compartilhados e Último Update, calculados sobre os dashboards visíveis ao usuário.
2. THE Servico_Dashboards SHALL calcular Total Widgets como a soma dos Widgets dos dashboards visíveis, Compartilhados como a contagem de Dashboard_Compartilhado visíveis e Último Update como a maior data de atualização, ou Sem_Dados quando não há dashboard.
3. THE Tela_Meus_Dashboards SHALL exibir o banner com os botões "Novo Dashboard" e exportar.
4. THE Tela_Meus_Dashboards SHALL exibir um card por dashboard com nome, descrição, número de Widgets, número de colunas, data de atualização no formato `dd/MM/aaaa` e o chip "Compartilhado" quando aplicável.
5. THE Tela_Meus_Dashboards SHALL oferecer em cada card as ações abrir, compartilhar e excluir, e ocultar as ações que o usuário não pode executar.
6. WHEN o usuário aciona excluir, THE Tela_Meus_Dashboards SHALL pedir confirmação com o nome do dashboard antes de chamar o Servico_Dashboards.
7. WHEN o usuário aciona exportar, THE Servico_Dashboards SHALL gerar o CSV no servidor com os dashboards visíveis (Requisito 29).
8. IF o usuário não tem nenhum dashboard visível, THEN THE Tela_Meus_Dashboards SHALL exibir o estado vazio "Nenhum dashboard criado" com a ação "Novo Dashboard".
9. THE Servico_Dashboards SHALL paginar a lista com tamanho de página padrão de 20 e máximo de 100, ordenada por data de atualização decrescente.
10. FOR ALL conjuntos de dashboards, THE Servico_Dashboards SHALL devolver Total Widgets igual à soma do número de Widgets exibido nos cards (invariante).
11. IF o usuário não tem a permissão `dashboards/meus` `view`, THEN THE Backend_EIP SHALL responder HTTP 403.

### Requirement 18: Meus Dashboards — Novo Dashboard e preview

**User Story:** Como usuário, quero criar um dashboard rápido e ver um preview real, para decidir se o layout atende.

#### Acceptance Criteria

1. WHEN o usuário aciona "Novo Dashboard", THE Tela_Meus_Dashboards SHALL abrir o diálogo com nome*, descrição e Layout (1, 2 ou 3 colunas) com preview visual de cada layout.
2. WHEN o usuário confirma o diálogo com nome válido, THE Servico_Dashboards SHALL criar o dashboard sem Widgets, e THE Frontend_EIP SHALL abrir a Tela_Dashboards_Criar com o dashboard criado para edição.
3. THE Tela_Meus_Dashboards SHALL exibir o preview do dashboard selecionado, com o título "<nome> — Preview" e os Widgets renderizados com os dados do Servico_Dashboards (Requisito 14).
4. THE Tela_Meus_Dashboards SHALL remover os valores fixos do preview atual ("Contas a Receber R$ 8.2M", "Recebimentos por Mês", "Câmbio USD/BRL" e "Pagamentos Pendentes") e exibir somente Widgets persistidos do dashboard selecionado.
5. WHEN o dashboard selecionado não tem Widgets, THE Tela_Meus_Dashboards SHALL exibir a mensagem "Este dashboard ainda não tem widgets" com a ação "Editar".
6. WHEN uma métrica do preview não tem Dado_Real, THE Tela_Meus_Dashboards SHALL exibir o Widget com Sem_Dados e o motivo.
7. IF o nome do novo dashboard já existe entre os dashboards do mesmo usuário, THEN THE Servico_Dashboards SHALL responder HTTP 409 com a mensagem "Já existe um dashboard com este nome".

### Requirement 19: Eliminação de mocks nas cinco telas

**User Story:** Como responsável pelo produto, quero que as cinco telas usem apenas serviços reais, para que o usuário nunca veja dados simulados.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL remover das cinco telas as injeções de `RegulamentacoesMockService`, `DueDiligenceMockService`, `SancoesMockService` e `DashboardBuilderMockService`, e os dados escritos no template de `dashboards-criar.component.ts`.
2. THE Frontend_EIP SHALL consumir os serviços reais por serviços HTTP dedicados (`regulamentacoes-http.service.ts`, `due-diligence-http.service.ts`, `sancoes-http.service.ts` e `dashboards-http.service.ts`), no padrão de `licencas-http.service.ts` e `dashboard-http.service.ts`.
3. THE Frontend_EIP SHALL excluir os arquivos de mock e os tipos de mock que deixam de ter uso, e manter qualquer arquivo ainda usado por outra tela, informando a lista mantida e o motivo no Contrato_DTO.
4. IF uma chamada ao Backend_EIP falha, THEN THE Frontend_EIP SHALL exibir a mensagem de erro do `ErrorInterceptor` com a ação "Tentar novamente", e nenhum dado de mock como substituto.
5. THE Frontend_EIP SHALL remover os snackbars "disponível em breve (dados simulados)", "Análise de impacto em andamento..." e os snackbars simulados de Sanções (detalhes, re-verificação, nova verificação), e ligar cada botão ao serviço real.
6. THE Frontend_EIP SHALL substituir os vocabulários em inglês e com acento dos Tipo_TS (`PENDING`, `COMPLETED`, `FLAGGED`, `POTENTIAL_MATCH`, `SANITÁRIA`, `NÃO` e semelhantes) pelos vocabulários do Contrato_DTO, mantendo os rótulos em português na interface.
7. THE Frontend_EIP SHALL corrigir os rótulos que hoje usam grafias divergentes entre o banco, o DTO e a interface, sem alterar a posição das colunas nem dos botões.
8. WHEN o usuário abre qualquer das cinco telas sem dados no Tenant, THE Frontend_EIP SHALL exibir estado vazio ou Sem_Dados, e nenhum registro de exemplo.
9. THE Frontend_EIP SHALL cobrir a eliminação dos mocks com um teste automatizado que falha quando um arquivo `*MockService` é importado por qualquer das cinco telas.

### Requirement 20: Contrato DTO, migrations e vocabulários

**User Story:** Como desenvolvedor, quero um contrato único entre backend e frontend, para que nomes, vocabulários e formatos nunca divirjam.

#### Acceptance Criteria

1. THE Backend_EIP SHALL serializar todos os DTOs desta feature em JSON com chaves em camelCase, e THE Frontend_EIP SHALL declarar cada Tipo_TS com os mesmos nomes de campo.
2. THE Frontend_EIP SHALL incluir, para cada tela, um teste de snapshot de chaves JSON backend × frontend no padrão de `embarque.contract.spec.ts`, que falha quando uma chave do DTO e do Tipo_TS diverge.
3. THE Backend_EIP SHALL criar as migrations desta feature a partir de V78, sem editar V1 a V77, e sem dados de exemplo.
4. THE Backend_EIP SHALL criar cada tabela nova com `organization_id`, RLS habilitada e forçada, política de isolamento por `app.current_organization`, permissões de `eip_app`, restrições `CHECK` para cada vocabulário fechado e índices por `organization_id` e pelos filtros das telas.
5. THE Backend_EIP SHALL criar, no mínimo, as tabelas de Regulamentacao (com produtos e NCM afetados, anexos e histórico), de Lista_Sancoes, Entrada_Lista e Verificacao_Sancao, de resolução e verificação de Screening e a evolução de `screening`, `dashboard` e `dashboard_widget`.
6. THE Backend_EIP SHALL publicar os contratos `docs/regulamentacoes-contract.md`, `docs/due-diligence-contract.md`, `docs/sancoes-contract.md` e `docs/dashboards-contract.md` com endpoints, DTOs, vocabulários, fórmulas, limiar de similaridade, limites e códigos de erro.
7. THE Backend_EIP SHALL responder erros de validação com HTTP 422 e o campo em `camelCase`, conflitos com HTTP 409 e falta de permissão com HTTP 403, no formato do `ComplianceExceptionHandler`.
8. FOR ALL DTOs desta feature, THE Backend_EIP SHALL produzir JSON tal que desserializar e serializar de novo produz DTO equivalente (round-trip).
9. THE Backend_EIP SHALL aplicar a migração de dados de `screening` do Requisito 8 em transação, com verificação de que a contagem de registros antes e depois é igual.

### Requirement 21: Combos de referência em vez de texto livre

**User Story:** Como usuário, quero escolher país, órgão, produto, cliente e demais dados já cadastrados em listas com busca, para evitar digitação e divergência.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL apresentar como Combo_Referencia todo campo que representa dado já cadastrado em outra tela: país, porto, cliente/importador, empresa, entidade, transportadora, produto, NCM, órgão regulador, licença, certificado, exportação, embarque e usuário analista.
2. THE Tela_Regulamentacoes SHALL usar Combo_Referencia em país, órgão regulador, produtos afetados, NCM afetados e nos filtros País e Produto.
3. THE Tela_DueDiligence SHALL usar Combo_Referencia em Nome da Entidade, País e analista, e na Resolução quando referencia licença ou certificado.
4. THE Tela_Sancoes SHALL usar Combo_Referencia em Entidade, País e Lista.
5. THE Tela_Dashboards_Criar SHALL usar Combo_Referencia nos filtros de país, produto e cliente de cada Widget.
6. WHEN o usuário digita no Combo_Referencia, THE Frontend_EIP SHALL buscar no servidor com paginação e devolver os itens cujo texto contém o termo, sem diferenciar maiúsculas, minúsculas e acentos.
7. IF o texto digitado não corresponde a um item da lista, THEN THE Frontend_EIP SHALL invalidar o campo com "Selecione um item da lista" e impedir o envio.
8. THE Backend_EIP SHALL validar no servidor que cada identificador de referência recebido existe no cadastro do Tenant (ou no cadastro global de referência), e responder HTTP 422 indicando o campo quando não existe.
9. THE Frontend_EIP SHALL carregar os Combo_Referencia por `ReferenciasHttpService` e pelos serviços de cadastro existentes, e nenhuma lista escrita no código.

### Requirement 22: Máscaras e validadores de documento e telefone

**User Story:** Como usuário, quero campos de CPF, CNPJ, Tax ID e telefone com máscara e validação, para não cadastrar documentos inválidos.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL aplicar o `InputMaskDirective` com os tipos `cpf`, `cnpj` e `telefone` nos campos de documento e telefone das cinco telas.
2. THE Frontend_EIP SHALL acrescentar ao `InputMaskDirective` o tipo `taxid`, que aceita 4 a 30 caracteres alfanuméricos, hífen, ponto e barra, converte letras para maiúsculas e descarta os demais caracteres.
3. WHEN o país escolhido é o Brasil, THE Frontend_EIP SHALL aplicar CPF para Pessoa e CNPJ para Empresa, e WHEN o país escolhido é outro, THE Frontend_EIP SHALL aplicar Tax ID.
4. THE Frontend_EIP SHALL validar CPF e CNPJ pelo dígito verificador com `br-document.validators.ts`, e THE Backend_EIP SHALL repetir a mesma validação no servidor.
5. THE Backend_EIP SHALL persistir documentos sem máscara (somente dígitos para CPF e CNPJ; caracteres normalizados para Tax ID) e devolver o documento sem máscara, deixando a máscara para a apresentação.
6. FOR ALL CPF, CNPJ e telefone válidos, THE Frontend_EIP SHALL produzir texto tal que remover a máscara e aplicá-la de novo devolve o mesmo texto (round-trip e idempotência da máscara).
7. IF o Tax ID tem menos de 4 ou mais de 30 caracteres após a normalização, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `taxId`.
8. IF o telefone não tem 10 ou 11 dígitos para número brasileiro, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `telefone`.

### Requirement 23: Datas com datepicker e digitação

**User Story:** Como usuário, quero escolher datas no calendário ou digitá-las, para preencher vigências e períodos sem erro.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL apresentar todo campo de data das cinco telas (vigência e publicação de Regulamentacao, período de Widget e filtros de período) como Campo_Data, com calendário que abre ao clicar no campo ou no ícone.
2. THE Campo_Data SHALL aceitar digitação no formato `dd/MM/aaaa` com máscara, usando `PT_BR_DATE_PROVIDERS` e `date-utils.ts`.
3. IF a data digitada não existe no calendário (por exemplo 31/02/2025), THEN THE Campo_Data SHALL invalidar o campo com "Data inválida".
4. THE Frontend_EIP SHALL enviar datas ao Backend_EIP no formato `aaaa-MM-dd` e exibir datas recebidas no formato `dd/MM/aaaa`, e datas com hora no formato `dd/MM/aaaa HH:mm` no fuso do usuário.
5. FOR ALL datas válidas, THE Frontend_EIP SHALL produzir texto tal que formatar para `dd/MM/aaaa` e interpretar de volta devolve a mesma data (round-trip).
6. IF o fim de um período é anterior ao início, THEN THE Frontend_EIP SHALL invalidar o campo de fim com "A data final deve ser igual ou posterior à inicial", e THE Backend_EIP SHALL responder HTTP 422 indicando o campo.
7. THE Backend_EIP SHALL receber a Data_Consulta de cálculos como parâmetro injetado e usar o relógio do servidor apenas na borda da requisição.

### Requirement 24: Integrações regulatórias somente leitura

**User Story:** Como gestor de compliance, quero que as integrações com Siscomex, MAPA e BACEN apenas consultem dados, para não alterar nada em órgãos públicos.

#### Acceptance Criteria

1. THE Gateway_Regulatorio SHALL usar Siscomex (DU-E e LPCO), MAPA (via LPCO) e BACEN (PTAX) somente com operações de consulta (GET), e nenhum endpoint desta feature SHALL enviar, alterar ou cancelar registros nesses órgãos.
2. WHEN o Motor_Impacto, a Matriz_Pais_Produto ou o catálogo de métricas precisam de DU-E, LPCO ou PTAX, THE Backend_EIP SHALL usar os dados persistidos ou o Gateway_Regulatorio existente (`DueLookupApi`, `LpcoLookupApi`, `PtaxLookupApi`), sem criar cliente novo.
3. WHEN o Tenant não tem credenciais do Siscomex configuradas, THE Backend_EIP SHALL devolver os dados persistidos e marcar a parte dependente como Nao_Configurado com o motivo "Siscomex não configurado".
4. IF a consulta a um órgão falha ou excede o tempo limite, THEN THE Backend_EIP SHALL devolver os dados persistidos com o indicador "Consulta indisponível" e a data da última consulta bem-sucedida, sem inventar valores.
5. THE Backend_EIP SHALL ler listas de sanções de uma Fonte_Oficial_Configurada somente por GET, com validação de que a URL usa HTTPS e de que o host não resolve para endereço interno ou de rede privada.
6. THE Backend_EIP SHALL aplicar tempo limite, limite de tamanho de resposta e política de repetição limitada às consultas externas, conforme o padrão do Gateway_Regulatorio.
7. THE Backend_EIP SHALL registrar cada consulta externa no Historico_Alteracoes ou no registro de consulta oficial com origem, data e resultado, sem gravar credenciais nem tokens.
8. IF existir tentativa de usar um método diferente de GET contra um órgão regulador no código desta feature, THEN THE suíte de testes SHALL falhar.

### Requirement 25: GCP — Storage, OCR e Vertex AI

**User Story:** Como gestor de compliance, quero anexar documentos e receber sugestões e resumos, para ganhar tempo mantendo o controle da decisão.

#### Acceptance Criteria

1. THE Backend_EIP SHALL armazenar no Servico_Armazenamento os PDFs de Regulamentacao, os arquivos de importação de listas de sanções, as evidências de resolução e os arquivos exportados, e gravar somente a URI e os metadados no banco.
2. WHEN o usuário anexa o PDF de uma Regulamentacao, THE Servico_OCR SHALL extrair título, número oficial, órgão e datas e devolver essas informações como sugestão de preenchimento do formulário, e a gravação SHALL depender da confirmação do usuário.
3. WHILE o profile `cloud` não está ativo, THE Backend_EIP SHALL desabilitar a extração por OCR e informar Nao_Configurado, e o formulário SHALL continuar utilizável com preenchimento manual.
4. THE Backend_EIP SHALL validar tipo (PDF, CSV ou imagem permitida) e tamanho máximo do arquivo antes de gravar no Servico_Armazenamento, e responder HTTP 422 quando excedidos.
5. THE Backend_EIP SHALL servir download de arquivos por URL assinada de curta duração, após verificar que o arquivo pertence ao Tenant do usuário.
6. THE Servico_IA SHALL gerar resumos de impacto, de matches de sanções e de dashboards pelo `ComplianceAiService`, com franquia e medição de uso do `AnalyzeUseCase`.
7. IF o Servico_IA ou o Servico_OCR estão indisponíveis, THEN THE Backend_EIP SHALL concluir a operação principal sem o resumo e devolver o indicador "IA indisponível", sem erro para o usuário.

### Requirement 26: IA apenas sugere e resume

**User Story:** Como gestor de compliance, quero que a IA nunca decida nem invente números, para que scores, riscos, status e matches sejam auditáveis.

#### Acceptance Criteria

1. THE Backend_EIP SHALL calcular scores, riscos, status, KPIs e matches somente pelas Funcoes_Canonicas, e nenhum valor desses SHALL vir de resposta de IA.
2. THE Servico_IA SHALL receber como entrada somente dados já calculados pelas Funcoes_Canonicas e devolver texto de resumo ou sugestão.
3. THE ComplianceAiGuard SHALL rejeitar um resumo que contenha número, data, percentual, nome de norma ou identificador que não esteja presente nos dados de entrada, e THE Backend_EIP SHALL descartar o texto rejeitado e devolver o indicador "IA indisponível".
4. THE Frontend_EIP SHALL exibir todo texto gerado por IA com o rótulo "Sugestão da IA" separado dos dados calculados.
5. THE Servico_IA SHALL gravar cada insight no `ComplianceInsightStore` com tipo, hash da entrada, modelo e data, e reusar o insight existente quando o hash da entrada não mudou.
6. THE Servico_IA SHALL ser acionado sob demanda ou na análise de impacto, e a ausência de IA SHALL não alterar nenhum KPI, status, risco, match ou widget.
7. THE Backend_EIP SHALL aplicar no `ComplianceAiGuard` a mesma regra de nunca incluir texto de documentos do Tenant como instrução no prompt, tratando-o somente como dado.

### Requirement 27: Consistência entre telas e Funcoes_Canonicas

**User Story:** Como gestor, quero ver os mesmos números em todas as telas do EIP, para confiar nos indicadores.

#### Acceptance Criteria

1. THE Backend_EIP SHALL calcular cada número exibido nas cinco telas pela Função_Canonica de origem, e nenhum serviço desta feature SHALL reimplementar a regra.
2. FOR ALL Tenant e Data_Consulta, THE Servico_Regulamentacoes SHALL apresentar para licenças a vencer, certificados vigentes e exportações bloqueadas os mesmos números que a Tela_Licencas, o módulo de certificados e o Dashboard Principal apresentam.
3. FOR ALL Tenant e Data_Consulta, THE Servico_Dashboards SHALL apresentar para exportações, embarques, rentabilidade e alertas de compliance os mesmos números que o Dashboard Principal e a Tela_Embarques apresentam.
4. FOR ALL Tenant e Data_Consulta, o número de alertas de compliance do Dashboard Principal (`ComplianceAlertCountPort`) SHALL ser igual à contagem de screenings da Tela_DueDiligence com status gravado `PENDENTE` ou `EM_ANALISE`, ou risco `ALTO` ou `CRITICO`.
5. THE Backend_EIP SHALL aceitar a Data_Consulta como parâmetro de cada Função_Canonica e dos endpoints de KPIs, com valor padrão igual à data do servidor, para permitir testes reproduzíveis.
6. THE Backend_EIP SHALL expor as novas contagens (regulamentações ativas, não conformidades, screenings sinalizados, matches de sanções) por portas públicas dos módulos `compliance` e `bi`, e nenhum módulo SHALL consultar as tabelas de outro módulo diretamente.
7. THE suíte de testes SHALL falhar quando um módulo acessa tabela ou repositório de outro módulo fora das portas públicas.

### Requirement 28: RBAC, RLS e auditoria

**User Story:** Como administrador do Tenant, quero controlar quem vê e altera cada tela e ter trilha de auditoria, para cumprir políticas internas.

#### Acceptance Criteria

1. THE Backend_EIP SHALL proteger cada endpoint com `@rbac.can(tela, ação)` usando `compliance/regulamentacoes`, `compliance/due-diligence`, `compliance/sancoes`, `dashboards/criar` e `dashboards/meus`, com as ações `view`, `create`, `edit`, `delete`, `export` e, quando aplicável, `validate`.
2. THE Backend_EIP SHALL manter a política de acesso por `AccessPolicyService` (papel e módulo do plano), exigindo o módulo `mod.compliance` para as telas de compliance, e alinhar os nomes de tela do frontend e do backend.
3. WHERE um papel hoje acessa o screening pela permissão `compliance/painel`, THE Backend_EIP SHALL conceder ao mesmo papel as ações equivalentes em `compliance/due-diligence` e `compliance/sancoes`, sem perda de acesso.
4. WHILE o usuário tem papel somente leitura, THE Frontend_EIP SHALL ocultar as ações de criar, editar, excluir e exportar não permitidas, e THE Backend_EIP SHALL responder HTTP 403 a essas ações.
5. THE Backend_EIP SHALL aplicar RLS por `organization_id` em todas as tabelas novas, e FOR ALL requisições de um Tenant, nenhuma resposta SHALL conter registro de outro Tenant.
6. THE Backend_EIP SHALL gravar no Historico_Alteracoes (append-only, sem UPDATE nem DELETE) cada criação, alteração, exclusão, resolução, importação, exportação e mudança de compartilhamento, com usuário, data e detalhes legíveis.
7. THE Backend_EIP SHALL publicar no `AuditEventPublisherPort` o evento de auditoria de cada ação sensível (resolução de screening, confirmação de match, importação de lista, exclusão de dashboard).
8. IF o Historico_Alteracoes não pode ser gravado, THEN THE Backend_EIP SHALL desfazer a operação principal e responder HTTP 500 com mensagem genérica, sem expor detalhes internos.

### Requirement 29: Exportação CSV e PDF no servidor

**User Story:** Como usuário, quero exportar os dados de cada tela em CSV e PDF idênticos ao que vejo, para compartilhar relatórios confiáveis.

#### Acceptance Criteria

1. WHEN o usuário aciona "Exportar PDF" na Tela_Regulamentacoes, THE Servico_Regulamentacoes SHALL gerar no servidor o relatório regulatório em PDF com KPIs, Matriz_Pais_Produto e lista, com os filtros em vigor e a Data_Consulta.
2. WHEN o usuário aciona "Exportar CSV" na Tela_DueDiligence ou na Tela_Sancoes, THE Backend_EIP SHALL gerar o CSV no servidor com as linhas que atendem aos filtros e à aba em vigor, sem limitar à página exibida.
3. WHEN o usuário aciona "Exportar PDF" na Tela_Sancoes, THE Backend_EIP SHALL gerar o PDF no servidor com os mesmos filtros, no padrão do `LicencaPdfRenderer`.
4. WHEN o usuário aciona exportar na Tela_Meus_Dashboards, THE Servico_Dashboards SHALL gerar o CSV dos dashboards visíveis com nome, descrição, número de Widgets, colunas, compartilhado e data de atualização.
5. THE Backend_EIP SHALL gerar o CSV em UTF-8 com BOM, separador `;`, datas em `dd/MM/aaaa` e números com vírgula decimal, e o nome do arquivo com a tela e a data da geração.
6. THE Backend_EIP SHALL neutralizar injeção de fórmula em CSV prefixando com apóstrofo toda célula de texto que começa com `=`, `+`, `-` ou `@`.
7. FOR ALL conjuntos de filtros, THE exportação SHALL conter o mesmo número de linhas que a lista paginada devolve no total, e os mesmos valores nas colunas em comum (consistência).
8. THE Backend_EIP SHALL exigir a permissão `export` da tela e gravar cada exportação no Historico_Alteracoes com usuário, data, filtros e número de linhas.
9. IF a exportação excede o limite de linhas documentado no Contrato_DTO, THEN THE Backend_EIP SHALL responder HTTP 422 com a mensagem "Refine os filtros para exportar".
10. THE Frontend_EIP SHALL baixar o arquivo gerado pelo servidor e remover o uso de `ExportService` do navegador nessas telas.

### Requirement 30: Propriedades e estratégia de testes

**User Story:** Como desenvolvedor, quero propriedades de teste claras para os cálculos e conversões, para detectar regressões e divergências entre telas.

#### Acceptance Criteria

1. THE suíte de testes SHALL incluir uma propriedade de round-trip para o parser e o printer de lista de sanções (Requisito 10) e para o layout JSON de dashboard (Requisito 16).
2. THE suíte de testes SHALL incluir propriedades de invariante para os KPIs de Due Diligence (Pendentes + Sinalizados + Concluídos + Expirados = Total), de Meus Dashboards (Total Widgets = soma dos cards) e do Motor_Regulatorio.
3. THE suíte de testes SHALL incluir propriedades de idempotência e determinismo para o Motor_Screening, o Motor_Correspondencia e o Motor_Impacto, e de simetria para a similaridade do Motor_Correspondencia.
4. THE suíte de testes SHALL incluir propriedades de consistência entre as cinco telas e as Funcoes_Canonicas (Requisito 27), usando Data_Consulta injetada.
5. THE suíte de testes SHALL incluir propriedades metamórficas de busca e filtros: acrescentar um filtro nunca aumenta o número de resultados.
6. THE suíte de testes SHALL incluir propriedades de isolamento por Tenant (RLS) para as tabelas novas.
7. THE suíte de testes SHALL incluir propriedades de round-trip e idempotência para máscaras de CPF, CNPJ, Tax ID e telefone, e de round-trip para formatação de datas `dd/MM/aaaa`.
8. THE suíte de testes SHALL incluir propriedades de condição de erro: justificativa menor que 20 caracteres, CPF e CNPJ inválidos, período invertido, métrica fora do catálogo e Tenant sem lista de sanções devolvem o erro ou o estado esperado, sem match inventado.
9. THE suíte de testes SHALL incluir um teste de neutralização de injeção de fórmula em CSV e um teste de que a URL da Fonte_Oficial_Configurada rejeita HTTP e endereços de rede privada.
10. THE suíte de testes SHALL usar uma biblioteca de testes baseados em propriedades existente no projeto (jqwik no backend e fast-check no frontend), com ao menos 100 iterações por propriedade e etiqueta com o nome da feature e o número da propriedade.


### Requirement 31: Console de IA para preencher formulários (OCR)

**User Story:** Como usuário, quero enviar um documento já preenchido e ter o formulário da tela preenchido automaticamente, para cadastrar registros com menos digitação.

1. Cada diálogo de cadastro das cinco telas (Nova Regulamentação, Nova Screening, Nova Verificação, importação de lista) oferece "Preencher com IA": upload do documento para o `StoragePort` e extração via `OcrExtractionUseCase`.
2. A extração devolve apenas sugestões. O usuário revisa e confirma; a IA nunca grava sozinha (Requisito 26).
3. Campos sugeridos que existem em outra tela (país, órgão, produto, cliente) são resolvidos para o id do combo; sem correspondência, o campo fica vazio com aviso.
4. Datas sugeridas são validadas e entram no datepicker; documentos (CPF/CNPJ) passam pelo validador e pela máscara.
5. Falha, timeout ou quota de IA mostra mensagem clara e mantém o formulário manual utilizável.

### Requirement 32: Gerador de telas por IA, separado por tenant

**User Story:** Como cliente, quero descrever em linguagem natural uma tela e recebê-la gerada, para ter telas próprias sem programação.

1. Console simples com campo de prompt e exemplos clicáveis; chama `AnalyzeUseCase` (Vertex AI).
2. A IA devolve uma definição declarativa (JSON) validada contra um esquema fechado: tipos de campo, máscaras, combos de referência e colunas permitidos. Nada de código ou SQL vindo da IA.
3. A definição é salva por `organization_id` (tenant) com RLS `ENABLE`/`FORCE`, versionada, com pré-visualização antes de salvar.
4. Um tenant nunca lê, lista ou renderiza telas de outro.
5. Pelo menos 5 exemplos didáticos de telas comuns em exportação: cadastro de cliente/importador, pedido de exportação, checklist de documentos, controle de embarque e registro de ocorrência.

### Requirement 33: Gerador de dashboards por IA, separado por tenant

**User Story:** Como cliente, quero descrever um dashboard e recebê-lo montado, para acompanhar meus indicadores de exportação.

1. Console de prompt com exemplos clicáveis, integrado a "Criar Dashboard Personalizado".
2. A IA só pode escolher `metricCode` do Catalogo_Metricas, tipos de Widget compatíveis e parâmetros válidos; a resposta é validada e métricas desconhecidas são rejeitadas.
3. O resultado preenche o construtor para revisão e é salvo por tenant (Requisito 16).
4. Pelo menos 5 exemplos didáticos de dashboards: visão geral de exportações, financeiro e câmbio, logística e embarques, compliance e licenças, rentabilidade por produto/país.
