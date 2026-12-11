# Plano de Implementação: Logística — Embarques, Portos & Terminais, Transportadoras (produção)

## Visão geral

A implementação segue a ordem pedida: primeiro o que é compartilhado pelas três telas (Motor_Indicadores, vocabulário de status, tratamento de erros, IA, utilitários do frontend), depois cada tela por completo, na ordem Embarques, Portos & Terminais, Transportadoras, e por fim a integração final.

- Backend: Java/Spring Boot (módulo `logistics`), migrations Flyway a partir de V49, testes de propriedade com **jqwik**.
- Frontend: Angular/TypeScript, testes de propriedade com **fast-check** (runner existente: Karma/Jasmine).
- Decisões fixadas pelo usuário: tipos de container são exatamente `20GP`, `40HC`, `40HQ` e `BULK`, com `40HQ` como padrão da tela atual.
- Cada tela fecha com: contrato (`docs/*-contract.md`), checagem das chaves JSON do backend contra os tipos TS, serviços HTTP reais, remoção dos mocks e testes.

## Tasks

- [x] 1. Fundações compartilhadas (Motor_Indicadores, vocabulário, IA, utilitários)
  - [x] 1.1 Adicionar dependências de teste de propriedade
    - Adicionar `net.jqwik:jqwik` (escopo test) em `backend/pom.xml`, compatível com o JUnit 5 do projeto
    - Adicionar `fast-check` em `devDependencies` do `package.json`
    - Criar um teste de fumaça mínimo em cada lado para confirmar que o runner executa propriedades com 100 iterações
    - _Requirements: 27.2_

  - [x] 1.2 Criar V51 e o repositório de histórico de alterações
    - Criar `V51__logistics_historico_alteracao.sql` com a tabela append-only `logistics_historico_alteracao`, RLS `ENABLE`/`FORCE`, política de isolamento e grants `eip_app` no padrão V47/V48
    - Implementar `HistoricoAlteracoesRepository` (somente insert e leitura paginada, sem update/delete), gravando o usuário a partir da identidade autenticada
    - Publicar cada registro também em `compliance.AuditEvent` pela porta `api`
    - _Requirements: 2.5, 2.6, 2.7, 11.2, 11.3, 11.4, 11.8_

  - [x] 1.3 Criar V54, cache de insights e wrapper de IA
    - Criar `V54__logistics_ai_insight.sql` com `embarque_ai_insight`, `porto_ai_insight` e `transportadora_ai_insight` (payload, `input_hash`, `model`, `generated_at`), RLS e grants
    - Implementar o wrapper de `Servico_IA` do módulo `logistics`: recebe somente indicadores já calculados, instrui "Sem informação" e proíbe criar números, datas, normas ou nomes
    - Implementar a guarda que descarta trechos com número, data ou código ausente da entrada e registra a ocorrência
    - Devolver `model`, `generatedAt` e `cached`, cachear por hash e registrar cada chamada no ledger de uso de IA
    - _Requirements: 9.5, 9.6, 9.7, 9.10, 24.3, 24.4, 24.5, 24.6, 24.7, 24.9, 24.10_

  - [x]* 1.4 Escrever teste de propriedade (jqwik) para a guarda anti-alucinação
    - **Property 13: Descarte de alucinação numérica no texto de IA**
    - Gerar textos e conjuntos de entrada aleatórios; verificar que só trechos com número/data/código fora da entrada são descartados
    - **Validates: Requirements 9.7, 24.6**

  - [x] 1.5 Definir o vocabulário único de status e as constantes do contrato
    - Criar os enums `ShipmentStatus` (`PLANEJADO`, `EM_TRANSITO`, `ENTREGUE`, `CANCELADO`) e `TrackingStatus` (`On Time`, `Risk`, `Delayed`) como única fonte de verdade
    - Definir as constantes `LIMITE_RISCO = 60`, `MIN_AMOSTRA_ROTA = 5` e as faixas de congestionamento
    - Definir a matriz de transições permitidas do embarque
    - _Requirements: 7.8, 7.11, 7.12, 9.4, 12.5_

  - [x] 1.6 Implementar o Motor_Indicadores, parte de embarques
    - Criar `MotorIndicadoresService` (funções puras, sem I/O e sem IA), exposto pela porta `api` do módulo
    - Implementar `calcularDiasAtraso`, `derivarStatusTracking`, `calcularScoreRiscoEmbarque` e `contarEmbarquesAtivos`
    - _Requirements: 7.7, 7.8, 9.2, 24.1, 25.1_

  - [x]* 1.7 Escrever teste de propriedade (jqwik) para atraso e status de tracking
    - **Property 8: Cálculo e consistência de dias de atraso e status de tracking**
    - Verificar `delayDays` e as três faixas de `trackingStatus` para combinações aleatórias de ETD, ETA, ATA e data atual
    - Incluir testes de unidade das fórmulas e das bordas (ATA ausente, ETA no futuro)
    - **Validates: Requirements 7.7, 7.8, 25.2**

  - [x] 1.8 Implementar o Motor_Indicadores, parte de portos e transportadoras
    - Adicionar `calcularScoreLogisticoPorto`, `derivarCongestionamento`, `calcularScoreTransportadora`, `calcularSla`, `calcularCustoPorTonelada`, `montarAlternativasRota` e `montarRankingTransportadoras`
    - Devolver `Sem_Dados` quando não há histórico, capacidade ou amostra mínima, e tratar divisão por zero
    - Ordenação das alternativas e do ranking por critério determinístico, com desempate estável
    - _Requirements: 12.4, 12.5, 12.6, 15.4, 15.5, 16.2, 16.3, 16.4, 18.3, 24.1_

  - [x]* 1.9 Escrever testes de propriedade (jqwik) para congestionamento e determinismo
    - **Property 10: Classificação de congestionamento por faixas**
    - **Property 16: Determinismo do Motor_Indicadores**
    - Incluir testes de unidade de cada fórmula, da amostra insuficiente e da divisão por zero
    - **Validates: Requirements 12.5, 24.1, 24.2, 27.1**

  - [x] 1.10 Criar o tratamento de erros do módulo `logistics`
    - Implementar `ExceptionHandler` único no padrão de `DueException`/`BlException`, com envelope `{code,message,correlationId,errors:[{field,message}]}` para 422, 409, 403 e 404
    - Padronizar as expressões `@PreAuthorize("@rbac.can(tela, ação)")` para `logistica/embarque`, `logistica/portos` e `logistica/transportadoras`
    - _Requirements: 2.9, 2.10, 26.1, 26.2, 26.4, 26.5_

  - [x] 1.11 Adicionar regra ArchUnit do módulo `logistics`
    - Restringir `logistics` às portas `api` de `customs`, `reference`, `integration` e `compliance`
    - Seguir o padrão de teste já usado para `customs`
    - _Requirements: 27.4_

  - [x] 1.12 Frontend: utilitários compartilhados e token de serviço
    - Alterar `logistics-service.token.ts` para resolver sempre `LogisticsHttpService`, sem depender de `environment.realApis.logistics`
    - Criar utilitário de data: formatar `dd/MM/aaaa`, interpretar o texto e converter para ISO `aaaa-MM-dd` sem deslocamento de fuso; locale `pt-BR`, semana iniciando no domingo
    - Extrair a normalização de busca (minúscula, sem acentos) usada por `ref-autocomplete`, com a regra "Selecione um item da lista" ao sair do campo sem correspondência
    - Confirmar o uso de `InputMaskDirective` e `br-document.validators.ts` para CPF, CNPJ e telefone, sem reimplementar
    - _Requirements: 1.4, 19.3, 19.4, 20.1, 21.3, 21.4, 21.5, 21.7_

  - [x]* 1.13 Escrever teste de propriedade (fast-check) para formatação de data
    - **Property 15: Ida e volta de formatação de data**
    - **Validates: Requirements 21.6**

  - [x]* 1.14 Escrever teste de propriedade (fast-check) para busca normalizada em Combo_Referencia
    - **Property 17: Busca normalizada em Combo_Referencia**
    - **Validates: Requirements 19.3**

  - [x]* 1.15 Escrever teste de propriedade (fast-check) para máscaras
    - **Property 14: Ida e volta e idempotência de máscara de documento/telefone**
    - Cobrir CPF, CNPJ e telefone de 10 e 11 dígitos
    - **Validates: Requirements 20.8, 20.9**

  - [x] 1.16 Criar a verificação automática de mocks
    - Criar `scripts/check-no-mocks.mjs` que falha ao encontrar `Math.random`, `console.log("Mock` ou importação de `*MockService` nos arquivos de Tela_Embarques, Tela_Portos e Tela_Transportadoras
    - Registrar o script em `package.json` (`lint:mocks`) e chamá-lo em `.github/workflows/ci.yml`
    - _Requirements: 1.8_

