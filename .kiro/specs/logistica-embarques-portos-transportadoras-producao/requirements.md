# Requirements Document

## Introduction

Esta feature leva para produção três telas do módulo de Logística do EIP (Export Intelligence Platform): **Embarques** (`/home-logged/logistica/embarque` e `/embarque/novo`), **Portos & Terminais** (`/logistica/portos`) e **Transportadoras** (`/logistica/transportadoras`). Hoje as telas rodam sobre mocks do frontend. A entrega as liga ao backend real e à GCP (Storage, OCR, Vertex AI), sem nenhum mock, e faz com que os números exibidos em qualquer tela do EIP venham da mesma fonte.

### Diagnóstico do que existe (inspeção do código)

**Frontend**
- `embarque-lista` e `embarque-form` injetam `LOGISTICS_SERVICE`. A flag `environment.realApis.logistics` está `false`, então o mock `EmbarqueMockService` é o serviço ativo. Mesmo com a flag ligada, `LogisticsHttpService` delega ao mock em `updateEmbarque`, `deleteEmbarque`, `getRotas`, `getAIRouteSuggestion`, `getTimelineTracking`, `generateDocuments` e na agregação do dashboard. Ele também preenche `exporter_name`, `commodity` e `quantity` com valores vazios ou zero e entrega UUIDs no lugar de nomes de porto.
- `embarque-form.component.ts` tem métodos "Mock:" (análise IA, Siscomex, upload, auditoria) e dados de auditoria fictícios (João Silva, Maria Santos). `embarque-lista.component.ts` tem "Dashboard Metrics - Mock Data" e "Real-time Alerts - Mock Data".
- `portos.component.ts` usa `PortosMockService` (inclusive `simulateExport`, que devolve "Porto de Santos" fixo). `transportadoras.component.ts` e `transportadora-detail-dialog` usam `TransportadorasMockService`. A simulação de transporte usa `AI_SERVICE`, que devolve "Transportadora Mock" em `ai-mock.service.ts`.
- Os tipos ficam em `src/types/` (`embarque.ts` em snake_case; `portos.ts` e `transportadoras.ts` em camelCase).
- Já existem: `LogisticsRegistrosHttpService` (navios e transportadoras somente leitura), `ref-autocomplete`, `InputMaskDirective` (cpf, cnpj, telefone, cep), `br-document.validators.ts` (`isValidCpf`, `isValidCnpj`), `ReferenciasHttpService`, e datepicker Material já usado em outras telas.

**Backend**
- Módulo `logistics`: `EmbarqueBffController` (`/bff/logistica/embarques`: listar com filtro só por status, dashboard `{total, porStatus}`, por id, criar, transição, concluir, cancelar) e `RegistrosBffController` (`/bff/logistica/portos|transportadoras|navios`, somente leitura). Tabelas V9: `porto(code,name,country)`, `transportadora(name,tipo,contato)`, `navio(name,imo,bandeira)`, `embarque` (referência, status, portos, navio, transportadora, ETD, ETA, modal, `version`), `container(numero,tipo,tara)`. Não há campos de exportador, importador, commodity, quantidade, incoterm, booking, BL, frete, datas reais, custos, nem tabela de histórico de alterações. Não há cadastro de CNPJ, país, cidade ou contato da transportadora, e não há cadastro de infraestrutura do porto.
- Módulo `customs` (prefixos `Due*`, `Re*`, `Cert*`, `Inv*`, `Pack*`, `Bl*`) com migrations V42 a V48. `packing_list` e `bill_of_lading` já têm `embarque_id`. `due_declaration`, `re_record`, `export_certificate` e `commercial_invoice` ligam por `export_id`. Contratos em `docs/*-contract.md`.
- Módulo `reference`: `/bff/referencias/{portos,incoterms,modais,unidades,moedas}`, países e localidades (`porto_referencia` V43, `country` V30, `br_states_cities` V31).
- Módulo `integration`: Siscomex (`DueLookupApi`, leitura de DU-E e LPCO), MAPA via LPCO (modelos E00120, E00104, E00105) e BACEN PTAX, todos somente leitura (`docs/integrations-government.md`).
- GCP: `StoragePort` (upload e URL assinada), `OcrExtractionUseCase` (Gemini multimodal, profile `cloud`), `AnalyzeUseCase` (tarefas de IA com medição de franquia), tarefa `TRANSPORT_SIMULATION`.
- Módulo `compliance` com `AuditEvent` e `AuditoriaBffController`. Última migration aplicada: V48.

### Escopo e fora de escopo

- Dentro: as três telas, os endpoints e tabelas novas necessários, o contrato de DTOs e as integrações de leitura.
- Fora: escrita em Siscomex, MAPA/Vigiagro ou BACEN (proibida); telas de Navios e Containers (apenas reaproveitadas como fonte de dados); integração com provedor de rastreamento de navios (AIS) e com fonte externa de congestionamento portuário, que não existem hoje no EIP. Essas duas fontes não serão simuladas (ver Requisito 22).
- Entrega por tela: o usuário trabalha três telas por vez; cada requisito identifica a tela a que pertence.

## Glossary

- **EIP**: Export Intelligence Platform, a aplicação como um todo.
- **Frontend_EIP**: aplicação Angular do EIP.
- **Backend_EIP**: aplicação Spring Boot do EIP, acessada pelo prefixo `/bff`.
- **Tela_Embarques**: lista (`/logistica/embarque`) e formulário "Novo Embarque" (`/logistica/embarque/novo`) do Frontend_EIP, mais o detalhe do embarque.
- **Tela_Portos**: tela `/logistica/portos` do Frontend_EIP.
- **Tela_Transportadoras**: tela `/logistica/transportadoras` do Frontend_EIP.
- **Servico_Embarques**: serviços do Backend_EIP que expõem `/bff/logistica/embarques`.
- **Servico_Portos**: serviços do Backend_EIP que expõem o cadastro, os indicadores e a simulação de portos.
- **Servico_Transportadoras**: serviços do Backend_EIP que expõem o cadastro, os indicadores e a simulação de transportadoras.
- **Modulo_Customs**: módulo `customs` do Backend_EIP (DU-E, RE, certificados, invoice, packing list, bill of lading).
- **Servico_Referencias**: módulo `reference` do Backend_EIP (países, portos de referência, incoterms, modais, unidades, moedas, localidades).
- **Gateway_Regulatorio**: módulo `integration` do Backend_EIP, que consulta Siscomex (DU-E, LPCO), MAPA (via LPCO) e BACEN (PTAX).
- **Servico_Armazenamento**: `StoragePort` do Backend_EIP sobre o Google Cloud Storage.
- **Servico_OCR**: `OcrExtractionUseCase` do Backend_EIP.
- **Servico_IA**: `AnalyzeUseCase` do Backend_EIP, que usa o Vertex AI.
- **Motor_Indicadores**: componente determinístico do Backend_EIP que calcula scores, alertas, riscos, níveis de congestionamento e KPIs a partir de dados persistidos, sem uso de IA.
- **Combo_Referencia**: campo de seleção com busca (`ref-autocomplete` ou equivalente) que aceita apenas itens de uma lista de cadastro.
- **Campo_Mascarado**: campo de texto com máscara de digitação (`InputMaskDirective`) e validador.
- **Campo_Data**: campo de data com calendário (datepicker) que também aceita digitação no formato `dd/MM/aaaa`.
- **Contrato_DTO**: documento `docs/<tela>-contract.md` que lista endpoints, DTOs e regras, no padrão dos contratos existentes.
- **DTO**: objeto de transferência do Backend_EIP (record Java) serializado em JSON.
- **Tipo_TS**: interface TypeScript do Frontend_EIP que representa um DTO.
- **Embarque_Ativo**: embarque cujo status é diferente de `ENTREGUE` e `CANCELADO`.
- **Dado_Real**: dado persistido no banco do Backend_EIP, lido de órgão regulador ou extraído de documento do Servico_Armazenamento.
- **Sem_Dados**: estado visual que informa que não há Dado_Real para o indicador, em lugar de um valor inventado.
- **RBAC**: controle de acesso por perfil via `@rbac.can(tela, ação)`.
- **RLS**: Row Level Security do PostgreSQL por organização.
- **Tenant**: organização do usuário autenticado.
- **Historico_Alteracoes**: registro append-only de quem alterou o quê e quando em um embarque, porto ou transportadora.

