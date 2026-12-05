# Plano de Implementação: Logística e Compliance — Navios, Containers, Compliance & Licenças (produção)

## Visão geral

A ordem segue o que foi pedido: primeiro o que é compartilhado (Motor_Compliance, vocabulários, catálogo de órgãos reguladores em `reference`, regra ArchUnit de `compliance`), depois cada tela por completo na ordem Navios, Containers, Licenças, e por fim a integração final. Backend em Java/Spring Boot (módulos `logistics` e `compliance`), migrations Flyway a partir de V60, testes de propriedade com **jqwik**. Frontend em Angular/TypeScript, testes de propriedade com **fast-check** (Karma/Jasmine).

Esta spec continua `logistica-embarques-portos-transportadoras-producao` e reaproveita o que ela entregou: módulo `logistics`, `MotorIndicadoresService`, `HistoricoAlteracoesRepository`, `LogisticsAiService`, `LogisticsException`/handler, `Iso6346`, `ContainerPesosValidator`, escritor de CSV e PDF, `ref-autocomplete`, `InputMaskDirective`, `date-utils.ts`, `ReferenciasHttpService` e `ErrorInterceptor`. Nada disso é recriado.

Tarefas marcadas com `*` são sub-tarefas opcionais de propriedade e são implementadas (não são testes de integração nem de componente, por isso não ficam de fora). Por instrução deste plano, **não há** sub-tarefas opcionais de teste de integração com banco nem de teste de componente — essas ficam fora da árvore de tarefas e podem ser adicionadas depois, se o time quiser.

## Tasks

- [ ] 1. Fundações compartilhadas (Motor_Compliance, vocabulários, órgãos reguladores)
  - [ ] 1.1 Criar V60 (RBAC das três telas) e V61 (catálogo de órgãos reguladores)
    - Investigar se `AccessPolicyService` guarda concessões em tabela ou em código; se em tabela, criar `V60__rbac_navios_containers_licencas.sql` com as telas `logistica/navios`, `logistica/containers`, `compliance/licencas` e as ações `view`/`create`/`edit`/`delete`/`export`/`validate`, migrando as concessões de `compliance/painel` sem remover acesso existente; se em código, ajustar o catálogo em Java e registrar a decisão em comentário
    - Criar `V61__reference_orgao_regulador.sql` com a tabela `orgao_regulador` (`organization_id` nulo para global), RLS que permite leitura de linhas globais e do Tenant e escrita só do Tenant, e carga dos órgãos federais reais (MAPA/Vigiagro, ANVISA, IBAMA, Receita Federal, INMETRO, Polícia Federal, Exército, ANP, ANM)
    - _Requirements: 21.5, 21.6, 21.8, 20.8, 20.9_

  - [ ] 1.2 Implementar `OrgaoReguladorPort` e o endpoint de combo de órgãos reguladores
    - Criar a porta `api` em `reference`, o adaptador JPA e `GET /bff/referencias/orgaos-reguladores` no formato `RefOption`
    - _Requirements: 21.7, 23.2_

  - [ ] 1.3 Definir os vocabulários únicos das três telas
    - Criar os enums de navio (`NavioTipo`, `NavioStatus`, `UnidadeCapacidade`), de container (`ContainerStatus`, `ContainerSize`, `EquipmentType`) e de licença (`LicencaStatus`, `LicencaTipo`, `Risco`, status/tipo de verificação, severidade/tipo de restrição, prioridade/status de plano de ação) como única fonte de verdade em cada módulo
    - Criar o mapa de conversão entre o vocabulário legado de container do embarque (`20GP`/`40HC`/`40HQ`/`BULK`) e o vocabulário novo de tamanho/tipo (Ponto de atenção A2 do design)
    - _Requirements: 4.5, 8.4, 11.12, 11.13, 9.7_

  - [ ] 1.4 Criar `ImoValidator` e estender o `MotorIndicadoresService` com as assinaturas novas
    - Implementar `validarImo` (Fórmula F3) e declarar as assinaturas puras `derivarStatusNavio`, `selecionarViagemAtual`, `calcularKpisNavios`, `montarEscalas`, `localizarNavio`, `calcularDiasDemurrage`, `calcularCustos`, `calcularProjecao`, `classificarRiscoDemurrage`, `calcularKpisContainers`, `contarChipsStatus`, `derivarLocalizacaoContainer`, sem implementar o corpo de cálculo de container ainda (feito na tarefa 3.x)
    - _Requirements: 2.4, 1.2_

  - [ ]* 1.5 Escrever teste de propriedade (jqwik) para validação de IMO
    - **Property 4: Validação do dígito verificador IMO**
    - **Validates: Requirements 2.4**

  - [ ] 1.6 Implementar o `MotorCompliance` (status efetivo, score, risco)
    - Criar o módulo `compliance.domain.motor` com `calcularStatusEfetivo` (Fórmula F6), `executarVerificacoes` e `calcularScore` (Fórmula F8), `derivarRisco` (Fórmula F9) e `calcularKpis` (Fórmula F7), todas funções puras recebendo a data de consulta como parâmetro
    - _Requirements: 15.1, 15.6, 15.7, 15.2, 15.3, 15.4, 15.5_

  - [ ]* 1.7 Escrever testes de propriedade (jqwik) para status efetivo e score de compliance
    - **Property 12: Status efetivo da licença por data de consulta**
    - **Property 10: Cálculo agregado de score de compliance**
    - **Validates: Requirements 15.1, 15.6, 15.8, 16.1**

  - [ ] 1.8 Implementar `classificarBloqueio` e `validarExportacao` no Motor_Compliance
    - Implementar a Fórmula F12 (três regras de bloqueio) e a montagem de `score`/`issues`/`canProceed`, reutilizando `calcularScore` sobre as verificações aplicáveis da exportação
    - _Requirements: 18.1, 18.4, 14.3, 14.4_

  - [ ]* 1.9 Escrever teste de propriedade (jqwik) para bloqueio de exportação
    - **Property 14: Bloqueio de exportação equivale a `canProceed` falso**
    - **Validates: Requirements 14.3, 14.4, 18.1, 18.4**

  - [ ]* 1.10 Escrever teste de propriedade (jqwik) para determinismo dos dois motores
    - **Property 11: Determinismo dos motores de cálculo**
    - Parametrizar o teste por motor (Motor_Indicadores e Motor_Compliance) e por função
    - **Validates: Requirements 7.15, 15.9, 26.2**

  - [ ] 1.11 Criar as portas `api` novas de outros módulos
    - `CertificadosVigentesPort` em `customs.api` (certificado vigente por exportação/país/NCM, Fórmula F8 linha Exigências do País)
    - `ExportacaoLeituraPort` em `export.api` (exportação por id, combo, exportações não concluídas)
    - _Requirements: 15.12, 27.7, 14.2, 18.5_

  - [ ] 1.12 Criar o tratamento de erros do módulo `compliance`
    - Implementar `ComplianceExceptionHandler` no mesmo padrão do `LogisticsExceptionHandler`, com envelope `{code,message,correlationId,errors}` para 422, 409, 403 e 404
    - Padronizar `@PreAuthorize("@rbac.can(tela, ação)")` para `compliance/licencas`
    - _Requirements: 21.12, 28.1, 28.2_

  - [ ] 1.13 Adicionar regra ArchUnit do módulo `compliance`
    - Restringir `compliance` às portas `api` de `customs`, `export`, `reference`, `integration` e `document`, no padrão da regra já existente de `logistics`
    - _Requirements: 28.8_

  - [ ] 1.14 Criar `ComplianceAiService`
    - Wrapper de IA do módulo `compliance`: recebe só indicadores calculados, instrui "Sem informação", guarda que descarta trechos com número/data/código ausente da entrada, cache por hash em `licenca_ai_insight` (criada na tarefa 4.x) e registro no ledger de uso de IA
    - _Requirements: 26.1, 26.3, 26.4, 26.5, 26.6, 26.7, 26.9, 26.10_

  - [ ]* 1.15 Escrever teste de propriedade (jqwik) para a guarda anti-alucinação do ComplianceAiService
    - **Property 13 (reaproveitada da spec anterior): Descarte de alucinação numérica no texto de IA**
    - Gerar textos e entradas aleatórias; verificar que só trechos com número/data/código fora da entrada são descartados
    - **Validates: Requirements 26.6**

  - [ ] 1.16 Estender `scripts/check-no-mocks.mjs` para as três telas novas
    - Adicionar `components/logistica/navios`, `components/logistica/containers`, `components/compliance/licencas` e os diálogos em `components/logistica/dialogs` aos diretórios varridos
    - _Requirements: 20.7_