- [x] 2. Checkpoint - Fundações compartilhadas
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 3. Tela Embarques
  - [x] 3.1 Criar V49 (campos do embarque)
    - Criar `V49__logistics_embarque_fields.sql` com `ALTER TABLE embarque ADD COLUMN` para número, exportador, importador, commodity, quantidade, unidade, incoterm, companhia, booking, BL, tipo de frete, transbordo, rota, ATA, tracking, score de risco, custos, moeda, vínculos de documentos e `created_by`/`updated_by`
    - Índice único `(organization_id, shipment_number)`; sem alterar V1–V48
    - Atualizar a entidade JPA do embarque
    - _Requirements: 2.5, 2.6, 5.8, 5.9_

  - [x] 3.2 Criar V50 (campos do container) e o tipo de container
    - Criar `V50__logistics_container_fields.sql` com lacre, pesos, data de stuffing e `UNIQUE (embarque_id, numero)`
    - Criar o enum de tipos de container com exatamente `20GP`, `40HC`, `40HQ` e `BULK`
    - _Requirements: 6.2, 6.5, 6.7_

  - [x] 3.3 Criar V55 (cache de consulta regulatória)
    - Criar `V55__logistics_regulatory_cache.sql` com `embarque_regulatory_status` (`kind` DUE/LPCO/PTAX, payload, source, `queried_at`), RLS e grants
    - _Requirements: 2.6, 2.7, 22.8_

  - [ ] 3.4 Criar os DTOs do embarque em `camelCase`
    - Criar `EmbarqueDTO`, `ContainerDTO`, `EmbarqueResumoDTO`, `DocumentacaoDTO`, `FinanceiroDTO`, `AuditoriaDTO` e os DTOs de entrada, com nomes idênticos aos do Tipo_TS
    - Devolver identificador e nome de cada cadastro referenciado (exportador, importador, navio, portos etc.)
    - _Requirements: 2.3, 19.6, 25.5_

  - [ ] 3.5 Reescrever `src/types/embarque.ts` em `camelCase`
    - Substituir a versão `snake_case` pelos tipos do design (`Embarque`, `Container`, `EmbarqueResumo`) com `containerType: '20GP' | '40HC' | '40HQ' | 'BULK'`
    - Atualizar todos os consumidores (serviços, `embarque-lista`, `embarque-form`, diálogos do Modulo_Customs) para compilar com os novos nomes
    - _Requirements: 2.3, 2.4_

  - [ ] 3.6 Backend: gerar o snapshot das chaves JSON dos DTOs de embarque
    - Teste que serializa `EmbarqueDTO`, `ContainerDTO` e `EmbarqueResumoDTO` com todos os campos preenchidos e grava a lista de chaves em `backend/src/test/resources/contract/embarque-keys.json`
    - Falhar quando o snapshot versionado divergir das chaves reais
    - _Requirements: 2.3, 2.4_

  - [ ] 3.7 Frontend: checar as chaves do backend contra os tipos TS de embarque
    - Teste Karma que lê o snapshot `embarque-keys.json` e compara com uma lista de chaves tipada de forma exaustiva (`satisfies Record<keyof Embarque, true>`, idem `Container` e `EmbarqueResumo`)
    - Falhar quando houver chave a mais ou a menos de qualquer lado
    - _Requirements: 2.3, 2.4_

  - [ ] 3.8 Publicar `docs/embarques-contract.md`
    - Endpoints, ações de RBAC, parâmetros e DTOs; vocabulário de status; fórmulas de atraso, tracking e score de risco; limites `LIMITE_RISCO` e `MIN_AMOSTRA_ROTA`; decisão do ID do contrato como combo sobre `export`; tipos de container com `40HQ` como padrão
    - _Requirements: 2.1, 2.2, 7.12_

  - [ ] 3.9 Implementar lista, filtros, resumo e paginação de embarques
    - `EmbarqueQueryService` e `GET /bff/logistica/embarques` com filtros (status, tracking, exportador, commodity, portos, data início/fim por ETD, E lógico), paginação (20 padrão, máximo 100) e ordenação por última atualização
    - Resumo por `Motor_Indicadores`: total, por status, por tracking, `embarquesAtivos`, soma por unidade, sobre o conjunto filtrado
    - Responder 422 com "Data início deve ser menor ou igual à data fim"; 403 sem `logistica/embarque` `view`
    - Endpoints de opções para combos (inclui `GET /opcoes/contratos` via `ContratoComboAdapter` sobre `export`) e alertas da lista pelo Motor_Indicadores
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5, 3.7, 3.11, 4.6, 19.7_

  - [ ]* 3.10 Escrever teste de propriedade (jqwik) para o resumo de embarques
    - **Property 2: Invariante de soma do resumo de embarques**
    - **Validates: Requirements 3.5, 3.6**

  - [ ] 3.11 Implementar exportação CSV e PDF da lista de embarques
    - CSV com separador `;`, BOM UTF-8, números pt-BR e escape dos prefixos `=`, `+`, `-`, `@`
    - PDF com nome do Tenant, data e hora e filtros aplicados, no padrão de `relatorio.csv`/`relatorio.pdf` do Modulo_Customs
    - Registrar o acesso de exportação (usuário, Tenant, filtros) no log de auditoria
    - _Requirements: 4.1, 4.2, 4.3, 26.6_

  - [ ]* 3.12 Escrever teste de propriedade (jqwik) para o escape do CSV
    - **Property 3: Escape de prefixos perigosos no CSV**
    - **Validates: Requirements 4.2**

  - [ ] 3.13 Implementar criação e edição de embarque (abas Geral e Transporte)
    - `POST`/`PUT` com número livre único por Tenant ou `EMB-AAAA-NNNNN` gerado, quantidade > 0, validação de cada identificador de cadastro contra o Tenant (422), controle por `version` (409)
    - Vincular bill of lading por `embarque_id`; IMO lido do cadastro de navio (somente leitura)
    - Registrar criação e edição no Historico_Alteracoes; 409 "Número de embarque já cadastrado"
    - _Requirements: 2.9, 2.10, 5.2, 5.4, 5.6, 5.7, 5.8, 5.9, 5.10, 19.5, 26.4_

  - [ ] 3.14 Implementar containers do embarque
    - Validador ISO 6346 (4 letras, 7 dígitos, dígito verificador), duplicidade no embarque, consistência `bruto = tara + líquido` (tolerância do contrato), tipo restrito a `20GP`/`40HC`/`40HQ`/`BULK`
    - Adicionar e remover container; `containerCount` igual ao número de containers persistidos
    - _Requirements: 6.2, 6.4, 6.5, 6.6, 6.7, 6.8_

  - [ ]* 3.15 Escrever teste de propriedade (jqwik) para ISO 6346
    - **Property 4: Validação ISO 6346 de número de container**
    - **Validates: Requirements 6.4**

  - [ ]* 3.16 Escrever teste de propriedade (jqwik) para pesos do container
    - **Property 5: Consistência de pesos do container**
    - **Validates: Requirements 6.6**

  - [ ]* 3.17 Escrever teste de propriedade (jqwik) para ida e volta de containers
    - **Property 6: Ida e volta de containers do embarque**
    - **Validates: Requirements 6.9**

  - [ ] 3.18 Implementar Portos & Rota, Datas & Tracking e transições de status
    - Validar ETA ≥ ETD, ATA ≥ ETD e URL de tracking `https`; devolver `delayDays`, `trackingStatus` e `delayRiskScore` somente leitura via Motor_Indicadores
    - Aplicar a matriz de transições do embarque (422 nas demais), mantendo concluir e cancelar existentes
    - Portos de origem, destino e transbordo aceitos a partir de `porto_referencia` e dos portos do Tenant
    - _Requirements: 7.1, 7.2, 7.5, 7.6, 7.7, 7.8, 7.9, 7.10, 7.11, 7.12_

  - [ ]* 3.19 Escrever teste de propriedade (jqwik) para transições de status
    - **Property 7: Transições de status do embarque**
    - **Validates: Requirements 7.11**

  - [ ] 3.20 Implementar o financeiro do embarque
    - Custo logístico total = frete + seguro + taxas portuárias (somente leitura); custo negativo retorna 422
    - Conversão para BRL pela PTAX do Gateway_Regulatorio com data da cotação e data solicitada; `Sem_Dados` no valor em BRL se a PTAX estiver indisponível
    - _Requirements: 10.1, 10.3, 10.4, 10.5, 10.6_

  - [ ]* 3.21 Escrever teste de propriedade (jqwik) para o custo logístico total
    - **Property 9: Soma do custo logístico total**
    - **Validates: Requirements 10.3**

  - [ ] 3.22 Implementar documentação do embarque e "Gerar Documentos"
    - Vincular DU-E, RE, invoice, packing list, BL e certificado por `embarque_id` ou `export_id`, sem copiar dados; devolver número, status e vigência lidos do Modulo_Customs
    - "Gerar Documentos" cria rascunhos via `InvService`, `PackService`, `BlService` e `DueService` pelas portas `api`, reutiliza os já vinculados (idempotente), informa omitidos com os campos faltantes e nunca envia a órgão regulador
    - Registrar vínculo e geração no Historico_Alteracoes
    - _Requirements: 8.1, 8.3, 8.4, 8.5, 8.6, 8.7, 8.8, 8.9, 25.4_

  - [ ]* 3.23 Escrever teste de propriedade (jqwik) para idempotência de "Gerar Documentos"
    - **Property 11: Idempotência de "Gerar Documentos"**
    - Serviços do Modulo_Customs substituídos por dublês; a execução fim a fim fica no teste de integração
    - **Validates: Requirements 8.8**

  - [ ] 3.24 Implementar a consulta regulatória somente leitura
    - Consultar DU-E por `DueLookupApi` e LPCO pelo Gateway_Regulatorio (apenas GET); devolver status Vigiagro e liberação MAPA com fonte, data da consulta e ambiente
    - Estados "Não configurado" e código de erro estável, preservando o último status; cache de 5 minutos por DU-E e Tenant na tabela de V55
    - Sem segredos em respostas, logs ou mensagens de erro; endpoint "Consultar status oficial" no lugar de registrar/sincronizar
    - _Requirements: 22.1, 22.2, 22.3, 22.4, 22.5, 22.6, 22.7, 22.8, 22.10, 22.11, 22.12_

  - [ ] 3.25 Implementar anexos e OCR do embarque
    - Upload para o GCS com a chave de `buildKey`; aceitar PDF, PNG e JPEG de até 15 MB (422 com a causa); URL assinada de curta duração no download
    - Extração por `docKind` com sugestões `{campo, valorAtual, valorSugerido, confianca}`, aplicadas só por ação explícita; nomes sem correspondência viram discrepância
    - Falha de OCR ou franquia esgotada mantém o arquivo; medir cada chamada na franquia; registrar anexo e aplicação no Historico_Alteracoes
    - _Requirements: 8.11, 23.1, 23.2, 23.3, 23.4, 23.5, 23.6, 23.7, 23.8, 23.9, 23.10_

  - [ ] 3.26 Implementar IA & Automação do embarque
    - Devolver rota sugerida, porto sugerido, ETA predito, score, economia e melhor transportadora pelo Motor_Indicadores, com tamanho da amostra
    - `Sem_Dados` com "Histórico insuficiente" quando a amostra for menor que `MIN_AMOSTRA_ROTA`
    - "Gerar resumo com IA" pelo wrapper da tarefa 1.3, com cache por hash e `cached`; score e alertas sempre devolvidos, mesmo sem IA ou sem franquia
    - _Requirements: 9.1, 9.2, 9.3, 9.4, 9.5, 9.8, 9.9, 9.10, 24.8_

  - [ ] 3.27 Implementar a auditoria do embarque
    - Endpoint de histórico paginado (50 por página), dados de criação e última atualização com usuário autenticado, exportação CSV do histórico no padrão do 4.2
    - _Requirements: 11.1, 11.2, 11.5, 11.6, 11.9_

  - [ ]* 3.28 Escrever testes de integração do backend de embarques
    - RLS com PostgreSQL real e dois Tenants nas tabelas V49, V50, V51 e V55; 404 para identificador de outro Tenant
    - Matriz RBAC (403) por ação; geração de documentos fim a fim; consulta regulatória com stub HTTP (indisponibilidade e credencial ausente); cache de 5 minutos com relógio controlado
    - _Requirements: 8.8, 22.6, 22.7, 22.8, 26.1, 26.2, 26.3, 26.4, 27.3_

  - [ ] 3.29 Frontend: serviços HTTP reais de embarques
    - `LogisticsHttpService` implementa toda a interface sem fallback a mock: `updateEmbarque`, `deleteEmbarque`, `getRotas`, `getAIRouteSuggestion`, `getTimelineTracking`, `generateDocuments`, `getDashboard`, `getPortos`
    - Corrigir o preenchimento de `exporter_name`, `commodity`, `quantity` e portos por UUID: usar os campos reais do DTO
    - Mapear erros HTTP para mensagem pt-BR com `correlationId`
    - _Requirements: 1.1, 1.3, 1.5, 19.2, 19.8_

  - [ ] 3.30 Frontend: lista de embarques
    - `embarque-lista` consome lista, resumo e alertas do backend; remover "Dashboard Metrics - Mock Data" e "Real-time Alerts - Mock Data"
    - Filtros de exportador, commodity e portos como Combo_Referencia; data início/fim como Campo_Data; "Exportar" (CSV/PDF) e "Atualizar" desabilitados durante o carregamento; estado vazio
    - Ocultar ou desabilitar "Novo", "Editar", "Gerar Documentos" e "Excluir" sem a permissão correspondente
    - _Requirements: 1.6, 1.7, 3.8, 3.9, 3.10, 4.4, 4.5, 26.7_

  - [ ] 3.31 Frontend: formulário de embarque, abas Geral, Transporte e Containers
    - Grade responsiva de 3, 2 e 1 colunas; ID do contrato, exportador, importador, commodity, unidade, incoterm, modal, navio, companhia e BL como Combo_Referencia
    - IMO somente leitura ao escolher o navio; tipo de frete FCL/LCL/Bulk
    - Containers com adicionar/remover, tipo como Combo_Referencia com os quatro valores e `40HQ` pré-selecionado, data de stuffing como Campo_Data
    - Ao salvar, confirmar e abrir o detalhe
    - _Requirements: 5.1, 5.2, 5.3, 5.4, 5.5, 5.6, 5.11, 6.1, 6.2, 6.3_

  - [ ] 3.32 Frontend: abas Portos & Rota, Datas & Tracking e Financeiro
    - Portos como Combo_Referencia; ETD, ETA e ATA como Campo_Data; dias de atraso e status de tracking somente leitura
    - Financeiro com moeda como Combo_Referencia, total somente leitura, valores com símbolo e formato pt-BR e `Sem_Dados` quando não há PTAX
    - _Requirements: 7.1, 7.3, 7.4, 7.9, 10.1, 10.2, 10.3, 10.6, 10.7_

  - [ ] 3.33 Frontend: abas Documentação, IA & Automação e Auditoria
    - Documentação com Combo_Referencia dos registros do Modulo_Customs, navegação ao documento, "Gerar Documentos", anexos e OCR; "Consultar status oficial" com rótulo "Fonte: Siscomex"/"Fonte: MAPA" e data da consulta; remover "Registrar no Siscomex" e "Sincronizar com Siscomex"
    - IA & Automação com rótulo "Gerado por IA" separado dos indicadores calculados e mensagens de IA indisponível ou franquia esgotada
    - Auditoria com histórico real, estado vazio, "Carregar mais" e exportar; remover João Silva, Maria Santos e todos os métodos "Mock:"
    - _Requirements: 1.2, 8.2, 8.10, 8.11, 9.9, 11.5, 11.6, 11.7, 22.9, 22.10, 24.8_

  - [ ] 3.34 Frontend: remover `EmbarqueMockService` e confirmar ausência de mocks
    - Excluir `EmbarqueMockService` e as importações restantes; executar `lint:mocks` nos arquivos de embarques
    - _Requirements: 1.1, 1.2, 1.8_

  - [ ]* 3.35 Escrever testes de componente dos formulários de embarque
    - Máscara, Campo_Data, Combo_Referencia (incluindo limpeza com "Selecione um item da lista"), estados de erro e vazio, `40HQ` como padrão de container
    - _Requirements: 19.4, 27.5_