## Requirements

### Requirement 1: Eliminação de mocks e ativação dos serviços reais

**User Story:** Como gestor de exportação, quero que as três telas usem somente serviços reais, para que nenhum dado fictício apareça em produção.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL ligar Tela_Embarques, Tela_Portos e Tela_Transportadoras apenas a serviços HTTP que consomem o Backend_EIP.
2. THE Frontend_EIP SHALL remover de Tela_Embarques, Tela_Portos e Tela_Transportadoras as dependências de `EmbarqueMockService`, `PortosMockService`, `TransportadorasMockService` e dos métodos "Mock:" do formulário de embarque.
3. THE Frontend_EIP SHALL remover o fallback para mock de `LogisticsHttpService` (`updateEmbarque`, `deleteEmbarque`, `getRotas`, `getAIRouteSuggestion`, `getTimelineTracking`, `generateDocuments`, `getDashboard`, `getPortos`).
4. THE Frontend_EIP SHALL fornecer o serviço HTTP real de logística em produção sem depender da flag `environment.realApis.logistics`.
5. WHEN uma chamada ao Backend_EIP falha, THE Frontend_EIP SHALL exibir a mensagem de erro em pt-BR com o `correlationId` do envelope padrão e manter a tela sem dados fictícios.
6. WHEN o Backend_EIP responde lista vazia, THE Frontend_EIP SHALL exibir o estado vazio da tela.
7. THE Frontend_EIP SHALL remover de Tela_Embarques os blocos "Dashboard Metrics - Mock Data" e "Real-time Alerts - Mock Data" e substituí-los por dados do Servico_Embarques.
8. WHEN a verificação de qualidade do Frontend_EIP é executada, THE Frontend_EIP SHALL falhar a verificação se encontrar `Math.random`, `console.log("Mock` ou importação de `*MockService` nos arquivos de Tela_Embarques, Tela_Portos e Tela_Transportadoras.

### Requirement 2: Contrato de DTOs e migrations

**User Story:** Como desenvolvedor, quero um contrato único entre backend e frontend, para que os campos tenham o mesmo nome nos dois lados.

#### Acceptance Criteria

1. THE Backend_EIP SHALL publicar um Contrato_DTO por tela em `docs/embarques-contract.md`, `docs/portos-contract.md` e `docs/transportadoras-contract.md`, no padrão de `docs/bill-of-lading-contract.md`.
2. THE Contrato_DTO SHALL listar cada endpoint com caminho, método, ação de RBAC, parâmetros, DTO de entrada e DTO de saída.
3. THE Backend_EIP SHALL nomear cada campo de DTO exatamente como o campo correspondente do Tipo_TS, incluindo caixa e grafia.
4. THE Frontend_EIP SHALL declarar um Tipo_TS para cada DTO do Contrato_DTO com os mesmos nomes de campo.
5. THE Backend_EIP SHALL criar o esquema novo por migrations Flyway numeradas a partir de V49, sem editar migrations já aplicadas (V1 a V48).
6. THE Backend_EIP SHALL criar cada tabela nova com `organization_id`, RLS `ENABLE` e `FORCE` e a política de isolamento no padrão de V9 e V48.
7. THE Backend_EIP SHALL conceder às tabelas novas os mesmos grants do papel `eip_app` usados em V47 e V48.
8. FOR ALL DTOs do Contrato_DTO, serializar para JSON e desserializar SHALL produzir um objeto equivalente (propriedade de ida e volta).
9. WHEN um endpoint recebe um corpo com campo obrigatório ausente ou inválido, THE Backend_EIP SHALL responder HTTP 422 com o envelope `{code,message,correlationId,errors}` e a lista de campos inválidos.
10. WHEN dois usuários editam o mesmo registro e o `version` enviado difere do persistido, THE Backend_EIP SHALL responder HTTP 409.

### Requirement 3: Embarques, lista, resumo e filtros

**User Story:** Como analista de logística, quero listar embarques com resumo e filtros, para localizar rapidamente o que preciso acompanhar.

#### Acceptance Criteria

1. WHEN o usuário abre Tela_Embarques, THE Servico_Embarques SHALL devolver a lista de embarques do Tenant com número do embarque, exportador, importador, commodity, quantidade e unidade, navio, quantidade de containers, booking, porto de origem e de destino (nome e código), ETD, ETA, status do embarque, status do tracking, score de risco de atraso e data da última atualização.
2. THE Servico_Embarques SHALL aceitar os filtros status do embarque, status do tracking, exportador, commodity, porto de origem, porto de destino, data início e data fim, combinados com E lógico.
3. WHEN os filtros data início e data fim são informados, THE Servico_Embarques SHALL devolver os embarques cujo ETD está dentro do intervalo, com os dois limites incluídos.
4. IF a data início é posterior à data fim, THEN THE Servico_Embarques SHALL responder HTTP 422 com a mensagem "Data início deve ser menor ou igual à data fim".
5. THE Servico_Embarques SHALL devolver o resumo da lista com total de embarques, quantidade por status do embarque, quantidade por status do tracking, quantidade de Embarque_Ativo e soma de quantidade por unidade, calculados sobre o conjunto filtrado.
6. FOR ALL conjuntos de filtros, a soma das quantidades por status do embarque no resumo SHALL ser igual ao total de embarques do resumo (invariante).
7. THE Servico_Embarques SHALL paginar a lista com tamanho de página padrão de 20 e máximo de 100, ordenada por data da última atualização decrescente.
8. THE Tela_Embarques SHALL exibir os filtros de exportador, commodity, porto de origem e porto de destino como Combo_Referencia.
9. THE Tela_Embarques SHALL exibir os filtros de data início e data fim como Campo_Data.
10. WHEN o usuário limpa os filtros, THE Tela_Embarques SHALL recarregar a lista sem filtros.
11. IF o usuário não tem a permissão `logistica/embarque` `view`, THEN THE Backend_EIP SHALL responder HTTP 403.

### Requirement 4: Embarques, exportar e atualizar

**User Story:** Como analista de logística, quero exportar a lista e atualizar os dados, para compartilhar o relatório e ver o estado atual.

#### Acceptance Criteria