- [ ] 2. Checkpoint - Fundações compartilhadas
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 3. Tela Navios
  - [ ] 3.1 Criar V62 (campos do navio) e V63 (ETA original do embarque)
    - Criar `V62__logistics_navio_fields.sql` com tipo, capacidade, unidade, `transportadora_id`, proprietário, ano de construção, comprimento, boca, calado, arqueação bruta, porte bruto, número da viagem, `bandeira_legado`, `version`, `created_at`, `updated_at`; migrar `bandeira` para código ISO com fallback em `bandeira_legado`; índice único parcial de IMO
    - Criar `V63__logistics_embarque_eta_original.sql` com `embarque.eta_original`, carregado retroativamente a partir do primeiro `eta` em `logistics_historico_alteracao` quando existir
    - _Requirements: 2.7, 3.4, 3.5_

  - [ ] 3.2 Criar V64 (cache de insight de IA do navio)
    - Criar `V64__logistics_navio_ai_insight.sql` com `navio_ai_insight`, mesma forma de `bill_of_lading_ai_insight`
    - _Requirements: 3.13_

  - [ ] 3.3 Implementar `derivarStatusNavio`, `selecionarViagemAtual`, `montarEscalas` e `localizarNavio`
    - Implementar o corpo das Fórmulas F1 e F2 no `MotorIndicadoresService`, incluindo o caso `PLANEJADO` sem ATA (Ponto de atenção A1) e a derivação do ETA original quando ainda não persistido
    - _Requirements: 1.2, 1.3, 1.5, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8_

  - [ ]* 3.4 Escrever teste de propriedade (jqwik) para status do navio e escalas
    - **Property 1: Status do navio deriva exaustivamente da Viagem_Atual**
    - **Property 3: Montagem e ordenação do Histórico de Escalas**
    - **Validates: Requirements 1.2, 1.3, 1.5, 3.7, 3.8, 4.4**

  - [ ] 3.5 Criar os DTOs de navio em `camelCase` e os tipos TS
    - Criar `NavioResumoDTO`, `NavioKpisDTO`, `NavioDetalheDTO`, `NavioEscalaDTO`, `NavioEmbarqueVinculadoDTO`, `NavioEntradaDTO`, com nomes idênticos ao `src/types/navios.ts` do design
    - Reescrever `src/types/navios.ts` com os tipos do design
    - _Requirements: 21.3, 21.4, 1.4_

  - [ ] 3.6 Backend: gerar o snapshot das chaves JSON dos DTOs de navio
    - Teste que serializa `NavioResumoDTO`, `NavioKpisDTO` e `NavioDetalheDTO` com todos os campos preenchidos e grava `backend/src/test/resources/contract/navios-keys.json`
    - _Requirements: 21.10, 21.11_

  - [ ] 3.7 Frontend: checar as chaves do backend contra os tipos TS de navio
    - Teste Karma (`navios-keys.contract.spec.ts`) que lê o snapshot e compara com `satisfies Record<keyof Navio..., true>` para cada tipo
    - _Requirements: 21.10, 21.11_

  - [ ]* 3.8 Escrever teste de propriedade (jqwik) para ida e volta de serialização de `NavioDTO`
    - **Property 17: Ida e volta de serialização de DTO** (parte do navio)
    - **Validates: Requirements 21.10**

  - [ ] 3.9 Publicar `docs/navios-contract.md`
    - Endpoints, ações de RBAC, parâmetros, DTOs, vocabulários, Fórmulas F1–F3, regra de "escala registrada" e de ETA original
    - _Requirements: 21.1, 21.2_

  - [ ] 3.10 Implementar `NaviosBffController` e `NavioApplicationService`: KPIs e lista
    - `GET /bff/logistica/navios` com filtros (busca por nome/IMO sem acento/caixa, tipo, status, bandeira) combinados com E lógico, paginação (20/100) ordenada por nome
    - `GET /bff/logistica/navios/kpis` pelo `MotorIndicadoresService`
    - `GET /bff/logistica/navios/opcoes` para os combos de navio em outras telas, com permissão `logistica/navios` `view` ou `logistica/embarque` `view`
    - 403 sem `logistica/navios` `view`
    - _Requirements: 1.1, 1.4, 1.6, 1.7, 1.9, 1.13, 23.7_

  - [ ]* 3.11 Escrever teste de propriedade (jqwik) para o invariante de KPIs de navios
    - **Property 2: Invariante de soma dos KPIs de navios**
    - **Validates: Requirements 1.8**

  - [ ] 3.12 Implementar o cadastro "Rastrear Navio" (criar e editar)
    - `POST`/`PUT` com IMO validado (422 "IMO inválido"), unicidade de IMO por Tenant (409 "IMO já cadastrado"), capacidade > 0 (422), controle por `version` (409)
    - Registrar criação e edição no Historico_Alteracoes com `entity_type = NAVIO`
    - 403 sem `logistica/navios` `create`
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.5, 2.6, 2.7, 2.9, 2.10, 2.11_

  - [ ] 3.13 Implementar o detalhe do navio e o resumo de IA
    - `GET /{id}` com as abas Especificações, Viagem Atual, Histórico de Escalas, Embarques Vinculados (com containers agrupados por embarque); Sem_Dados em velocidade e campos de especificação não preenchidos; 404 para outro Tenant
    - `GET /{id}/ia` pelo `LogisticsAiService`, com `model`/`generatedAt`/`cached`
    - _Requirements: 3.1, 3.2, 3.6, 3.9, 3.10, 3.11, 3.12, 3.13_

  - [ ]* 3.14 Escrever teste de propriedade (jqwik) para consistência entre Navios e Embarques
    - **Property 16 (parte): Consistência de valores entre telas** — número, status, ETA, ATA, dias de atraso e `containerCount` iguais entre a aba Embarques Vinculados e `Servico_Embarques`
    - **Validates: Requirements 3.9, 27.2**

  - [ ] 3.15 Implementar exportação CSV e PDF da lista de navios
    - CSV com separador `;`, BOM UTF-8, pt-BR, escape de `=`, `+`, `-`, `@`; PDF com Tenant, data/hora e filtros, no padrão de Embarques; registrar a exportação no log de auditoria; 403 sem `export` oculta os botões
    - _Requirements: 4.1, 4.2, 4.3, 4.7, 4.8, 4.9_

  - [ ]* 3.16 Escrever teste de propriedade (jqwik) para escape do CSV de navios
    - **Property do escape de CSV, reaproveitando a forma da Propriedade 3 de `logistica-embarques-portos-transportadoras-producao`, parametrizada para a Tela_Navios**
    - **Validates: Requirements 4.2**

  - [ ] 3.17 Frontend: `NaviosHttpService`
    - Serviço HTTP para lista, KPIs, detalhe, escalas, embarques vinculados, cadastro, edição, exportação e IA
    - Atualizar `LogisticsRegistrosHttpService.getNavios` para consumir `/bff/logistica/navios/opcoes`
    - _Requirements: 20.1, 20.3, 23.2_

  - [ ] 3.18 Frontend: `navios.component` (lista e KPIs)
    - Consumir lista e KPIs reais; filtros de bandeira como Combo_Referencia, tipo e status como seleção com os valores do contrato; destaque de linha com alerta de atraso; "Limpar", "CSV" e "PDF" com permissões; estado vazio e de carregamento
    - _Requirements: 1.9, 1.10, 1.11, 4.8, 4.9, 28.7_

  - [ ] 3.19 Frontend: `novo-navio-dialog` (Rastrear Navio)
    - Bandeira e operador como Combo_Referencia; IMO como Campo_Mascarado de 7 dígitos com validador "IMO inválido"; grade de 2 colunas em tela larga e 1 em tela estreita; confirmação e abertura do detalhe ao salvar
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.8_

  - [ ] 3.20 Frontend: `navio-detail-dialog`
    - Quatro abas consumindo o detalhe real; navegação da aba Embarques Vinculados para o detalhe do embarque em Tela_Embarques; "Gerado por IA" separado dos indicadores calculados; Sem_Dados nos campos sem fonte
    - _Requirements: 3.1, 3.10, 3.13, 23.9_

  - [ ] 3.21 Frontend: remover `NaviosMockService` e confirmar ausência de mocks
    - Excluir `NaviosMockService` e as importações restantes em `navios.component`, `navio-detail-dialog` e `novo-navio-dialog`; executar `lint:mocks`
    - _Requirements: 20.1, 20.2, 20.6_