- [ ] 4. Checkpoint - Tela Embarques
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 5. Tela Portos & Terminais
  - [x] 5.1 Criar V52 (infraestrutura do porto)
    - Criar `V52__logistics_porto_infra.sql` com `porto_referencia_id`, `unlocode`, cidade, coordenadas, tipo, operador, capacidade anual, status operacional, horário, infraestrutura, equipamentos e serviços; `UNIQUE (organization_id, unlocode)`
    - Atualizar a entidade JPA sem duplicar `porto_referencia`
    - _Requirements: 2.5, 2.6, 14.4, 14.6_

  - [ ] 5.2 Criar `docs/portos-contract.md`, DTOs e tipos TS de portos
    - DTOs de KPI, lista, detalhe por abas, cadastro e simulação em `camelCase`; estender `src/types/portos.ts` com os mesmos nomes
    - Documentar fórmulas de score logístico, congestionamento, ordenação das alternativas e a regra de `Sem_Dados`
    - _Requirements: 2.1, 2.2, 2.3, 2.4_

  - [ ] 5.3 Backend: gerar o snapshot das chaves JSON dos DTOs de portos
    - Gravar `backend/src/test/resources/contract/portos-keys.json` e falhar em caso de divergência
    - _Requirements: 2.3, 2.4_

  - [ ] 5.4 Frontend: checar as chaves do backend contra os tipos TS de portos
    - Comparação exaustiva e tipada com `portos-keys.json`
    - _Requirements: 2.3, 2.4_

  - [ ] 5.5 Implementar KPIs e lista de portos
    - `PortoApplicationService` e `PortosBffController` com os mesmos caminhos `/bff/logistica/portos` (`RegistrosBffController` segue servindo `/navios`)
    - KPIs: total, operacionais, congestionados, score médio, embarques ativos pelo Motor_Indicadores (origem, destino ou transbordo)
    - Filtros: busca, país, tipo, status operacional e congestionamento; `Sem_Dados` sem capacidade ou sem histórico
    - _Requirements: 12.1, 12.2, 12.4, 12.5, 12.6, 12.7, 12.9_

  - [ ] 5.6 Implementar o detalhe do porto
    - Abas Dados Gerais, Infraestrutura, Indicadores Operacionais (histórico do Tenant, `Sem_Dados` sem histórico), Rotas Logísticas (sem distância e emissões sem fonte), Embarques (lidos do Servico_Embarques, mesmos status de documentos)
    - Indicadores dependentes de AIS ou de congestionamento externo ficam `Sem_Dados`
    - _Requirements: 13.1, 13.2, 13.3, 13.4, 13.5, 13.6, 13.9, 22.12_

  - [ ] 5.7 Implementar o cadastro de porto
    - `POST`/`PUT` com preenchimento de nome, UN/LOCODE e país a partir de `porto_referencia` (somente leitura), 409 "Porto já cadastrado", 422 para latitude/longitude fora da faixa, RBAC `create`/`edit`
    - Registrar no Historico_Alteracoes e no `AuditEvent`
    - _Requirements: 14.1, 14.3, 14.4, 14.5, 14.8, 14.9, 19.5_

  - [ ] 5.8 Implementar a exportação PDF de portos
    - PDF da lista com filtros em vigor, KPIs, nome do Tenant e data e hora; registrar o acesso no log de auditoria
    - _Requirements: 14.7, 26.6_

  - [ ] 5.9 Implementar a simulação de exportação
    - Validar data prevista não anterior a hoje (422); alternativas, melhor porto e melhor rota pelo Motor_Indicadores, com amostra
    - "Histórico insuficiente para simular esta rota" sem valores estimados; explicação textual pelo wrapper de IA; medir a franquia; remover "Porto de Santos (BRSSZ)" e constantes
    - _Requirements: 15.3, 15.4, 15.5, 15.6, 15.7, 15.8, 15.10_

  - [ ] 5.10 Implementar IA & Insights do porto
    - Score, alertas determinísticos, ranking de portos por score e resumo executivo pelo wrapper de IA, com `model`, `generatedAt` e `cached`
    - _Requirements: 13.8, 24.7_

  - [ ] 5.11 Frontend: `PortosHttpService`
    - Serviço HTTP para KPIs, lista, detalhe, cadastro, exportação, simulação e insights; combos de país, porto de referência e cidade pelo `ReferenciasHttpService`
    - _Requirements: 1.1, 1.5, 19.2_

  - [ ]* 5.12 Escrever testes de integração do backend de portos
    - RLS com dois Tenants na tabela alterada em V52; matriz RBAC (403); 409 de UN/LOCODE duplicado
    - _Requirements: 26.1, 26.3, 26.4, 27.3_

  - [ ] 5.13 Frontend: diálogo de detalhe do porto
    - Seis abas; navegação ao embarque em Tela_Embarques; `Sem_Dados` e "Gerado por IA" separados dos indicadores calculados
    - _Requirements: 13.1, 13.7, 24.8_

  - [ ] 5.14 Frontend: diálogo "Novo Porto"
    - Porto de referência, país e cidade como Combo_Referencia; nome, UN/LOCODE e país somente leitura após a seleção; validação de coordenadas; campos de infraestrutura
    - _Requirements: 14.1, 14.2, 14.3, 14.5_

  - [ ] 5.15 Frontend: simulação de exportação com IA
    - Produto, origem, destino e incoterm como Combo_Referencia; data prevista como Campo_Data; resultado com melhor porto, melhor rota, custo, tempo, ETA, risco, alternativas e amostra
    - _Requirements: 15.1, 15.2, 15.9_

  - [ ] 5.16 Frontend: `portos.component` e remoção de `PortosMockService`
    - Trocar `PortosMockService` por `PortosHttpService`; KPIs, lista, filtros (país como Combo_Referencia), limpar filtros, "Novo Porto" e "Exportar PDF" com permissões; estados vazio e de erro
    - Remover `simulateExport` mock e executar `lint:mocks`
    - _Requirements: 1.1, 1.2, 1.5, 1.6, 12.8, 12.10, 26.7_

  - [ ]* 5.17 Escrever testes de componente da tela de portos
    - Filtros, formulário "Novo Porto", simulação, estados de erro e vazio
    - _Requirements: 27.5_