1. WHEN o usuário aciona "Exportar", THE Servico_Embarques SHALL gerar CSV e PDF da lista com os filtros em vigor, no padrão de `relatorio.csv` e `relatorio.pdf` do Modulo_Customs.
2. THE Servico_Embarques SHALL gerar o CSV com separador `;`, BOM UTF-8, números no formato pt-BR e escape dos prefixos `=`, `+`, `-` e `@`.
3. THE Servico_Embarques SHALL gerar o PDF com o nome do Tenant, a data e hora da geração e os filtros aplicados.
4. WHEN o usuário aciona "Atualizar", THE Tela_Embarques SHALL recarregar a lista, o resumo e os alertas do Servico_Embarques com os filtros em vigor.
5. WHILE a lista está carregando, THE Tela_Embarques SHALL exibir o indicador de carregamento e desabilitar "Exportar" e "Atualizar".
6. THE Servico_Embarques SHALL gerar os alertas da lista pelo Motor_Indicadores, a partir de ETA vencida sem ATA, dias de atraso maiores que zero, DU-E ou documentos pendentes e certificado vencido.

### Requirement 5: Novo Embarque, abas Geral e Transporte

**User Story:** Como analista de logística, quero cadastrar o embarque com os dados gerais e de transporte, para registrar a operação.

#### Acceptance Criteria

1. THE Tela_Embarques SHALL organizar o formulário "Novo Embarque" nas abas Geral, Transporte, Containers, Portos & Rota, Datas & Tracking, Documentação, IA & Automação, Financeiro e Auditoria, com os campos de cada aba em grade responsiva de 3 colunas em tela larga, 2 em tela média e 1 em tela estreita.
2. THE Tela_Embarques SHALL apresentar na aba Geral os campos número do embarque, ID do contrato, exportador, importador, commodity, quantidade, unidade e incoterm.
3. THE Tela_Embarques SHALL apresentar o ID do contrato, o exportador, o importador, a commodity, a unidade e o incoterm como Combo_Referencia alimentado pelos cadastros reais do EIP.
4. THE Tela_Embarques SHALL apresentar na aba Transporte os campos modal, navio, IMO, companhia de navegação, booking, bill of lading e tipo de frete.
5. THE Tela_Embarques SHALL apresentar modal, navio, companhia de navegação e bill of lading como Combo_Referencia, e tipo de frete como seleção com os valores FCL, LCL e Bulk.
6. WHEN o usuário seleciona um navio, THE Tela_Embarques SHALL preencher o IMO com o IMO do cadastro de navios e manter o campo somente leitura.
7. WHEN o usuário seleciona um bill of lading existente, THE Servico_Embarques SHALL vincular o embarque ao registro de `bill_of_lading` por `embarque_id`.
8. THE Servico_Embarques SHALL aceitar número do embarque livre, único por Tenant, e gerar `EMB-AAAA-NNNNN` quando o campo vem vazio.
9. IF o número do embarque já existe no Tenant, THEN THE Servico_Embarques SHALL responder HTTP 409 com a mensagem "Número de embarque já cadastrado".
10. IF a quantidade é menor ou igual a zero, THEN THE Servico_Embarques SHALL responder HTTP 422 indicando o campo `quantity`.
11. WHEN o usuário salva o embarque com sucesso, THE Tela_Embarques SHALL exibir a confirmação e abrir o detalhe do embarque criado.

### Requirement 6: Containers

**User Story:** Como analista de logística, quero adicionar e remover containers do embarque, para registrar pesos e lacres.

#### Acceptance Criteria

1. THE Tela_Embarques SHALL permitir adicionar e remover containers na aba Containers.
2. THE Tela_Embarques SHALL apresentar para cada container os campos número do container, tipo, lacre, peso tara, peso bruto, peso líquido e data de stuffing.
3. THE Tela_Embarques SHALL apresentar o tipo de container como Combo_Referencia e a data de stuffing como Campo_Data.
4. IF o número do container não segue ISO 6346 (4 letras, 7 dígitos e dígito verificador válido), THEN THE Servico_Embarques SHALL responder HTTP 422 indicando o container.
5. IF o mesmo número de container aparece duas vezes no embarque, THEN THE Servico_Embarques SHALL responder HTTP 422 indicando o número repetido.
6. IF o peso bruto é diferente da soma do peso tara com o peso líquido, THEN THE Servico_Embarques SHALL responder HTTP 422 indicando o container.
7. THE Servico_Embarques SHALL persistir os containers na tabela `container` de V9, estendida por migration com lacre, pesos e data de stuffing.
8. THE Servico_Embarques SHALL devolver `containerCount` igual ao número de containers persistidos do embarque.
9. FOR ALL embarques, adicionar um container e depois removê-lo SHALL restaurar a lista de containers e o `containerCount` anteriores (propriedade de ida e volta).

### Requirement 7: Portos & Rota e Datas & Tracking

**User Story:** Como analista de logística, quero registrar portos, rota, datas e tracking, para acompanhar o prazo do embarque.

#### Acceptance Criteria

1. THE Tela_Embarques SHALL apresentar na aba Portos & Rota os campos porto de origem, porto de destino, porto de transbordo e descrição da rota, com os três portos como Combo_Referencia.
2. THE Tela_Embarques SHALL alimentar os Combo_Referencia de porto com os portos do Servico_Referencias e com os portos do Tenant, sem texto livre.
3. THE Tela_Embarques SHALL apresentar na aba Datas & Tracking os campos ETD, ETA, ATA, dias de atraso, URL de tracking, status do embarque e status do tracking.
4. THE Tela_Embarques SHALL apresentar ETD, ETA e ATA como Campo_Data.
5. IF o ETA é anterior ao ETD, THEN THE Servico_Embarques SHALL responder HTTP 422 indicando o campo `eta`.
6. IF o ATA é anterior ao ETD, THEN THE Servico_Embarques SHALL responder HTTP 422 indicando o campo `ata`.
7. THE Motor_Indicadores SHALL calcular os dias de atraso como a diferença em dias entre ATA e ETA quando o ATA existe, ou entre a data atual e o ETA quando o ATA não existe e o ETA já passou, e zero nos demais casos.
8. THE Motor_Indicadores SHALL derivar o status do tracking como `On Time` quando os dias de atraso são zero, `Risk` quando o score de risco de atraso é maior ou igual ao limite definido no Contrato_DTO e os dias de atraso são zero, e `Delayed` quando os dias de atraso são maiores que zero.
9. THE Servico_Embarques SHALL tornar os dias de atraso e o status do tracking somente leitura na Tela_Embarques.
10. IF a URL de tracking não é uma URL `https` válida, THEN THE Servico_Embarques SHALL responder HTTP 422 indicando o campo `trackingUrl`.
11. THE Servico_Embarques SHALL aplicar as transições de status do embarque `PLANEJADO` para `EM_TRANSITO`, `EM_TRANSITO` para `ENTREGUE` e `PLANEJADO` ou `EM_TRANSITO` para `CANCELADO`, e responder HTTP 422 em qualquer outra transição.
12. THE Servico_Embarques SHALL expor um único vocabulário de status do embarque, definido no Contrato_DTO, usado de forma idêntica em DTO, Tipo_TS, filtros e rótulos.