- [ ] 4. Checkpoint - Tela Navios
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 5. Tela Containers
  - [ ] 5.1 Criar V65 (campos do container) e V66 (anexos do container)
    - Criar `V65__logistics_container_fields.sql` com tamanho, tipo de equipamento, status, `navio_id`, booking, BL, commodity, shipper, consignee, portos de origem/destino, Free Days, taxas, moeda, Free Days de detention, datas de movimentação, `version`, `updated_at`, `created_by`; preencher `status`/`tamanho`/`tipo_equipamento` das linhas existentes pelo mapa legado→novo; índice único parcial de número para containers não `DEVOLVIDO`
    - Criar `V66__logistics_container_arquivo.sql` no padrão de `embarque_arquivo` (V59)
    - _Requirements: 6.10, 6.11, 22.1_

  - [ ] 5.2 Criar V67 (cache de insight de IA do container)
    - Criar `V67__logistics_container_ai_insight.sql`, mesma forma de V64
    - _Requirements: 7.17_

  - [ ] 5.3 Implementar as fórmulas de demurrage, detention, projeção e risco no Motor_Indicadores
    - Implementar `calcularDiasDemurrage`, `calcularCustos`, `calcularProjecao`, `classificarRiscoDemurrage`, `calcularKpisContainers`, `contarChipsStatus`, `derivarLocalizacaoContainer` (Fórmulas F4 e F5), com arredondamento HALF_UP e Sem_Dados quando a data de descarga não existe
    - _Requirements: 7.4, 7.5, 7.6, 7.7, 7.10, 7.11, 7.12, 7.13, 7.14, 5.1, 5.2, 5.7_

  - [ ]* 5.4 Escrever testes de propriedade (jqwik) para demurrage, KPIs e localização de containers
    - **Property 6: KPIs de containers consistentes com o conjunto filtrado**
    - **Property 7: Localização do container é uma função total do status**
    - **Property 13 (parte): propriedade metamórfica do custo de demurrage**
    - **Validates: Requirements 5.1, 7.11, 7.12, 5.7, 7.16**

  - [ ] 5.5 Implementar validação de datas de movimentação e consistência de pesos do container
    - Validador de ordem `gate-in ≤ embarque ≤ descarga ≤ gate-out ≤ devolução` e exigência de data por status (422 "Datas fora de ordem" ou campo ausente); reaproveitar `ContainerPesosValidator` para peso bruto = tara + líquido
    - _Requirements: 7.8, 7.9, 6.6, 6.9_

  - [ ]* 5.6 Escrever teste de propriedade (jqwik) para pesos e ordem de datas do container
    - **Property 9: Consistência de pesos e de datas de movimentação do container**
    - **Validates: Requirements 6.6, 7.9**

  - [ ] 5.7 Criar os DTOs de container em `camelCase` e os tipos TS
    - Criar `ContainerResumoDTO`, `ContainerKpisDTO`, `ContainerChipsDTO`, `ContainerDetalheDTO`, `ContainerEntradaDTO`, idênticos ao `src/types/containers.ts` do design
    - Reescrever `src/types/containers.ts`
    - _Requirements: 21.3, 21.4_

  - [ ] 5.8 Backend: gerar o snapshot das chaves JSON dos DTOs de container
    - Gravar `backend/src/test/resources/contract/containers-keys.json`
    - _Requirements: 21.10, 21.11_

  - [ ] 5.9 Frontend: checar as chaves do backend contra os tipos TS de container
    - `containers-keys.contract.spec.ts` com comparação exaustiva e tipada
    - _Requirements: 21.10, 21.11_

  - [ ]* 5.10 Escrever teste de propriedade (jqwik) para ida e volta de serialização de `ContainerDTO`
    - **Property 17: Ida e volta de serialização de DTO** (parte do container)
    - **Validates: Requirements 21.10**

  - [ ] 5.11 Publicar `docs/containers-contract.md`
    - Endpoints, ações de RBAC, parâmetros, DTOs, vocabulários, Fórmulas F4 e F5, mapa legado↔novo de tamanho/tipo
    - _Requirements: 21.1, 21.2, 8.4_

  - [ ] 5.12 Implementar `ContainersBffController` e `ContainerApplicationService`: resumo e lista
    - `GET /bff/logistica/containers` com filtros (busca por número/booking/BL sem acento/caixa, tamanho, tipo, navio, status) combinados com E lógico, paginação (20/100, ordenação padrão por última atualização, aceita número/status/Free Days)
    - `GET /resumo` com KPIs e chips sobre o conjunto filtrado sem o filtro de status
    - 403 sem `logistica/containers` `view`
    - _Requirements: 5.1, 5.2, 5.4, 5.5, 5.6, 5.12_

  - [ ]* 5.13 Escrever teste de propriedade (jqwik) para o invariante de chips de status
    - **Property 5: Invariante de soma dos chips de status de containers**
    - **Validates: Requirements 5.3**

  - [ ] 5.14 Implementar o cadastro "Novo Container" (criar e editar)
    - `POST`/`PUT` com ISO 6346 (422 via `Iso6346`), unicidade por Tenant entre containers não `DEVOLVIDO` (409 "Container já ativo"), preenchimento somente leitura a partir do embarque selecionado e 422 quando os campos enviados divergem do embarque, Free Days/taxas negativos (422), controle por `version` (409)
    - Tratar como o mesmo registro o container criado por esta tela e pela aba Containers do embarque; `containerCount` do embarque sempre igual à contagem por `embarque_id`
    - Registrar no Historico_Alteracoes com `entity_type = CONTAINER`
    - 403 sem `logistica/containers` `create`
    - _Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.6, 6.7, 6.8, 6.10, 6.11, 6.14, 6.15, 6.16_

  - [ ]* 5.15 Escrever teste de propriedade (jqwik) para ISO 6346 e invariante de `containerCount`
    - **Property 8: Validação ISO 6346 do número de container**
    - **Validates: Requirements 6.4, 6.11**

  - [ ] 5.16 Implementar mudança de status, anexos e OCR do container
    - `POST /{id}/status` exigindo a data correspondente por status (422 campo ausente)
    - Upload para o Servico_Armazenamento (PDF/PNG/JPEG até 15 MB, 422 com a causa), extração por `Servico_OCR` com sugestões aplicadas só por ação explícita, URL assinada no download, registro no Historico_Alteracoes
    - _Requirements: 7.8, 22.1, 22.2, 22.3, 22.8, 22.9, 22.10, 22.11_

  - [ ]* 5.17 Escrever teste de propriedade (jqwik) para aceitação de upload por tipo e tamanho
    - **Property 18: Aceitação de upload por tipo e tamanho**
    - **Validates: Requirements 22.2, 22.3**

  - [ ] 5.18 Implementar o resumo de IA do container e o detalhe
    - `GET /{id}` com as abas Informações, Datas e Demurrage; `GET /{id}/ia` pelo `LogisticsAiService`; Sem_Dados com o motivo "Sem fonte do armador ou terminal" em valor cobrado por terceiros; 404 para outro Tenant
    - _Requirements: 7.1, 7.2, 7.3, 7.13, 7.14, 7.17, 7.18_

  - [ ] 5.19 Implementar exportação CSV e PDF da lista de containers
    - CSV e PDF no padrão de Embarques, com filtros, status e KPIs do conjunto; registrar no log de auditoria; remover `ExportService` desta tela
    - _Requirements: 8.1, 8.2, 8.3, 8.6, 8.7, 8.8_

  - [ ]* 5.20 Escrever teste de propriedade (jqwik) para escape do CSV de containers
    - **Property do escape de CSV, mesma forma da 3.16, parametrizada para a Tela_Containers**
    - **Validates: Requirements 8.2**

  - [ ] 5.21 Frontend: `ContainersHttpService`
    - Serviço HTTP para resumo, lista, detalhe, cadastro, edição, mudança de status, anexos, exportação e IA; combos de embarque, navio, BL, produto, cliente e porto
    - _Requirements: 20.1, 20.3, 23.2_

  - [ ] 5.22 Frontend: `containers.component` (lista, KPIs e chips)
    - Consumir resumo real; chips com contagens do servidor e ação de clique recarregando a lista com o status; filtros com navio como Combo_Referencia, tamanho e tipo com os valores do contrato; destaque de risco de demurrage; remover `ExportService` e geração local de CSV/PDF
    - _Requirements: 5.8, 5.9, 5.10, 5.11, 8.1_

  - [ ] 5.23 Frontend: `novo-container-dialog`
    - Todos os campos de cadastro como Combo_Referencia (embarque, navio, BL, commodity, shipper, consignee, origem, destino); número como Campo_Mascarado `AAAA 0000000` normalizado para maiúsculas sem espaço; preenchimento somente leitura ao selecionar o embarque; seções com grade de 3/2/1 colunas
    - _Requirements: 6.1, 6.2, 6.3, 6.6_

  - [ ] 5.24 Frontend: `container-detail-dialog`
    - Três abas consumindo o detalhe real; "Gerado por IA" separado dos indicadores calculados; upload e sugestões de OCR com aplicação explícita
    - _Requirements: 7.1, 7.17, 22.5, 22.6, 22.7_

  - [ ] 5.25 Frontend: remover `ContainersMockService` e confirmar ausência de mocks
    - Excluir `ContainersMockService` e as importações restantes; executar `lint:mocks`
    - _Requirements: 20.1, 20.2, 20.6_