- [ ] 6. Checkpoint - Tela Portos & Terminais
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 7. Tela Transportadoras
  - [x] 7.1 Criar V53 (cadastro da transportadora)
    - Criar `V53__logistics_transportadora_cadastro.sql` com razão social, nome fantasia, CNPJ, modal principal, país, estado, cidade, endereço, contato, telefone, e-mail, website e status; `UNIQUE (organization_id, cnpj)`
    - Reaproveitar a tabela `transportadora` de V9
    - _Requirements: 2.5, 2.6, 16.10, 17.7_

  - [ ] 7.2 Criar `docs/transportadoras-contract.md`, DTOs e tipos TS
    - DTOs de KPI, lista, detalhe, cadastro e simulação em `camelCase`; estender `src/types/transportadoras.ts`
    - Documentar fórmulas de score, SLA e custo por tonelada, e a lista de indicadores removidos por falta de fonte real
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 17.3_

  - [ ] 7.3 Backend: gerar o snapshot das chaves JSON dos DTOs de transportadoras
    - Gravar `backend/src/test/resources/contract/transportadoras-keys.json` e falhar em caso de divergência
    - _Requirements: 2.3, 2.4_

  - [ ] 7.4 Frontend: checar as chaves do backend contra os tipos TS de transportadoras
    - Comparação exaustiva e tipada com `transportadoras-keys.json`
    - _Requirements: 2.3, 2.4_

  - [ ] 7.5 Implementar KPIs e lista de transportadoras
    - `TransportadoraApplicationService` e `TransportadorasBffController` com os mesmos caminhos `/bff/logistica/transportadoras`
    - KPIs: total, ativas, score médio, SLA médio e custo médio por tonelada, excluindo das médias as transportadoras sem entregas
    - Filtros: busca por razão social, nome fantasia ou CNPJ, modal, status, estado, score mínimo e custo máximo por tonelada
    - _Requirements: 16.1, 16.2, 16.3, 16.4, 16.5, 16.7, 16.9_

  - [ ] 7.6 Implementar o detalhe da transportadora
    - Dados cadastrais, serviços e cobertura, desempenho (pontualidade, SLA, tempo médio, custo por tonelada, `Sem_Dados` sem histórico), embarques ligados e IA & Insights
    - Remover taxa de avaria, incidente, devolução, NPS, tempo de resposta, GPS e velocidade
    - _Requirements: 17.1, 17.2, 17.3, 25.2_

  - [ ] 7.7 Implementar o cadastro de transportadora
    - `POST`/`PUT` com validação de CNPJ e telefone no backend (422), persistência só com dígitos, 409 "CNPJ já cadastrado", RBAC `create`/`edit`
    - Registrar no Historico_Alteracoes e no `AuditEvent`; continuar servindo `LogisticsRegistrosHttpService` com o cadastro novo
    - _Requirements: 17.4, 17.7, 17.9, 17.10, 17.11, 20.6, 20.7_

  - [ ] 7.8 Implementar a exportação PDF de transportadoras
    - PDF da lista com filtros em vigor, KPIs, nome do Tenant e data e hora; registrar o acesso no log de auditoria
    - _Requirements: 17.8, 26.6_

  - [ ] 7.9 Implementar a simulação de transporte
    - Ranking pelo Motor_Indicadores por rota e modal, com custo, SLA e disponibilidade; "Histórico insuficiente para simular este transporte" quando não há histórico
    - Explicação textual pelo wrapper de IA; sem franquia, devolver o ranking e o motivo; medir a franquia; remover "Transportadora Mock"
    - _Requirements: 18.3, 18.4, 18.5, 18.6, 18.7, 18.8_

  - [ ] 7.10 Implementar IA & Insights da transportadora
    - Alertas determinísticos e resumo pelo wrapper de IA, com `model`, `generatedAt` e `cached`
    - _Requirements: 17.1, 24.7_

  - [ ] 7.11 Frontend: `TransportadorasHttpService`
    - Serviço HTTP para KPIs, lista, detalhe, cadastro, exportação, simulação e insights; combos de modal, país, estado e cidade pelo `ReferenciasHttpService`, com estado e cidade filtrados
    - _Requirements: 1.1, 1.5, 17.5, 17.11, 19.2_

  - [ ]* 7.12 Escrever testes de integração do backend de transportadoras
    - RLS com dois Tenants na tabela alterada em V53; matriz RBAC (403); 409 de CNPJ duplicado
    - _Requirements: 26.1, 26.3, 26.4, 27.3_

  - [ ] 7.13 Frontend: `transportadora-detail-dialog`
    - Troca de `TransportadorasMockService` pelo serviço HTTP; abas com `Sem_Dados` e "Gerado por IA" separado dos indicadores calculados
    - _Requirements: 1.2, 17.1, 24.8_

  - [ ] 7.14 Frontend: diálogo "Nova Transportadora"
    - CNPJ e telefone com `InputMaskDirective` e validadores ("CNPJ inválido", "Telefone inválido"); e-mail e website validados; modal, país, estado e cidade como Combo_Referencia
    - _Requirements: 17.4, 17.5, 17.6, 20.1, 20.2, 20.3, 20.4, 20.5_

  - [ ] 7.15 Frontend: simulação de transporte com IA
    - Origem, destino, produto, modal e incoterm como Combo_Referencia; data desejada como Campo_Data; resultado com ranking e mensagem de franquia esgotada
    - _Requirements: 18.1, 18.2, 18.8_

  - [ ] 7.16 Frontend: `transportadoras.component` e remoção de `TransportadorasMockService`
    - Trocar o serviço mock pelo HTTP; KPIs, lista, filtros (modal e estado como Combo_Referencia), "Nova Transportadora" e "Exportar PDF" com permissões; estados vazio e de erro
    - Remover `TransportadorasMockService.simulateTransport` e o resultado de transportadora em `ai-mock.service.ts`; executar `lint:mocks`
    - _Requirements: 1.1, 1.2, 1.5, 1.6, 16.8, 18.5, 26.7_

  - [ ]* 7.17 Escrever testes de componente da tela de transportadoras
    - Máscara de CNPJ e telefone, combos dependentes, Campo_Data, estados de erro e vazio
    - _Requirements: 27.5_

  - [ ]* 7.18 Escrever teste de propriedade (jqwik) para consistência entre telas
    - **Property 12: Consistência de contagem entre telas (embarques ativos e entregues)**
    - Comparar o KPI de portos e o KPI de SLA de transportadoras com a contagem obtida pela lista de `Servico_Embarques`
    - **Validates: Requirements 12.3, 16.6**