### Requirement 8: Documentação aduaneira e "Gerar Documentos"

**User Story:** Como analista de documentos, quero ver e gerar a documentação do embarque, para que DU-E, RE, invoice, packing list, BL e certificados reflitam os registros reais.

#### Acceptance Criteria

1. THE Tela_Embarques SHALL apresentar na aba Documentação os campos número da DU-E, RUC, invoice, packing list, certificado fitossanitário, status Vigiagro e liberação MAPA.
2. THE Tela_Embarques SHALL apresentar DU-E, RE, invoice, packing list, bill of lading e certificado fitossanitário como Combo_Referencia alimentado pelos registros reais do Modulo_Customs.
3. WHEN o usuário vincula um documento ao embarque, THE Servico_Embarques SHALL gravar o vínculo por `embarque_id` ou `export_id`, conforme o documento, sem copiar os dados do documento.
4. THE Servico_Embarques SHALL devolver, para cada documento vinculado, número, status e data de vigência lidos do Modulo_Customs no momento da consulta.
5. WHEN o usuário aciona "Gerar Documentos", THE Servico_Embarques SHALL criar no Modulo_Customs uma invoice, uma packing list, um bill of lading e uma DU-E em rascunho, pré-preenchidos com os dados do embarque, usando os serviços `InvService`, `PackService`, `BlService` e `DueService`.
6. THE Servico_Embarques SHALL devolver na resposta de "Gerar Documentos" o identificador, o número e o status de cada documento criado, e os documentos que não puderam ser criados com o motivo.
7. IF o embarque não tem os dados mínimos exigidos por um documento, THEN THE Servico_Embarques SHALL omitir a criação desse documento e informar os campos faltantes.
8. WHEN "Gerar Documentos" é acionado duas vezes para o mesmo embarque, THE Servico_Embarques SHALL reutilizar os documentos já vinculados e não criar duplicatas (idempotência).
9. THE Servico_Embarques SHALL gerar documentos apenas em status de rascunho e deixar o envio a órgãos reguladores fora desta operação.
10. WHEN o usuário abre o documento vinculado, THE Tela_Embarques SHALL navegar para a tela do Modulo_Customs correspondente (DU-E, RE, invoice, packing list, BL ou certificados).
11. THE Tela_Embarques SHALL permitir anexar arquivo a um documento do embarque pelo fluxo do Requisito 23.

### Requirement 9: IA & Automação do embarque

**User Story:** Como analista de logística, quero sugestões de rota, porto, ETA, risco, economia e transportadora, para decidir com base em dados.

#### Acceptance Criteria

1. THE Tela_Embarques SHALL apresentar na aba IA & Automação os campos sugestão de rota, porto sugerido, ETA predito, score de risco de atraso, economia estimada e melhor transportadora.
2. THE Motor_Indicadores SHALL calcular o score de risco de atraso de 0 a 100 por fórmula documentada no Contrato_DTO, a partir de dias de atraso, folga entre ETA e data atual, status dos documentos obrigatórios e histórico de atraso da transportadora e do porto no Tenant.
3. THE Motor_Indicadores SHALL calcular o ETA predito, a economia estimada e a melhor transportadora a partir de embarques entregues do Tenant na mesma rota, com o tamanho da amostra informado.
4. IF a amostra de embarques entregues na rota é menor que o mínimo definido no Contrato_DTO, THEN THE Servico_Embarques SHALL devolver Sem_Dados para ETA predito, economia estimada e melhor transportadora, com o motivo "Histórico insuficiente".
5. WHEN o usuário aciona "Gerar resumo com IA", THE Servico_IA SHALL receber apenas os indicadores já calculados pelo Motor_Indicadores e devolver um texto de resumo e sugestões.
6. THE Servico_IA SHALL receber instrução para não criar números, datas, normas ou nomes ausentes dos dados de entrada.
7. WHEN o texto devolvido pelo Servico_IA contém número, data ou código que não aparece nos dados de entrada, THE Servico_Embarques SHALL descartar o trecho e registrar a ocorrência.
8. THE Servico_Embarques SHALL devolver os alertas e o score do embarque independentemente da disponibilidade do Servico_IA.
9. IF o Servico_IA está indisponível ou a franquia de IA do Tenant está esgotada, THEN THE Tela_Embarques SHALL exibir a mensagem correspondente e manter score, alertas e indicadores calculados.
10. THE Servico_Embarques SHALL cachear o resumo de IA por hash dos dados de entrada, no padrão dos `*_ai_insight` do Modulo_Customs, e devolver o campo `cached`.

### Requirement 10: Financeiro do embarque

**User Story:** Como analista financeiro, quero registrar custos de frete, seguro e taxas, para ver o custo logístico total.

#### Acceptance Criteria

1. THE Tela_Embarques SHALL apresentar na aba Financeiro os campos custo de frete, seguro, taxas portuárias, moeda e custo logístico total.
2. THE Tela_Embarques SHALL apresentar a moeda como Combo_Referencia alimentado pelo Servico_Referencias.
3. THE Servico_Embarques SHALL calcular o custo logístico total como a soma de custo de frete, seguro e taxas portuárias, e tornar o campo somente leitura.
4. IF um valor de custo é negativo, THEN THE Servico_Embarques SHALL responder HTTP 422 indicando o campo.
5. WHERE a moeda do embarque é diferente de BRL, THE Servico_Embarques SHALL devolver o custo logístico total convertido para BRL pela cotação PTAX do Gateway_Regulatorio, com a data da cotação e a data solicitada.
6. IF a cotação PTAX não está disponível, THEN THE Servico_Embarques SHALL devolver Sem_Dados para o valor em BRL e manter o valor na moeda original.
7. THE Tela_Embarques SHALL exibir valores monetários com símbolo da moeda e formato pt-BR.

### Requirement 11: Auditoria do embarque

**User Story:** Como auditor, quero o histórico real de alterações do embarque, para rastrear quem mudou o quê.

#### Acceptance Criteria

1. THE Tela_Embarques SHALL apresentar na aba Auditoria a data de criação, o usuário criador, a data da última atualização, o usuário da última atualização e o histórico de alterações.
2. THE Servico_Embarques SHALL registrar no Historico_Alteracoes cada criação, edição, transição de status, vínculo de documento, geração de documentos e anexo de arquivo, com usuário autenticado, data e hora, ação e campos alterados com valor anterior e novo.
3. THE Servico_Embarques SHALL gravar o usuário a partir da identidade autenticada, nunca a partir do corpo da requisição.
4. THE Servico_Embarques SHALL manter o Historico_Alteracoes append-only, sem operação de edição ou exclusão.
5. WHEN o embarque não tem alterações registradas, THE Tela_Embarques SHALL exibir o estado vazio na aba Auditoria.
6. WHEN o usuário aciona "Exportar" na aba Auditoria, THE Servico_Embarques SHALL gerar CSV do histórico no padrão do Requisito 4.2.
7. THE Tela_Embarques SHALL remover da aba Auditoria os usuários e registros fictícios (João Silva, Maria Santos) e os métodos "Mock:" de auditoria.
8. THE Servico_Embarques SHALL publicar cada alteração também no módulo `compliance` como `AuditEvent`, para que a auditoria geral do EIP reflita o mesmo evento.
9. THE Servico_Embarques SHALL paginar o histórico com "Carregar mais", tamanho de página padrão de 50.