- [ ] 6. Checkpoint - Tela Containers
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 7. Tela Compliance & Licenças
  - [ ] 7.1 Criar V68 (campos da licença) e V69 (sequência do número)
    - Criar `V68__compliance_licenca_fields.sql` estendendo `licenca` com número oficial, `empresa_id`, `product_id`, código do produto, país de destino, `orgao_regulador_id`, `orgao_legado`, `responsavel_id`, `export_id`, `contrato_id`, observações, score, risco, status oficial e metadados de auditoria; ampliar o vocabulário de `status`/`tipo`; migrar `licenca.orgao` para `orgao_regulador_id` por correspondência exata, preservando o texto sem correspondência em `orgao_legado`; índice único parcial de número oficial por órgão
    - Criar `V69__compliance_licenca_numero_sequence.sql` com `licenca_numero_sequence`
    - _Requirements: 21.5, 21.6, 21.9, 11.11, 11.12, 11.13_

  - [ ] 7.2 Implementar `NumeroLicencaGenerator`
    - Incremento atômico por Tenant e ano (`INSERT ... ON CONFLICT DO UPDATE ... RETURNING`), formatando `LIC-AAAA-NNNNN` (Fórmula F11)
    - _Requirements: 11.7, 11.8_

  - [ ]* 7.3 Escrever teste de propriedade (jqwik) para geração e unicidade do número da licença
    - **Property 19: Geração e unicidade do número da licença**
    - **Validates: Requirements 11.7, 11.8**

  - [ ] 7.4 Criar V70 (verificações), V71 (restrições regulatórias) e V72 (planos de ação)
    - Criar `V70__compliance_licenca_verificacao.sql` (append-only), `V71__compliance_restricao_regulatoria.sql` (com `CHECK` de datas) e `V72__compliance_licenca_plano_acao.sql` (plano e evidências)
    - _Requirements: 21.6, 9.5, 9.6, 12.7_

  - [ ] 7.5 Criar V73 (documentos), V74 (timeline), V75 (cache de consulta oficial) e V76 (insight de IA)
    - Criar as quatro migrations no padrão de V54/V55, append-only onde aplicável
    - _Requirements: 21.6, 12.8, 12.9, 17.3, 12.10_

  - [ ] 7.6 Implementar `executarVerificacoes` completo e `TimelineLicencaRepository`
    - Montar a entrada de cada verificação (documentos, certificados vigentes via `CertificadosVigentesPort`, restrições vigentes, status oficial) e persistir em `licenca_verificacao`; implementar o repositório append-only com publicação em `AuditEvent`
    - _Requirements: 16.1, 16.2, 16.3, 16.4, 16.5, 12.9_

  - [ ]* 7.7 Escrever teste de propriedade (jqwik) para exigências por país
    - **Property 15: Exigências por país cobertas por certificado vigente ou "Ausente"**
    - **Validates: Requirements 12.3**

  - [ ] 7.8 Criar os DTOs de licença em `camelCase` e os tipos TS
    - Criar `LicencaResumoDTO`, `LicencaKpisDTO`, `LicencaDetalheDTO`, `VerificacaoDTO`, `ExigenciaPaisDTO`, `RestricaoDTO`, `PlanoAcaoDTO`, `TimelineEventoDTO`, `ValidacaoExportacaoDTO`, `ExportacaoBloqueadaDTO`, `LicencaEntradaDTO`, idênticos ao `src/types/licencas.ts` do design
    - Reescrever `src/types/licencas.ts`
    - _Requirements: 21.3, 21.4_

  - [ ] 7.9 Backend: gerar o snapshot das chaves JSON dos DTOs de licença
    - Gravar `backend/src/test/resources/contract/licencas-keys.json`
    - _Requirements: 21.10, 21.11_

  - [ ] 7.10 Frontend: checar as chaves do backend contra os tipos TS de licença
    - `licencas-keys.contract.spec.ts` com comparação exaustiva e tipada
    - _Requirements: 21.10, 21.11_

  - [ ]* 7.11 Escrever teste de propriedade (jqwik) para ida e volta de serialização de `LicencaDTO`
    - **Property 17: Ida e volta de serialização de DTO** (parte da licença)
    - **Validates: Requirements 21.10**

  - [ ] 7.12 Publicar `docs/licencas-contract.md`
    - Endpoints, ações de RBAC, parâmetros, DTOs, vocabulários, pesos e Fórmulas F6 a F12, tabela de equivalência de status oficial
    - _Requirements: 21.1, 21.2_

  - [ ] 7.13 Implementar `LicencasBffController` e `LicencaApplicationService`: KPIs e lista
    - `GET /bff/compliance/licencas` com filtros (busca sem acento/caixa, tipo, status efetivo, órgão, país, risco, validade início/fim com os dois limites incluídos) combinados com E lógico, 422 "Data início deve ser menor ou igual à data fim", paginação (20/100)
    - `GET /kpis` pelo Motor_Compliance (Fórmula F7)
    - 403 sem `compliance/licencas` `view`
    - _Requirements: 10.1, 10.2, 10.3, 10.4, 10.5, 10.9, 9.1, 9.10_

  - [ ]* 7.14 Escrever teste de propriedade (jqwik) para filtro de intervalo de validade e invariante de status efetivo
    - **Property 20: Invariante de soma por status efetivo e Dado_Real nunca inventado** (parte do invariante de status)
    - Incluir o caso do filtro de validade com os dois limites incluídos
    - **Validates: Requirements 10.3, 10.9**

  - [ ] 7.15 Implementar o painel "Restrições e Embargos Ativos" e o cadastro de restrições
    - `RestricoesBffController`: lista de vigentes ordenada por severidade e data de início decrescentes, cadastro e encerramento com permissão `edit`, 422 "Data fim deve ser maior ou igual à data início"
    - Leitura do tratamento administrativo da DU-E vinculada como restrição de fonte "Siscomex", somente quando o órgão devolve o dado
    - _Requirements: 9.2, 9.3, 9.4, 9.5, 9.6, 9.8_

  - [ ]* 7.16 Escrever teste de propriedade (jqwik) para vigência e ordenação do painel de restrições
    - **Property 20: Invariante de soma por status efetivo e Dado_Real nunca inventado** (parte do painel de restrições)
    - **Validates: Requirements 9.2, 9.3**

  - [ ] 7.17 Implementar o cadastro de licença (Nova Licença)
    - `POST`/`PUT` com as abas Dados Gerais e Vinculações, preenchimento somente leitura do código do produto e dos campos vindos da exportação vinculada (422 em divergência), geração do número pelo `NumeroLicencaGenerator`, 422 validade < emissão, 409 número oficial duplicado para o órgão, controle por `version` (409)
    - Ao salvar, calcular score/verificações, registrar "Cadastro da Licença" na Timeline_Licenca e publicar `AuditEvent`
    - 403 sem `compliance/licencas` `create`
    - _Requirements: 11.1, 11.2, 11.3, 11.4, 11.5, 11.6, 11.9, 11.10, 11.14, 11.15, 11.16_

  - [ ] 7.18 Implementar renovar, suspender e cancelar licença
    - `POST /{id}/renovar` (422 nova validade não posterior, 409 licença cancelada), `/suspender` e `/cancelar` com motivo obrigatório; recalcular score/verificações na renovação; registrar na Timeline_Licenca; 403 oculta/desabilita "Renovar"
    - _Requirements: 13.1, 13.2, 13.3, 13.4, 13.5, 13.6_

  - [ ] 7.19 Implementar validar licença e validar exportação
    - `POST /{id}/validar` executando as verificações e persistindo o resultado
    - `POST /validar-exportacao` chamando `classificarBloqueio`/`validarExportacao`, devolvendo `score`/`issues`/`canProceed` com `sourceKind`/`sourceId` por pendência, sem escrita em órgão regulador nem na exportação; 404 para exportação de outro Tenant; 403 sem `validate`; registro no log de auditoria
    - _Requirements: 14.1, 14.2, 14.3, 14.4, 14.5, 14.6, 14.7, 14.8, 14.9, 14.10_

  - [ ] 7.20 Implementar o KPI e a lista de exportações bloqueadas
    - Expor o KPI Exportações Bloqueadas e a lista com motivos pela mesma função `classificarBloqueio`; zero e lista vazia sem exportação; expor `ExportacaoBloqueadaPort` ao dashboard principal e à Tela_Embarques sem alterar `ComplianceAlertCountPort`
    - _Requirements: 18.2, 18.3, 18.5, 18.6_

  - [ ] 7.21 Implementar a sincronização somente leitura de licenças
    - `POST /sincronizar` consultando `LpcoLookupApi` para licenças com órgão integrado e número oficial informado; cache de 5 minutos por licença e Tenant em `licenca_consulta_oficial`; Sem_Dados "Órgão sem integração" para ANVISA e outros; "Não configurado" preservando o último status quando a credencial do Siscomex falta; código de erro estável e preservação do último status na indisponibilidade; resumo de consultados/atualizados/sem integração/com falha; divergência registrada na Timeline_Licenca e na verificação Status Oficial sem alterar o status persistido
    - _Requirements: 17.1, 17.2, 17.3, 17.4, 17.5, 17.6, 17.7, 17.8, 17.9, 17.10, 17.11, 25.1, 25.2, 25.3, 25.4, 25.6, 25.8_

  - [ ] 7.22 Implementar o detalhe da licença e as abas Validações, Exigências, Restrições, Timeline
    - `GET /{id}` com Status_Efetivo_Licenca, score, risco e data do cálculo; abas com os dados persistidos; Sem_Dados "Sem exigência cadastrada" quando não há exigência; Timeline paginada (50) em ordem decrescente, append-only; estado vazio por aba; 404 para outro Tenant
    - _Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.6, 12.8, 12.9, 12.11, 12.12_

  - [ ] 7.23 Implementar a aba Planos de Ação e evidências
    - Criar, editar e concluir planos com responsável (Combo_Referencia de usuários) e prazo (Campo_Data); evidências anexadas ao Servico_Armazenamento; mudança de plano registrada na Timeline_Licenca
    - _Requirements: 12.7, 12.9_

  - [ ] 7.24 Implementar anexos, OCR e resumo de IA da licença
    - Upload para o Servico_Armazenamento (PDF/PNG/JPEG até 15 MB, 422 com a causa); OCR extraindo número oficial, órgão, produto, país, emissão e validade com sugestões aplicadas só por ação explícita; discrepância registrada sem alterar o campo; data inválida ou ausente sem sugestão; URL assinada no download; falha de OCR ou franquia esgotada mantém o arquivo; cada anexo e aplicação registrados na Timeline_Licenca; `GET /{id}/ia` pelo `ComplianceAiService`
    - _Requirements: 12.10, 22.1, 22.2, 22.3, 22.4, 22.5, 22.6, 22.7, 22.8, 22.9, 22.10, 22.11_

  - [ ] 7.25 Implementar a exportação PDF de licenças
    - PDF com Tenant, data/hora, filtros, KPIs, painel de restrições e lista completa do conjunto filtrado, pt-BR; registro no log de auditoria; 403 oculta "Exportar PDF"
    - _Requirements: 19.1, 19.2, 19.3, 19.4, 19.5_

  - [ ] 7.26 Frontend: `LicencasHttpService`
    - Serviço HTTP para KPIs, painel, lista, detalhe e abas, cadastro, edição, renovar/suspender/cancelar, validar, validar exportação, sincronizar, exportações bloqueadas, PDF; combos de empresa, produto, país, órgão regulador, responsável, exportação e contrato
    - _Requirements: 20.1, 20.3, 23.2_

  - [ ] 7.27 Frontend: `licencas.component` (KPIs, painel e lista)
    - Remover a geração de número por `Math.random()`; filtros com órgão/país/empresa como Combo_Referencia, validade como Campo_Data, tipo/status/risco como seleção; destaque de vencidas e risco alto/crítico; "Limpar" recarrega sem filtros; estado vazio do painel "Nenhuma restrição cadastrada"
    - _Requirements: 20.1, 20.2, 10.6, 10.7, 10.8, 10.10, 9.4, 9.9_

  - [ ] 7.28 Frontend: `licenca-dialog` (Nova Licença)
    - Abas Dados Gerais e Vinculações; todos os campos de cadastro como Combo_Referencia; preenchimento somente leitura do código do produto e dos campos da exportação vinculada; grade de 2/1 colunas
    - _Requirements: 11.1, 11.2, 11.3, 11.4, 11.5, 11.6_

  - [ ] 7.29 Frontend: `licenca-detail-dialog`
    - Sete abas consumindo dados reais; "Validar", "Renovar", "Sincronizar" e "Validar Exportação" com permissões; "Fonte: Siscomex"/"Fonte: MAPA" com data da consulta; "Gerado por IA" separado dos indicadores; pendências da validação de exportação navegam ao registro de origem
    - _Requirements: 12.1, 13.1, 14.2, 17.10, 12.10, 14.5_

  - [ ] 7.30 Frontend: remover `LicencasMockService` e confirmar ausência de mocks
    - Excluir `LicencasMockService` e as importações restantes em `licencas.component`, `licenca-dialog` e `licenca-detail-dialog`; remover `exportacaoMockService.ts` se não é mais usado fora destas telas; executar `lint:mocks`
    - _Requirements: 20.1, 20.2, 20.6_