- [ ] 8. Checkpoint - Tela Transportadoras
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 9. Integração final
  - [ ] 9.1 Criar V56 (seed de desenvolvimento)
    - Criar `V56__logistics_dev_seed.sql` ativada somente no perfil `local` (padrão do `application.yml`); migrations de produção sem dados de exemplo; nunca aplicada em `cloud`
    - _Requirements: 27.7_

  - [ ] 9.2 Ligar dashboard principal e Modulo_Customs ao Motor_Indicadores
    - Dashboard principal e telas do Modulo_Customs passam a usar o mesmo cálculo de embarques ativos, status, ETA, atraso e score
    - Cache de KPIs com validade máxima de 60 segundos
    - Teste de integração de consistência de número, status, ETA, ATA e atraso entre Tela_Embarques, detalhe de porto, detalhe de transportadora e documentos vinculados
    - _Requirements: 25.1, 25.2, 25.3, 25.5, 25.6_

  - [ ]* 9.3 Escrever teste de propriedade (jqwik) para ida e volta de DTOs
    - **Property 1: Ida e volta de serialização de DTO**
    - Cobrir `EmbarqueDTO`, `ContainerDTO`, `PortoDTO` e `TransportadoraDTO`
    - **Validates: Requirements 2.8**

  - [ ] 9.4 Frontend: limpeza final dos mocks e da flag
    - Remover `environment.realApis.logistics` dos arquivos de ambiente, o provedor mock de IA dos caminhos das três telas e qualquer importação restante de `*MockService`
    - Executar `lint:mocks` sobre as três telas e garantir build sem erro de tipo
    - _Requirements: 1.4, 1.8, 24.9, 27.6_