### Requirement 12: Portos & Terminais, KPIs e lista

**User Story:** Como gestor de logística, quero KPIs e lista de portos com filtros, para avaliar a malha portuária.

#### Acceptance Criteria

1. THE Servico_Portos SHALL devolver os KPIs total de portos, portos operacionais, portos congestionados, score logístico médio e embarques ativos.
2. THE Servico_Portos SHALL calcular embarques ativos como a contagem de Embarque_Ativo do Tenant cujo porto de origem, de destino ou de transbordo é o porto.
3. FOR ALL conjuntos de dados, o valor de embarques ativos do KPI de Tela_Portos SHALL ser igual ao valor de Embarque_Ativo exibido no resumo de Tela_Embarques (consistência entre telas).
4. THE Motor_Indicadores SHALL calcular o score logístico de cada porto de 0 a 100 por fórmula documentada no Contrato_DTO, a partir de dados reais do Tenant (tempo médio de espera, ocupação, taxa de atraso dos embarques e completude do cadastro), e SHALL devolver Sem_Dados quando não há embarques históricos no porto.
5. THE Motor_Indicadores SHALL derivar o nível de congestionamento (`LOW`, `MEDIUM`, `HIGH`, `CRITICAL`) da ocupação, definida como embarques ativos do porto sobre a capacidade informada no cadastro, com os limites definidos no Contrato_DTO.
6. IF o porto não tem capacidade informada, THEN THE Servico_Portos SHALL devolver Sem_Dados para ocupação e congestionamento.
7. THE Servico_Portos SHALL aceitar os filtros busca por nome ou código, país, tipo, status operacional e nível de congestionamento, combinados com E lógico.
8. THE Tela_Portos SHALL apresentar o filtro de país como Combo_Referencia alimentado pelo Servico_Referencias.
9. THE Servico_Portos SHALL devolver na lista nome, UN/LOCODE, país, cidade, tipo, operador, capacidade anual, status operacional, score logístico, nível de congestionamento e data da última atualização.
10. WHEN o usuário limpa os filtros, THE Tela_Portos SHALL recarregar KPIs e lista sem filtros.

### Requirement 13: Portos & Terminais, detalhe

**User Story:** Como gestor de logística, quero o detalhe do porto em abas, para analisar infraestrutura, indicadores, rotas, embarques e insights.

#### Acceptance Criteria

1. THE Tela_Portos SHALL apresentar o detalhe do porto nas abas Dados Gerais, Infraestrutura, Indicadores Operacionais, Rotas Logísticas, Embarques e IA & Insights.
2. THE Tela_Portos SHALL apresentar na aba Dados Gerais nome, UN/LOCODE, país, cidade, latitude, longitude, tipo, operador, capacidade anual, status operacional e horário de funcionamento.
3. THE Tela_Portos SHALL apresentar na aba Infraestrutura quantidade de berços, calado máximo, capacidade de armazenagem, quantidade de silos e armazéns, capacidade do pátio de containers, equipamentos, capacidade diária de movimentação, modais atendidos e serviços aduaneiros, lidos do cadastro do porto.
4. THE Servico_Portos SHALL devolver na aba Indicadores Operacionais tempo médio de espera, tempo médio de atracação, tempo médio de liberação, ocupação atual e movimentação diária, calculados do histórico de embarques do Tenant, com Sem_Dados nos indicadores sem histórico.
5. THE Servico_Portos SHALL devolver na aba Rotas Logísticas as rotas derivadas dos embarques do Tenant que passam pelo porto, com origem, destino, quantidade de embarques, tempo médio e custo médio, sem distância ou emissões estimadas sem fonte documentada.
6. THE Servico_Portos SHALL devolver na aba Embarques os Embarque_Ativo e os últimos embarques entregues do porto, com booking, número do embarque, container, navio, ETA, ETD e status, lidos do Servico_Embarques.
7. WHEN o usuário abre um embarque na aba Embarques, THE Tela_Portos SHALL navegar para o detalhe do embarque em Tela_Embarques.
8. THE Servico_Portos SHALL devolver na aba IA & Insights o score logístico, alertas determinísticos, ranking de portos por score e resumo executivo gerado pelo Servico_IA a partir dos indicadores, aplicando as regras do Requisito 24.
9. THE Servico_Portos SHALL devolver os mesmos valores de status dos documentos vinculados (DU-E, invoice, packing list, BL, certificados) que Tela_Embarques exibe para os mesmos embarques.

### Requirement 14: Novo Porto e Exportar PDF

**User Story:** Como gestor de logística, quero cadastrar portos e exportar o PDF, para completar o cadastro e compartilhar a visão.

#### Acceptance Criteria

1. WHEN o usuário aciona "Novo Porto", THE Tela_Portos SHALL abrir o formulário com os campos porto de referência, país, cidade, latitude, longitude, tipo, operador, capacidade anual, status operacional, horário de funcionamento e os dados de infraestrutura do Requisito 13.3.
2. THE Tela_Portos SHALL apresentar o porto de referência, o país e a cidade como Combo_Referencia alimentado pelo Servico_Referencias.
3. WHEN o usuário seleciona um porto de referência, THE Tela_Portos SHALL preencher nome, UN/LOCODE e país com os dados de `porto_referencia` e manter os três campos somente leitura.
4. IF o UN/LOCODE já está cadastrado no Tenant, THEN THE Servico_Portos SHALL responder HTTP 409 com a mensagem "Porto já cadastrado".
5. IF latitude está fora de -90 a 90 ou longitude está fora de -180 a 180, THEN THE Servico_Portos SHALL responder HTTP 422 indicando o campo.
6. THE Servico_Portos SHALL persistir o cadastro de infraestrutura na tabela `porto` de V9 estendida por migration, ou em tabela nova ligada a ela, sem duplicar `porto_referencia`.
7. WHEN o usuário aciona "Exportar PDF", THE Servico_Portos SHALL gerar o PDF da lista com os filtros em vigor, KPIs, nome do Tenant, data e hora da geração.
8. THE Servico_Portos SHALL registrar cada criação e edição de porto no Historico_Alteracoes e no `AuditEvent`.
9. THE Servico_Portos SHALL exigir a permissão `logistica/portos` `create` ou `edit` para criar ou alterar portos, e `view` para consultar.

### Requirement 15: Simulação de Exportação com IA (portos)

**User Story:** Como gestor de exportação, quero simular uma exportação, para comparar portos e rotas com base em dados reais.

#### Acceptance Criteria