- [ ] 8. Checkpoint - Tela Compliance & Licenças
  - Ensure all tests pass, ask the user if questions arise.

- [ ] 9. Integração final
  - [ ] 9.1 Ligar o dashboard principal e a Tela_Embarques aos indicadores de compliance
    - Dashboard principal e Tela_Embarques passam a consumir `ExportacaoBloqueadaPort` e `LicencaIndicadoresPort` para licenças vencidas, vencendo em 30 dias, não conformidades e exportações bloqueadas, com cache de no máximo 60 segundos
    - _Requirements: 27.9, 16.4_

  - [ ]* 9.2 Escrever teste de propriedade (jqwik) para consistência entre telas e dashboard
    - **Property 16: Consistência de valores entre telas e dashboard**
    - **Validates: Requirements 3.9, 27.2, 27.3, 27.4, 27.9**

  - [ ] 9.3 Confirmar reaproveitamento das propriedades de máscara, data e busca normalizada
    - Teste de integração leve confirmando que `InputMaskDirective`, `date-utils.ts` e `ref-autocomplete` cobrem os novos campos das três telas sem alteração de comportamento, sem recriar as Propriedades 14, 15 e 17 de `logistica-embarques-portos-transportadoras-producao`
    - _Requirements: 20.9, 24.1, 24.2, 24.8, 24.9, 24.10, 24.12_

  - [ ] 9.4 Frontend: aplicar `InputMaskDirective` e `Campo_Data` aos campos que hoje são texto livre
    - CPF/CNPJ/telefone de empresa, shipper, consignee e responsável; datas de emissão, validade, prazo do plano, início/fim da restrição e datas de movimentação do container como Campo_Data
    - _Requirements: 24.1, 24.2, 24.3, 24.4, 24.5, 24.8, 24.9, 24.10, 24.11, 24.12_

  - [ ] 9.5 Frontend: aplicar `ref-autocomplete` aos campos de texto livre restantes
    - Bandeira, operador, navio, shipper, consignee, commodity, empresa, produto, país de destino e órgão em `novo-navio-dialog`, `novo-container-dialog` e `licenca-dialog`; busca no servidor com limite de 50 resultados quando o cadastro tem mais de 500 itens; carregamento de cada combo uma vez por sessão de tela
    - _Requirements: 23.1, 23.3, 23.4, 23.5, 23.6, 23.8, 23.9, 23.10_

  - [ ] 9.6 Migrar as concessões de `compliance/painel` e atualizar `docs/rbac-guia-permissoes.md`
    - Confirmar que as concessões existentes continuam válidas após a tarefa 1.1 e documentar as telas/ações novas
    - _Requirements: 20.8, 20.9, 28.1_

  - [ ] 9.7 Frontend: limpeza final dos mocks e consistência de flags
    - Confirmar que as três telas não dependem de nenhuma flag de ambiente, remover qualquer importação residual de `*MockService` fora das três telas que só elas usavam, e executar `lint:mocks` sobre `navios`, `containers` e `licencas` no CI
    - _Requirements: 20.1, 20.2, 20.3, 20.6, 20.7_

  - [ ]* 9.8 Escrever testes de integração do backend das três telas
    - RLS com PostgreSQL real e dois Tenants nas tabelas V60–V76; matriz RBAC (403) por ação; 404 para identificador de outro Tenant; migração de `licenca.orgao`, `embarque.eta_original` e status de container com dataset pré-existente, sem perda de linhas
    - _Requirements: 28.3, 28.4, 29.3, 29.9_