- [ ] 10. Checkpoint final - Ensure all tests pass
  - Ensure all tests pass, ask the user if questions arise.

## Notes

- Tarefas com `*` são opcionais (testes) e podem ser puladas para um MVP mais rápido. As checagens de chaves JSON (3.6/3.7, 5.3/5.4, 7.3/7.4) não são opcionais porque protegem o contrato entre backend e frontend.
- Cada requisito é referenciado por tarefa para rastreabilidade; os checkpoints validam o trabalho de forma incremental.
- Testes de propriedade usam no mínimo 100 iterações e a tag `// Feature: logistica-embarques-portos-transportadoras-producao, Property {n}: {texto}`. Há exatamente um teste por propriedade do design.
- Os endpoints de portos e transportadoras ficam em `PortosBffController` e `TransportadorasBffController`, com os mesmos caminhos `/bff/logistica/...` do design, para evitar edição concorrente de `RegistrosBffController`, que segue servindo `/navios`.
- Cada aba do embarque (documentação, financeiro, auditoria, regulatório, arquivos, IA) usa serviço e controller próprios; só as tarefas 3.13 e 3.18 alteram `EmbarqueApplicationService`.
- Nenhuma tarefa escreve em Siscomex, MAPA ou BACEN; todas as integrações regulatórias são GET.