1. THE Tela_Portos SHALL apresentar na "Simulação de Exportação com IA" os campos produto, quantidade, origem, destino, incoterm e data prevista.
2. THE Tela_Portos SHALL apresentar produto, origem, destino e incoterm como Combo_Referencia (produto do cadastro de produtos, origem e destino do Servico_Referencias, incoterm do Servico_Referencias) e a data prevista como Campo_Data.
3. IF a data prevista é anterior à data atual, THEN THE Servico_Portos SHALL responder HTTP 422 indicando o campo.
4. THE Motor_Indicadores SHALL montar as alternativas de porto e rota, com custo, tempo e risco, a partir dos embarques entregues do Tenant na mesma origem e destino, informando o tamanho da amostra.
5. THE Motor_Indicadores SHALL ordenar as alternativas por critério determinístico documentado no Contrato_DTO e indicar o melhor porto e a melhor rota.
6. IF não há embarques entregues do Tenant na rota, THEN THE Servico_Portos SHALL responder com Sem_Dados e a mensagem "Histórico insuficiente para simular esta rota", sem valores estimados.
7. WHEN o usuário envia a simulação, THE Servico_IA SHALL gerar apenas a explicação textual das alternativas já calculadas, conforme o Requisito 24.
8. THE Servico_Portos SHALL medir cada simulação na franquia de IA do Tenant.
9. THE Tela_Portos SHALL exibir o resultado com o melhor porto, a melhor rota, custo, tempo, ETA, nível de risco, alternativas e tamanho da amostra.
10. THE Servico_Portos SHALL remover da resposta o porto fixo "Porto de Santos (BRSSZ)" e qualquer valor constante.

### Requirement 16: Transportadoras, KPIs e lista

**User Story:** Como gestor de logística, quero KPIs e lista de transportadoras com filtros, para avaliar o desempenho.

#### Acceptance Criteria

1. THE Servico_Transportadoras SHALL devolver os KPIs total de transportadoras, ativas, score médio, SLA médio e custo médio por tonelada.
2. THE Motor_Indicadores SHALL calcular SLA, pontualidade e total de entregas de cada transportadora a partir dos embarques entregues do Tenant ligados a ela (entrega no prazo quando ATA é menor ou igual ao ETA).
3. THE Motor_Indicadores SHALL calcular o custo por tonelada como custo de frete dos embarques entregues dividido pela quantidade transportada em toneladas, convertendo a unidade pelo cadastro de unidades.
4. THE Motor_Indicadores SHALL calcular o score de cada transportadora de 0 a 100 por fórmula documentada no Contrato_DTO, e devolver Sem_Dados quando a transportadora não tem embarques entregues.
5. WHERE uma transportadora não tem embarques entregues, THE Servico_Transportadoras SHALL excluir essa transportadora do cálculo das médias dos KPIs.
6. FOR ALL conjuntos de dados, a quantidade de embarques entregues por transportadora usada no KPI SHALL ser igual à quantidade de embarques entregues que Tela_Embarques exibe para a mesma transportadora (consistência entre telas).
7. THE Servico_Transportadoras SHALL aceitar os filtros busca por razão social, nome fantasia ou CNPJ, modal principal, status, estado, score mínimo e custo máximo por tonelada, combinados com E lógico.
8. THE Tela_Transportadoras SHALL apresentar os filtros de modal e estado como Combo_Referencia alimentado pelo Servico_Referencias.
9. THE Servico_Transportadoras SHALL devolver na lista razão social, nome fantasia, CNPJ, modal principal, país, estado, cidade, status, score, SLA, custo por tonelada e total de entregas.
10. THE Servico_Transportadoras SHALL reaproveitar a tabela `transportadora` de V9 e o endpoint de leitura `/bff/logistica/transportadoras`, estendidos por migration, sem duplicar o cadastro.

### Requirement 17: Transportadoras, detalhe, Nova Transportadora e Exportar PDF

**User Story:** Como gestor de logística, quero ver o detalhe, cadastrar transportadoras e exportar o PDF, para manter o cadastro completo.

#### Acceptance Criteria

1. THE Tela_Transportadoras SHALL apresentar o detalhe da transportadora com dados cadastrais, serviços e cobertura, indicadores de desempenho, embarques ligados e IA & Insights.
2. THE Servico_Transportadoras SHALL devolver os indicadores de desempenho (pontualidade, SLA, tempo médio de entrega, custo por tonelada) calculados do histórico do Tenant, com Sem_Dados nos indicadores sem histórico.
3. THE Servico_Transportadoras SHALL remover do detalhe os indicadores sem fonte real (taxa de avaria, taxa de incidente, taxa de devolução, NPS, tempo médio de resposta, posição GPS e velocidade), a menos que exista fonte real definida no Contrato_DTO.
4. WHEN o usuário aciona "Nova Transportadora", THE Tela_Transportadoras SHALL abrir o formulário com os campos razão social, nome fantasia, CNPJ, modal principal, país, estado, cidade, endereço, contato, telefone, e-mail e website.
5. THE Tela_Transportadoras SHALL apresentar modal principal, país, estado e cidade como Combo_Referencia, com estado e cidade filtrados pelo país e pelo estado selecionados.
6. THE Tela_Transportadoras SHALL apresentar o CNPJ e o telefone como Campo_Mascarado e validar o e-mail e o website.
7. IF o CNPJ informado já existe no Tenant, THEN THE Servico_Transportadoras SHALL responder HTTP 409 com a mensagem "CNPJ já cadastrado".
8. WHEN o usuário aciona "Exportar PDF", THE Servico_Transportadoras SHALL gerar o PDF da lista com os filtros em vigor, KPIs, nome do Tenant, data e hora da geração.
9. THE Servico_Transportadoras SHALL registrar cada criação e edição no Historico_Alteracoes e no `AuditEvent`.
10. THE Servico_Transportadoras SHALL exigir a permissão `logistica/transportadoras` `create` ou `edit` para criar ou alterar, e `view` para consultar.
11. WHERE o formulário de embarque, de bill of lading ou de qualquer outra tela do EIP seleciona uma transportadora, THE Frontend_EIP SHALL ler o cadastro criado nesta tela.

### Requirement 18: Simulação de Transporte com IA

**User Story:** Como gestor de logística, quero simular um transporte, para comparar transportadoras com base em dados reais.

#### Acceptance Criteria

1. THE Tela_Transportadoras SHALL apresentar na "Simulação de Transporte com IA" os campos origem, destino, produto, quantidade, modal, incoterm e data desejada.
2. THE Tela_Transportadoras SHALL apresentar origem, destino, produto, modal e incoterm como Combo_Referencia e a data desejada como Campo_Data.
3. THE Motor_Indicadores SHALL montar o ranking de transportadoras, com custo, SLA e disponibilidade, a partir do cadastro e dos embarques entregues do Tenant na mesma rota e modal.
4. IF nenhuma transportadora ativa tem histórico na rota e no modal, THEN THE Servico_Transportadoras SHALL responder com Sem_Dados e a mensagem "Histórico insuficiente para simular este transporte".
5. THE Servico_Transportadoras SHALL remover o resultado "Transportadora Mock" e qualquer valor constante da simulação (`ai-mock.service.ts` e `TransportadorasMockService.simulateTransport`).
6. THE Servico_IA SHALL gerar apenas a explicação textual do ranking calculado, conforme o Requisito 24.
7. THE Servico_Transportadoras SHALL medir cada simulação na franquia de IA do Tenant.
8. IF a franquia de IA do Tenant está esgotada, THEN THE Servico_Transportadoras SHALL devolver o ranking determinístico sem o texto de IA e informar o motivo.

### Requirement 19: Combos de dados já existentes em outras telas