- [-] 10. Checkpoint final - Ensure all tests pass
  - Ensure all tests pass, ask the user if questions arise.

## Notes

- Tarefas com `*` são sub-tarefas opcionais de **propriedade** (jqwik/fast-check) e são implementadas, porque validam o Motor_Indicadores, o Motor_Compliance e os validadores centrais do domínio. Não há sub-tarefas opcionais de teste de integração com banco nem de teste de componente neste plano; se o time quiser esse nível de cobertura, cria tarefas específicas depois.
- As checagens de chaves JSON (3.6/3.7, 5.8/5.9, 7.9/7.10) não são opcionais, porque protegem o contrato entre backend e frontend, no mesmo critério da spec anterior.
- Cada requisito é referenciado por tarefa para rastreabilidade; os checkpoints validam o trabalho de forma incremental.
- Testes de propriedade usam no mínimo 100 iterações e a tag `// Feature: logistica-compliance-navios-containers-licencas-producao, Property {n}: {texto}`. Há exatamente um teste por propriedade do design, exceto as Propriedades 14, 15 e 17 de `logistica-embarques-portos-transportadoras-producao`, que são reaproveitadas sem novo teste (tarefa 9.3).
- Os endpoints de navios e containers ficam em `NaviosBffController` e `ContainersBffController` (novos), para não haver edição concorrente com `EmbarqueBffController`, `RegistrosBffController` e `EmbarqueContainerBffController`. A tarefa 3.17 muda `LogisticsRegistrosHttpService.getNavios` para o novo caminho de opções, sem alterar outros consumidores.
- Nenhuma tarefa escreve em Siscomex, MAPA ou BACEN; toda consulta regulatória desta feature é GET.
- O vocabulário legado de tamanho/tipo de container do embarque (`20GP`/`40HC`/`40HQ`/`BULK`) não muda; a tarefa 1.3 cria o mapa de conversão e a tarefa 5.14 o aplica nas duas direções.