## Task Dependency Graph

```json
{
  "waves": [
    { "id": 0, "tasks": ["1.1", "1.2", "1.3", "1.5", "1.10", "1.12"] },
    { "id": 1, "tasks": ["1.4", "1.6", "1.11", "1.13", "1.14", "1.15", "1.16"] },
    { "id": 2, "tasks": ["1.7", "1.8"] },
    { "id": 3, "tasks": ["1.9", "3.1", "3.2", "3.3", "5.1", "7.1"] },
    { "id": 4, "tasks": ["3.4", "5.2", "7.2"] },
    { "id": 5, "tasks": ["3.5", "3.6", "3.8", "3.9", "5.3", "5.5", "7.3", "7.5"] },
    { "id": 6, "tasks": ["3.7", "3.10", "3.11", "3.13", "5.4", "5.6", "7.4", "7.6", "7.18", "9.3"] },
    { "id": 7, "tasks": ["3.12", "3.14", "3.20", "3.22", "3.27", "5.7", "7.7"] },
    { "id": 8, "tasks": ["3.15", "3.16", "3.17", "3.18", "3.21", "3.23", "3.24", "3.25", "5.8", "7.8"] },
    { "id": 9, "tasks": ["3.19", "3.26", "5.9", "7.9"] },
    { "id": 10, "tasks": ["3.28", "3.29", "5.10", "7.10", "9.2"] },
    { "id": 11, "tasks": ["3.30", "3.31", "5.11", "5.12", "7.11", "7.12", "9.1"] },
    { "id": 12, "tasks": ["3.32", "5.13", "5.14", "5.15", "7.13", "7.14", "7.15"] },
    { "id": 13, "tasks": ["3.33", "5.16", "7.16"] },
    { "id": 14, "tasks": ["3.34", "3.35", "5.17", "7.17"] },
    { "id": 15, "tasks": ["9.4"] }
  ]
}
```