**User Story:** Como usuário, quero escolher os dados de cadastro em listas com busca, para evitar erros de digitação e divergência entre telas.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL apresentar como Combo_Referencia, nas três telas, todo campo que representa país, porto, cliente, exportador, importador, transportadora, navio, commodity ou produto, contrato, incoterm, moeda ou unidade.
2. THE Frontend_EIP SHALL alimentar cada Combo_Referencia a partir do cadastro real correspondente: países, portos, incoterms, unidades, moedas e modais pelo Servico_Referencias; clientes, exportadores e importadores pelo cadastro de clientes; produtos e commodities pelo cadastro de produtos; navios e transportadoras pelo `LogisticsRegistrosHttpService`; contratos pelo cadastro de contratos ou de exportações definido no Contrato_DTO.
3. WHEN o usuário digita em um Combo_Referencia, THE Frontend_EIP SHALL filtrar as opções por nome ou código, sem diferenciar maiúsculas e minúsculas nem acentos.
4. IF o texto digitado não corresponde a nenhuma opção ao sair do campo, THEN THE Frontend_EIP SHALL limpar o campo e exibir "Selecione um item da lista".
5. THE Backend_EIP SHALL validar cada identificador de cadastro recebido contra o Tenant e responder HTTP 422 quando o identificador não existe.
6. THE Backend_EIP SHALL devolver nos DTOs de leitura o identificador e o nome de cada cadastro referenciado, para que a tela exiba o nome sem consulta adicional.
7. WHERE o cadastro de origem não tem endpoint de leitura, THE Backend_EIP SHALL expor um endpoint de leitura de combo com `value`, `nome` e `codigo`, no formato de `RefOption`.
8. THE Frontend_EIP SHALL carregar cada lista de combo uma vez por sessão de tela e reaproveitar a lista nas abas.

### Requirement 20: Máscaras e validadores

**User Story:** Como usuário, quero máscara e validação nos campos de documento e contato, para registrar apenas valores válidos.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL aplicar `InputMaskDirective` e o validador de `br-document.validators.ts` a todo campo de CPF, CNPJ e telefone das três telas.
2. WHEN o usuário digita um CNPJ, THE Campo_Mascarado SHALL formatar o valor como `00.000.000/0000-00`.
3. WHEN o usuário digita um telefone, THE Campo_Mascarado SHALL formatar o valor como `(00) 0000-0000` ou `(00) 00000-0000`.
4. IF o CNPJ não tem 14 dígitos, repete um único dígito ou falha nos dígitos verificadores, THEN THE Frontend_EIP SHALL marcar o campo como inválido e exibir "CNPJ inválido".
5. IF o telefone não tem 10 ou 11 dígitos, THEN THE Frontend_EIP SHALL marcar o campo como inválido e exibir "Telefone inválido".
6. THE Backend_EIP SHALL repetir a validação de CPF, CNPJ e telefone e responder HTTP 422 quando o valor é inválido, mesmo que o Frontend_EIP já o tenha validado.
7. THE Backend_EIP SHALL persistir CPF, CNPJ e telefone apenas com dígitos e devolver o valor sem máscara.
8. FOR ALL strings de dígitos válidas, aplicar a máscara e depois remover a máscara SHALL produzir a string de dígitos original (propriedade de ida e volta).
9. FOR ALL strings de dígitos, aplicar a máscara duas vezes SHALL produzir o mesmo resultado que aplicar uma vez (idempotência).

### Requirement 21: Campos de data

**User Story:** Como usuário, quero escolher a data no calendário ou digitá-la, para preencher datas com rapidez.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL apresentar todo campo de data das três telas como Campo_Data, incluindo os filtros de data início e data fim, ETD, ETA, ATA, data de stuffing, data prevista e data desejada.
2. WHEN o usuário clica no Campo_Data ou no ícone de calendário, THE Campo_Data SHALL abrir o calendário.
3. WHEN o usuário digita no Campo_Data, THE Campo_Data SHALL aceitar o formato `dd/MM/aaaa` e atualizar o valor do formulário.
4. IF o texto digitado não é uma data de calendário válida (por exemplo 31/02/2025), THEN THE Campo_Data SHALL marcar o campo como inválido e exibir "Data inválida".
5. THE Frontend_EIP SHALL enviar datas ao Backend_EIP no formato ISO `aaaa-MM-dd` e exibi-las no formato `dd/MM/aaaa`, sem deslocamento de fuso horário.
6. FOR ALL datas válidas, formatar para `dd/MM/aaaa` e interpretar o texto SHALL produzir a data original (propriedade de ida e volta).
7. THE Frontend_EIP SHALL usar o locale `pt-BR` no calendário, com semana iniciando no domingo.

### Requirement 22: Integrações regulatórias (somente leitura)

**User Story:** Como analista de documentos, quero ver o status oficial de DU-E, LPCO e câmbio, para conferir o embarque sem digitar dados de órgãos.

#### Acceptance Criteria

1. THE Backend_EIP SHALL acessar Siscomex, MAPA e BACEN somente por operações de leitura (HTTP GET) no Gateway_Regulatorio.
2. THE Backend_EIP SHALL deixar sem escrita, envio ou registro em órgão regulador toda operação das três telas.
3. WHEN o usuário abre a aba Documentação com número de DU-E informado, THE Servico_Embarques SHALL consultar a DU-E por `DueLookupApi` e devolver o status oficial, a data da consulta e o ambiente.
4. WHEN a DU-E consultada tem LPCO vinculado, THE Servico_Embarques SHALL consultar o LPCO pelo Gateway_Regulatorio e devolver o status que alimenta liberação MAPA e status Vigiagro.
5. THE Servico_Embarques SHALL devolver o status Vigiagro e a liberação MAPA como lidos do órgão, com data e hora da consulta, e tornar esses campos somente leitura na Tela_Embarques.
6. IF a credencial do Siscomex não está configurada, THEN THE Servico_Embarques SHALL devolver o estado "Não configurado" e manter o último status registrado com a sua data.
7. IF o órgão está indisponível ou recusa a consulta, THEN THE Servico_Embarques SHALL devolver o código de erro estável do Gateway_Regulatorio e preservar o último status registrado.
8. THE Servico_Embarques SHALL aplicar limite de uma consulta por DU-E a cada 5 minutos por Tenant, reaproveitando o último resultado dentro do intervalo.
9. THE Tela_Embarques SHALL exibir o rótulo "Fonte: Siscomex" ou "Fonte: MAPA" com a data da consulta ao lado de cada status oficial.
10. THE Backend_EIP SHALL remover do formulário de embarque as ações "Registrar no Siscomex" e "Sincronizar com Siscomex" e substituí-las por "Consultar status oficial".
11. THE Backend_EIP SHALL manter segredos, tokens e JWT fora de respostas, logs e mensagens de erro.
12. THE Backend_EIP SHALL deixar sem integração, nesta entrega, o rastreamento de navios (AIS) e a fonte externa de congestionamento portuário, e a Tela_Embarques e a Tela_Portos SHALL exibir Sem_Dados nos indicadores que dependeriam delas.

### Requirement 23: Arquivos e OCR na GCP

**User Story:** Como analista de documentos, quero anexar arquivos ao embarque e extrair os dados por OCR, para reduzir digitação.

#### Acceptance Criteria