## Task Dependency Graph

```json
{
  "waves": [
    { "id": 0, "tasks": ["1.1", "1.2", "1.3", "1.4", "1.6", "1.11", "1.12", "1.13", "1.16"] },
    { "id": 1, "tasks": ["1.5", "1.7", "1.8", "1.14"] },
    { "id": 2, "tasks": ["1.9", "1.10", "1.15"] },
    { "id": 3, "tasks": ["3.1", "3.2", "5.1", "5.2", "7.1", "7.4", "7.5"] },
    { "id": 4, "tasks": ["3.3", "7.2", "7.6"] },
    { "id": 5, "tasks": ["3.4", "3.5", "5.3", "5.5", "7.3", "7.7", "7.8"] },
    { "id": 6, "tasks": ["3.6", "3.9", "5.4", "5.6", "5.7", "7.9", "7.12"] },
    { "id": 7, "tasks": ["3.7", "3.8", "3.10", "5.8", "5.11", "7.10", "7.11", "7.13"] },
    { "id": 8, "tasks": ["3.11", "3.12", "5.9", "5.10", "5.12", "7.14", "7.15"] },
    { "id": 9, "tasks": ["3.13", "5.13", "5.14", "7.16", "7.17"] },
    { "id": 10, "tasks": ["3.14", "3.15", "5.15", "5.16", "7.18", "7.19"] },
    { "id": 11, "tasks": ["3.16", "3.17", "5.17", "5.18", "7.20", "7.21"] },
    { "id": 12, "tasks": ["3.18", "3.19", "5.19", "5.21", "7.22", "7.23"] },
    { "id": 13, "tasks": ["3.20", "5.20", "5.22", "7.24", "7.25"] },
    { "id": 14, "tasks": ["3.21", "5.23", "7.26"] },
    { "id": 15, "tasks": ["5.24", "7.27"] },
    { "id": 16, "tasks": ["5.25", "7.28"] },
    { "id": 17, "tasks": ["7.29"] },
    { "id": 18, "tasks": ["7.30"] },
    { "id": 19, "tasks": ["9.1", "9.4", "9.5", "9.6"] },
    { "id": 20, "tasks": ["9.2", "9.3", "9.7"] },
    { "id": 21, "tasks": ["9.8"] }
  ]
}
```