1. WHEN o usuário anexa um arquivo a um documento do embarque, THE Servico_Armazenamento SHALL gravar o arquivo no bucket GCS do Tenant com a chave canônica de `buildKey`.
2. THE Servico_Embarques SHALL aceitar arquivos PDF, PNG e JPEG de até 15 MB.
3. IF o arquivo excede 15 MB ou tem tipo diferente de PDF, PNG e JPEG, THEN THE Servico_Embarques SHALL responder HTTP 422 com a causa.
4. WHEN o arquivo é gravado, THE Servico_OCR SHALL extrair os campos do documento pelo `docKind` correspondente (`BILL_OF_LADING`, `COMMERCIAL_INVOICE`, packing list, certificado, DU-E) e devolver sugestões `{campo, valorAtual, valorSugerido, confianca}`.
5. THE Servico_Embarques SHALL aplicar uma sugestão do OCR apenas por ação explícita do usuário.
6. WHEN o OCR devolve um nome de navio, porto, exportador ou importador sem correspondência no cadastro, THE Servico_Embarques SHALL registrá-lo como discrepância e não aplicá-lo.
7. WHEN o usuário solicita o download, THE Servico_Armazenamento SHALL devolver uma URL assinada de curta duração.
8. THE Servico_Embarques SHALL registrar o anexo e a aplicação de sugestões no Historico_Alteracoes.
9. IF o Servico_OCR falha ou a franquia de IA está esgotada, THEN THE Servico_Embarques SHALL manter o arquivo gravado e informar que a extração não foi feita.
10. THE Servico_Embarques SHALL medir cada chamada de OCR na franquia de IA do Tenant.

### Requirement 24: Regras de IA e determinismo

**User Story:** Como gestor, quero que a IA apenas sugira e resuma, para confiar nos números e alertas exibidos.

#### Acceptance Criteria

1. THE Motor_Indicadores SHALL calcular todo score, alerta, risco, nível de congestionamento, KPI e ranking sem chamar o Servico_IA.
2. FOR ALL entradas iguais, THE Motor_Indicadores SHALL produzir saídas iguais (determinismo).
3. THE Servico_IA SHALL gerar apenas texto de resumo e sugestões, a partir dos indicadores já calculados.
4. THE Servico_IA SHALL receber instrução para responder "Sem informação" quando o dado necessário não está na entrada, em lugar de estimar.
5. THE Servico_IA SHALL receber instrução para citar normas apenas quando o texto da norma consta da entrada.
6. WHEN o texto devolvido contém número, data ou código ausente da entrada, THE Backend_EIP SHALL descartar o trecho antes de devolvê-lo à tela.
7. THE Backend_EIP SHALL devolver em cada resposta de IA os campos `model`, `generatedAt` e `cached`.
8. THE Tela_Embarques, Tela_Portos e Tela_Transportadoras SHALL exibir os campos de IA com o rótulo "Gerado por IA" e separá-los visualmente dos indicadores calculados.
9. THE Backend_EIP SHALL usar o provedor Vertex AI no profile `cloud` e remover o provedor mock dos caminhos das três telas.
10. THE Backend_EIP SHALL registrar cada chamada ao Servico_IA no ledger de uso de IA, com tarefa, tokens e resultado.

### Requirement 25: Consistência entre telas

**User Story:** Como gestor, quero ver os mesmos números em todas as telas, para confiar na plataforma.

#### Acceptance Criteria

1. THE Backend_EIP SHALL calcular embarques ativos, quantidade por status, ETA, dias de atraso, status do tracking e score de risco em um único componente reutilizado por Servico_Embarques, Servico_Portos, Servico_Transportadoras, dashboard principal e telas do Modulo_Customs.
2. FOR ALL embarques, os campos número, status, ETA, ATA e dias de atraso SHALL ser iguais em Tela_Embarques, no detalhe de porto, no detalhe de transportadora e nos documentos vinculados do Modulo_Customs.
3. WHEN o status de um embarque muda, THE Backend_EIP SHALL refletir a mudança em KPIs de portos, KPIs de transportadoras e dashboard principal na próxima leitura, sem cache com validade maior que 60 segundos.
4. WHEN o status de DU-E, RE, invoice, packing list, BL ou certificado muda no Modulo_Customs, THE Servico_Embarques SHALL devolver o status novo na aba Documentação na próxima leitura.
5. WHEN o cadastro de um porto, navio ou transportadora é alterado, THE Backend_EIP SHALL devolver o nome novo em todos os DTOs que o referenciam, por identificador, sem cópia de texto.
6. THE Backend_EIP SHALL expor o resumo de Embarque_Ativo ao dashboard principal pelo mesmo caminho de cálculo do Requisito 3.5.

### Requirement 26: Segurança, acesso e isolamento

**User Story:** Como administrador, quero acesso por perfil e isolamento por organização, para proteger os dados do Tenant.

#### Acceptance Criteria

1. THE Backend_EIP SHALL proteger cada endpoint novo com `@PreAuthorize("@rbac.can(tela, ação)")` usando as telas `logistica/embarque`, `logistica/portos` e `logistica/transportadoras` e as ações `view`, `create`, `edit` e `delete`.
2. IF o usuário não tem a permissão exigida, THEN THE Backend_EIP SHALL responder HTTP 403.
3. THE Backend_EIP SHALL aplicar RLS por `organization_id` a toda consulta das três telas, incluindo agregações de KPI.
4. IF um identificador pertence a outro Tenant, THEN THE Backend_EIP SHALL responder HTTP 404.
5. THE Backend_EIP SHALL validar toda entrada nos limites da API e usar consultas parametrizadas.
6. THE Backend_EIP SHALL registrar no log de auditoria os acessos de exportação (CSV e PDF) com usuário, Tenant e filtros.
7. THE Frontend_EIP SHALL ocultar ou desabilitar as ações "Novo", "Editar", "Gerar Documentos" e "Excluir" quando o usuário não tem a permissão correspondente.

### Requirement 27: Qualidade e verificação

**User Story:** Como mantenedor, quero testes automatizados, para evitar regressões na entrega por tela.

#### Acceptance Criteria

1. THE Backend_EIP SHALL incluir testes de unidade do Motor_Indicadores para cada fórmula do Contrato_DTO, incluindo os casos de amostra insuficiente e divisão por zero.
2. THE Backend_EIP SHALL incluir testes de propriedade para determinismo, invariante de soma por status, ida e volta de DTO, ida e volta de máscara, idempotência da máscara e ida e volta de data (Requisitos 2.8, 3.6, 20.8, 20.9, 21.6, 24.2).
3. THE Backend_EIP SHALL incluir testes de integração com PostgreSQL real que comprovem o isolamento por RLS entre dois Tenants nas tabelas novas.
4. THE Backend_EIP SHALL incluir testes de arquitetura (ArchUnit) que mantenham as dependências do módulo `logistics` dentro das portas `api` dos outros módulos.
5. THE Frontend_EIP SHALL incluir testes de componente para os formulários das três telas, cobrindo máscara, Campo_Data, Combo_Referencia e estados de erro e vazio.
6. WHEN um requisito de uma tela é entregue, THE Backend_EIP SHALL passar a suíte de testes e o build do Frontend_EIP SHALL concluir sem erro de tipo.
7. THE Backend_EIP SHALL fornecer carga de dados de desenvolvimento (seed) somente em migrations de perfil `dev`, e a migration de produção SHALL ficar sem dados de exemplo.
