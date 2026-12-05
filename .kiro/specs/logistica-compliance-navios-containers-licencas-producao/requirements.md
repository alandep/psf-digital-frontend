# Requirements Document

## Introduction

Esta feature leva para produção três telas do EIP (Export Intelligence Platform): **Navios** (`/home-logged/logistica/navios`), **Containers** (`/logistica/containers`) e **Compliance & Licenças** (`/home-logged/compliance/licencas`). Hoje as três telas rodam sobre mocks do frontend. A entrega as liga ao backend real e à GCP (Storage, OCR, Vertex AI), sem nenhum mock, e faz com que os mesmos números de navios, containers, embarques, licenças, certificados e DU-E apareçam iguais em todo o EIP.

Esta feature continua a spec `logistica-embarques-portos-transportadoras-producao` e reaproveita o que ela entregou (módulo `logistics`, Motor_Indicadores, Historico_Alteracoes, LogisticsAiService, LogisticsException e seu handler, DTOs em camelCase, teste de snapshot de chaves JSON backend × frontend, cadastro, lista, KPIs, detalhe, PDF e CSV de Embarques, Portos e Transportadoras). Nada disso é recriado.

### Diagnóstico do que existe (inspeção do código)

**Frontend**
- `navios.component`, `containers.component` e `licencas.component` injetam `NaviosMockService`, `ContainersMockService` e `LicencasMockService` (`src/services/*MockService.ts`), que mantêm listas fixas em memória, usam `delay` simulado e devolvem valores fixos (por exemplo, `validateExport` devolve score 78; `getAIInsights`, `getValidations`, `getActionPlans` e `getTimeline` devolvem registros inventados).
- Os tipos ficam em `src/types/navios.ts`, `containers.ts` e `licencas.ts`. Os vocabulários divergem do backend: `ContainerStatus` está em inglês (`BOOKED`, `GATE_IN`, `LOADED`…), enquanto a tela mostra chips em português; `LicenseStatus` usa `VÁLIDA`/`PENDENTE`/`SUSPENSA` com acento, enquanto o backend usa `ATIVA`/`VENCIDA`/`EM_RENOVACAO`/`CANCELADA`.
- `licenca-dialog.component.ts` gera o número da licença no navegador com `Math.random()` (`LIC-AAAA-NNNNN`), o que permite números repetidos.
- `novo-navio-dialog.component.ts` e `novo-container-dialog.component.ts` (em `components/logistica/dialogs`) têm bandeira, operador, navio, shipper, consignee, commodity e booking como texto livre. `licenca-dialog` tem empresa, produto, país de destino e órgão como texto livre.
- `containers.component.ts` gera CSV e PDF no navegador com `ExportService`. Os botões usam permissões `logistica/navios:*`, `logistica/containers:*` e `compliance/licencas:*`, que não existem no backend.
- Já existem e serão reaproveitados: `ref-autocomplete`, `InputMaskDirective` (cpf, cnpj, telefone, cep), `br-document.validators.ts`, `date-utils.ts`, o datepicker Material com locale pt-BR, `ReferenciasHttpService`, `LogisticsRegistrosHttpService`, `ErrorInterceptor` e os testes `embarque.contract.spec.ts`, `portos-keys.contract.spec.ts` e `transportadoras-keys.contract.spec.ts`.

**Backend**
- Módulo `logistics`: a tabela `navio` (V9) tem apenas `name`, `imo` e `bandeira`; o único endpoint é `GET /bff/logistica/navios` (somente leitura, permissão `logistica/embarque`). A tabela `container` (V9 e V50) tem `embarque_id` (anulável), `numero`, `tipo`, `tara`, `seal_number`, `gross_weight`, `net_weight` e `stuffing_date`, com unicidade `(embarque_id, numero)`. Não existem tamanho, status, navio, booking, shipper, consignee, commodity, free days, taxas, datas de movimentação nem endpoint de containers fora do formulário de embarque (`EmbarqueContainerBffController`). Existe `Iso6346.java` para validar o número do container.
- `embarque` (V9, V49) tem `navio_id`, ETD, ETA, ATA, `booking_number`, `bill_of_lading_id`, `due_id`, `certificate_id`, status `PLANEJADO`/`EM_TRANSITO`/`ENTREGUE`/`CANCELADO` e `delay_risk_score`. `MotorIndicadoresService` calcula dias de atraso, status de tracking, score de risco e embarques ativos de forma determinística. Não há campo de ETA original.
- Módulo `compliance`: a tabela `licenca` (V11) tem `name`, `tipo`, `orgao` (texto livre), `numero`, `status` (`ATIVA`/`VENCIDA`/`EM_RENOVACAO`/`CANCELADA`), `emitida_em`, `valida_ate` e `version`. `LicencaBffController` oferece listar por status, por id, criar, renovar e cancelar, protegido por `compliance/painel`. Não existem empresa, produto, país de destino, órgão como cadastro, responsável, score, risco, validações, exigências, restrições, planos de ação, timeline, documentos nem vínculo com exportação ou contrato. `ComplianceAlertCountPort` conta apenas `screening`. `AuditEvent` guarda somente hashes, sem detalhes legíveis.
- Certificados (módulo `customs`, V45): `export_certificate` (tipo, status, país de destino, NCM, `expiry_date`, `export_id`, `due_id`, `compliance_score`) e `certificate_requirement` (exigência por país × prefixo de NCM, nível `OBRIGATORIO`/`RECOMENDADO`/`OPCIONAL`, órgão emissor, validade em meses). Contrato em `docs/certificados-contract.md`.
- Módulo `integration`: `DueLookupApi`, `LpcoLookupApi` (Siscomex e MAPA via LPCO) e `PtaxLookupApi` (BACEN), todos somente leitura (`docs/integrations-government.md`). Não existe integração com ANVISA nem com qualquer outro órgão.
- Módulo `reference`: países, portos de referência, incoterms, modais, unidades, moedas e localidades. Não existe catálogo de órgãos reguladores.
- GCP: `StoragePort`, `OcrExtractionUseCase` (Gemini multimodal, profile `cloud`) e `AnalyzeUseCase` (Vertex AI com medição de franquia).
- Migrations: a última aplicada é V59 (a numeração não tem V56). As novas começam em V60.

### Decisões já adotadas (não são perguntas em aberto)

1. Os campos têm o mesmo nome em camelCase no DTO Java e no Tipo_TS.
2. As migrations novas começam em V60 e não editam V1 a V59. Nenhuma migration de produção contém dados de exemplo.
3. Tudo o que não tem fonte real vira Sem_Dados: posição AIS, velocidade, rota em tempo real e localização geográfica do navio; demurrage cobrado por armador ou terminal; dados de terceiros. Os status de navio `FUNDEADO`, `EM_MANUTENCAO`, `CARREGANDO` e `DESCARREGANDO` saem do vocabulário, porque nenhuma fonte real os informa.
4. Free days, demurrage, detention e dwell time são calculados de forma determinística a partir de datas persistidas (fórmulas no Requisito 7).
5. O vínculo navio↔embarque usa o `navio_id` existente em `embarque`. O vínculo container↔embarque usa `embarque_id`. A Viagem_Atual do navio é o Embarque_Ativo de menor ETA.
6. Status e vocabulários são únicos, definidos no Contrato_DTO e usados de forma idêntica em banco, DTO, Tipo_TS, filtros e rótulos.
7. "Sincronizar" licenças é uma consulta somente leitura aos órgãos quando existe integração; sem integração, a tela informa "Não configurado" ou Sem_Dados.
8. A coluna "Score IA" da tabela de licenças passa a se chamar "Score Compliance", porque o score é calculado pelo Motor_Compliance e a IA não calcula scores. A posição da coluna não muda. O rótulo original pode voltar sem impacto no cálculo, se o usuário preferir.
9. O catálogo de órgãos reguladores é dado de referência (nomes e siglas oficiais), não seed de exemplo. Órgãos estrangeiros são cadastrados pelo Tenant.
10. A permissão de licenças passa a ser `compliance/licencas`, alinhada ao frontend, com migração das concessões que hoje usam `compliance/painel` para as ações equivalentes.
11. Restrições e embargos não têm fonte pública integrada no EIP. O painel mostra as Restricao_Regulatoria cadastradas pelo Tenant com fonte obrigatória, mais o tratamento administrativo lido da DU-E, e Sem_Dados quando não há nenhuma.

### Escopo e fora de escopo

- Dentro: as três telas, os endpoints, tabelas, DTOs e integrações de leitura necessários, e o reaproveitamento das telas anteriores.
- Fora: escrita em Siscomex, MAPA/Vigiagro ou BACEN (proibida); integração com provedor AIS; integração com ANVISA ou outro órgão sem fonte real; cobrança real de demurrage por armadores; cálculo de score por IA.
- Entrega: o usuário trabalha três telas por vez. Cada requisito identifica a tela a que pertence.

## Glossary

- **EIP**: Export Intelligence Platform, a aplicação como um todo.
- **Frontend_EIP**: aplicação Angular do EIP.
- **Backend_EIP**: aplicação Spring Boot do EIP, acessada pelo prefixo `/bff`.
- **Tela_Navios**: tela `/home-logged/logistica/navios`, com a lista, o diálogo "Rastrear Navio" e o detalhe do navio.
- **Tela_Containers**: tela `/logistica/containers`, com a lista, o diálogo "Novo Container" e o detalhe do container.
- **Tela_Licencas**: tela `/home-logged/compliance/licencas`, com a lista, o painel de restrições, o diálogo "Nova Licença", a validação de exportação e o detalhe da licença.
- **Servico_Navios**: serviços do Backend_EIP no módulo `logistics` que expõem `/bff/logistica/navios`.
- **Servico_Containers**: serviços do Backend_EIP no módulo `logistics` que expõem `/bff/logistica/containers`.
- **Servico_Licencas**: serviços do Backend_EIP no módulo `compliance` que expõem `/bff/compliance/licencas` e endpoints associados.
- **Motor_Indicadores**: componente determinístico do módulo `logistics` (`MotorIndicadoresService`) que calcula KPIs, scores, status derivados e alertas de navios, containers e embarques, sem uso de IA.
- **Motor_Compliance**: componente determinístico do módulo `compliance`, no mesmo padrão do Motor_Indicadores, que calcula status efetivo, score, risco, verificações, KPIs e bloqueios de licenças, sem uso de IA.
- **Historico_Alteracoes**: registro append-only do módulo `logistics` de quem alterou o quê e quando; passa a cobrir navio e container.
- **Timeline_Licenca**: registro append-only de eventos da licença, com usuário, data e detalhes legíveis.
- **Modulo_Customs**: módulo `customs` do Backend_EIP (DU-E, RE, certificados `Cert*`, invoice, packing list, bill of lading).
- **Servico_Referencias**: módulo `reference` do Backend_EIP (países, portos, incoterms, modais, unidades, moedas, localidades e, nesta entrega, órgãos reguladores).
- **Gateway_Regulatorio**: módulo `integration` do Backend_EIP, que consulta Siscomex (DU-E, LPCO), MAPA (via LPCO) e BACEN (PTAX), somente leitura.
- **Servico_Armazenamento**: `StoragePort` do Backend_EIP sobre o Google Cloud Storage.
- **Servico_OCR**: `OcrExtractionUseCase` do Backend_EIP.
- **Servico_IA**: `AnalyzeUseCase` do Backend_EIP, sobre o Vertex AI.
- **Combo_Referencia**: campo de seleção com busca (`ref-autocomplete` ou equivalente) que aceita apenas itens de uma lista de cadastro.
- **Campo_Mascarado**: campo de texto com máscara de digitação (`InputMaskDirective`) e validador.
- **Campo_Data**: campo de data com calendário (datepicker) que abre ao clicar e também aceita digitação no formato `dd/MM/aaaa`.
- **Contrato_DTO**: documento `docs/<tela>-contract.md` com endpoints, DTOs, vocabulários, fórmulas e regras, no padrão dos contratos existentes.
- **DTO**: objeto de transferência do Backend_EIP (record Java) serializado em JSON com chaves em camelCase.
- **Tipo_TS**: interface TypeScript do Frontend_EIP que representa um DTO.
- **Dado_Real**: dado persistido no banco do Backend_EIP, lido de órgão regulador ou extraído de documento do Servico_Armazenamento.
- **Sem_Dados**: estado visual (traço e motivo) que informa que não há Dado_Real para o indicador, em lugar de um valor inventado.
- **Embarque_Ativo**: embarque cujo status é diferente de `ENTREGUE` e `CANCELADO`.
- **Viagem_Atual**: Embarque_Ativo de menor ETA vinculado ao navio por `navio_id`.
- **Container_Ativo**: container cujo status é diferente de `DEVOLVIDO`.
- **Status_Efetivo_Licenca**: status da licença calculado pelo Motor_Compliance na data de consulta (Requisito 15).
- **Exportacao_Bloqueada**: exportação não concluída que atende a uma regra de bloqueio do Requisito 18.
- **Restricao_Regulatoria**: restrição ou embargo de um país sobre um produto, cadastrado com fonte e vigência.
- **RBAC**: controle de acesso por perfil via `@rbac.can(tela, ação)`.
- **RLS**: Row Level Security do PostgreSQL por organização.
- **Tenant**: organização do usuário autenticado.

## Requirements

### Requirement 1: Navios, KPIs e lista

**User Story:** Como gestor de logística, quero ver KPIs e a lista de navios com filtros, para acompanhar a frota ligada aos meus embarques.

#### Acceptance Criteria

1. WHEN o usuário abre a Tela_Navios, THE Servico_Navios SHALL devolver os KPIs Total Rastreados, Em Trânsito, No Porto e Com Alerta de Atraso, calculados pelo Motor_Indicadores sobre os navios do Tenant que atendem aos filtros em vigor.
2. THE Motor_Indicadores SHALL derivar o status do navio a partir da Viagem_Atual: `EM_TRANSITO` quando a Viagem_Atual está `EM_TRANSITO` e não tem ATA; `NO_PORTO` quando a Viagem_Atual tem ATA e o status do embarque não é `ENTREGUE`; `SEM_VIAGEM` quando o navio não tem Embarque_Ativo.
3. THE Motor_Indicadores SHALL marcar o navio com alerta de atraso quando a Viagem_Atual tem dias de atraso maiores que zero, pelo mesmo `calcularDiasAtraso` usado em Embarques.
4. THE Servico_Navios SHALL devolver por navio: nome, IMO, bandeira (código e nome), tipo, capacidade e unidade, localização, ETA, status, indicador de atraso e quantidade de embarques vinculados.
5. THE Servico_Navios SHALL devolver como localização o porto da última escala registrada (Requisito 4, critério 4), rotulado "Último porto registrado", e Sem_Dados quando o navio não tem escala registrada.
6. THE Servico_Navios SHALL aceitar os filtros busca por nome ou IMO, tipo, status e bandeira, combinados com E lógico, e aplicar a busca sem diferenciar maiúsculas, minúsculas e acentos.
7. THE Servico_Navios SHALL paginar a lista com tamanho de página padrão de 20 e máximo de 100, ordenada por nome crescente.
8. FOR ALL conjuntos de filtros, THE Servico_Navios SHALL devolver KPIs em que Em Trânsito somado a No Porto e a navios sem viagem é igual a Total Rastreados (invariante).
9. THE Tela_Navios SHALL exibir o filtro Bandeira como Combo_Referencia e os filtros Tipo e Status como seleção com os valores do Contrato_DTO.
10. WHEN o usuário aciona "Limpar", THE Tela_Navios SHALL recarregar KPIs e lista sem filtros.
11. THE Tela_Navios SHALL destacar a linha do navio com alerta de atraso.
12. THE Tela_Navios SHALL exibir Sem_Dados, com o motivo "Sem fonte AIS", nos campos de posição, velocidade e rota em tempo real.
13. IF o usuário não tem a permissão `logistica/navios` `view`, THEN THE Backend_EIP SHALL responder HTTP 403.

### Requirement 2: Rastrear Navio (cadastro)

**User Story:** Como analista de logística, quero cadastrar um navio, para vinculá-lo a embarques e acompanhar suas viagens.

#### Acceptance Criteria

1. WHEN o usuário aciona "Rastrear Navio", THE Tela_Navios SHALL abrir o diálogo com os campos nome*, IMO*, bandeira*, tipo*, capacidade*, unidade (DWT, TEU ou MT), operador* e número da viagem, em grade de 2 colunas em tela larga e 1 coluna em tela estreita.
2. THE Tela_Navios SHALL apresentar bandeira como Combo_Referencia alimentado pelo cadastro de países, e operador como Combo_Referencia alimentado pelo cadastro de transportadoras.
3. THE Tela_Navios SHALL apresentar o IMO como Campo_Mascarado de 7 dígitos.
4. IF o IMO não tem 7 dígitos ou falha no dígito verificador (soma dos seis primeiros dígitos multiplicados por 7, 6, 5, 4, 3 e 2, cujo último dígito deve igualar o sétimo dígito), THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `imoNumber`, e THE Frontend_EIP SHALL exibir "IMO inválido".
5. IF o IMO já existe no Tenant, THEN THE Servico_Navios SHALL responder HTTP 409 com a mensagem "IMO já cadastrado".
6. IF a capacidade é menor ou igual a zero, THEN THE Servico_Navios SHALL responder HTTP 422 indicando o campo `capacity`.
7. THE Servico_Navios SHALL reaproveitar a tabela `navio` de V9, estendida por migration a partir de V60 com tipo, capacidade, unidade de capacidade, operador (`transportadora_id`), proprietário, ano de construção, comprimento, boca, calado, arqueação bruta, porte bruto, número da viagem, `version`, `created_at` e `updated_at`, todas anuláveis, sem duplicar o cadastro.
8. WHEN o usuário salva o navio com sucesso, THE Tela_Navios SHALL exibir a confirmação, recarregar a lista e disponibilizar o navio em todo Combo_Referencia de navio do EIP.
9. THE Servico_Navios SHALL aceitar edição do navio com controle por `version` e responder HTTP 409 quando o `version` enviado difere do persistido.
10. THE Servico_Navios SHALL registrar criação e edição do navio no Historico_Alteracoes.
11. IF o usuário não tem a permissão `logistica/navios` `create`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_Navios SHALL ocultar "Rastrear Navio".

### Requirement 3: Detalhe do navio

**User Story:** Como analista de logística, quero o detalhe do navio em abas, para ver especificações, viagem atual, escalas e embarques vinculados.

#### Acceptance Criteria

1. WHEN o usuário abre o detalhe de um navio, THE Servico_Navios SHALL devolver as abas Especificações, Viagem Atual, Histórico de Escalas e Embarques Vinculados.
2. THE Servico_Navios SHALL devolver na aba Especificações proprietário, operador, ano de construção, comprimento, boca, calado, arqueação bruta, porte bruto e capacidade, com Sem_Dados para cada campo não preenchido no cadastro.
3. THE Servico_Navios SHALL devolver na aba Viagem Atual o número da viagem, a rota (porto de origem e porto de destino da Viagem_Atual), o ETA, o ETA original e o ETD, todos lidos do embarque.
4. THE Servico_Navios SHALL devolver o ETA original como o primeiro ETA registrado do embarque, persistido por migration a partir de V60 em `embarque.eta_original`, preenchido uma única vez quando o ETA é informado pela primeira vez e carregado de forma retroativa do Historico_Alteracoes quando existir registro.
5. WHERE o embarque não tem ETA original persistido, THE Servico_Navios SHALL devolver Sem_Dados para o ETA original.
6. THE Servico_Navios SHALL exibir Sem_Dados, com o motivo "Sem fonte AIS", no campo velocidade.
7. THE Servico_Navios SHALL devolver o Histórico de Escalas a partir dos embarques vinculados ao navio, com uma linha por porto de origem, de transbordo e de destino contendo porto, país, data de chegada (ATA ou ETA, com indicação de qual), data de saída (ETD) e o número do embarque.
8. THE Servico_Navios SHALL ordenar o Histórico de Escalas por data decrescente e paginar com tamanho padrão de 50.
9. THE Servico_Navios SHALL devolver na aba Embarques Vinculados cada embarque com `navio_id` do navio, com número, status, exportador, importador, portos, ETD, ETA, dias de atraso e quantidade de containers, usando os mesmos valores que a Tela_Embarques exibe para o mesmo embarque.
10. WHEN o usuário seleciona um embarque na aba Embarques Vinculados, THE Tela_Navios SHALL abrir o detalhe do embarque da Tela_Embarques.
11. THE Servico_Navios SHALL devolver os containers do navio na aba Embarques Vinculados, agrupados por embarque, com número, tipo e status.
12. IF o identificador do navio pertence a outro Tenant ou não existe, THEN THE Backend_EIP SHALL responder HTTP 404.
13. THE Servico_Navios SHALL devolver um resumo de IA do navio com `model`, `generatedAt` e `cached`, gerado apenas a partir dos indicadores já calculados (Requisito 26), e THE Tela_Navios SHALL exibi-lo com o rótulo "Gerado por IA".

### Requirement 4: Navios, exportação CSV e PDF e vocabulários

**User Story:** Como gestor de logística, quero exportar a lista de navios em CSV e PDF, para compartilhar o relatório.

#### Acceptance Criteria

1. WHEN o usuário aciona "CSV" ou "PDF" na Tela_Navios, THE Servico_Navios SHALL gerar o arquivo no servidor, com os filtros em vigor e todas as páginas do conjunto filtrado, no padrão do relatório de Embarques.
2. THE Servico_Navios SHALL gerar o CSV com separador `;`, BOM UTF-8, datas `dd/MM/aaaa`, números no formato pt-BR e escape dos prefixos `=`, `+`, `-` e `@`.
3. THE Servico_Navios SHALL gerar o PDF com o nome do Tenant, a data e hora da geração e os filtros aplicados.
4. THE Servico_Navios SHALL definir "escala registrada" como a linha do Histórico de Escalas com ATA informada, e definir a localização do navio como o porto da escala registrada de maior data.
5. THE Contrato_DTO `docs/navios-contract.md` SHALL definir os vocabulários únicos: tipo do navio (`BULK_CARRIER`, `CONTAINER_SHIP`, `TANKER`, `REEFER`, `RORO`, `GENERAL_CARGO`), status do navio (`EM_TRANSITO`, `NO_PORTO`, `SEM_VIAGEM`) e unidade de capacidade (`DWT`, `TEU`, `MT`).
6. THE Frontend_EIP SHALL usar os mesmos valores e rótulos do Contrato_DTO em filtros, tabela, diálogo e detalhe da Tela_Navios.
7. THE Servico_Navios SHALL registrar cada exportação no log de auditoria com usuário, Tenant e filtros.
8. WHILE a lista está carregando, THE Tela_Navios SHALL exibir o indicador de carregamento e desabilitar "CSV" e "PDF".
9. IF o usuário não tem a permissão `logistica/navios` `export`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_Navios SHALL ocultar "CSV" e "PDF".

### Requirement 5: Containers, KPIs, chips de status e lista

**User Story:** Como analista de logística, quero KPIs, chips de status e uma lista paginada de containers, para controlar o risco de demurrage.

#### Acceptance Criteria

1. WHEN o usuário abre a Tela_Containers, THE Servico_Containers SHALL devolver os KPIs Total Ativos, Risco Demurrage, Custo Demurrage Total e Dwell Time Médio, calculados pelo Motor_Indicadores (fórmulas no Requisito 7) sobre os containers do Tenant que atendem aos filtros em vigor.
2. THE Servico_Containers SHALL devolver a contagem de containers por status para os chips Todos, Reservado, Gate-In, Carregado, Em Trânsito, Chegou, Gate-Out, Devolvido e Retido, calculada sobre o conjunto filtrado por busca, tamanho, tipo e navio, sem aplicar o filtro de status.
3. FOR ALL conjuntos de filtros, a soma das contagens dos chips de status individuais SHALL ser igual à contagem do chip Todos (invariante).
4. THE Servico_Containers SHALL aceitar os filtros busca por número do container, booking ou BL, tamanho, tipo, navio e status, combinados com E lógico, e aplicar a busca sem diferenciar maiúsculas, minúsculas e acentos.
5. THE Servico_Containers SHALL paginar a lista no servidor com tamanho de página padrão de 20 e máximo de 100, ordenada por data da última atualização decrescente, e aceitar ordenação por número, status e Free Days restantes.
6. THE Servico_Containers SHALL devolver por container: número, tamanho, tipo, status, localização, navio (identificador e nome), booking, embarque vinculado (identificador e número), Free Days contratados e restantes e indicador de risco de demurrage.
7. THE Motor_Indicadores SHALL derivar a localização do container pelo status e pelos portos do embarque ou do cadastro: `RESERVADO` e `GATE_IN` no porto de origem; `CARREGADO` no porto de origem a bordo do navio; `EM_TRANSITO` "Em trânsito" a bordo do navio; `CHEGOU` e `GATE_OUT` no porto de destino; `RETIDO` no último porto da movimentação registrada; `DEVOLVIDO` no porto de destino; e Sem_Dados quando o dado necessário não existe.
8. THE Tela_Containers SHALL exibir o filtro Navio como Combo_Referencia, os filtros Tamanho e Tipo como seleção com os valores do Contrato_DTO e os chips de status com as contagens do servidor.
9. WHEN o usuário aciona "Limpar", THE Tela_Containers SHALL recarregar KPIs, chips e lista sem filtros.
10. WHEN o usuário aciona um chip de status, THE Tela_Containers SHALL recarregar a lista com o filtro de status correspondente e manter os demais filtros.
11. THE Tela_Containers SHALL destacar a linha do container com risco de demurrage.
12. IF o usuário não tem a permissão `logistica/containers` `view`, THEN THE Backend_EIP SHALL responder HTTP 403.

### Requirement 6: Novo Container (cadastro)

**User Story:** Como analista de logística, quero cadastrar um container, para controlar movimentação e custos de demurrage.

#### Acceptance Criteria

1. WHEN o usuário aciona "Novo Container", THE Tela_Containers SHALL abrir o diálogo com os campos número*, tamanho*, tipo*, embarque, navio*, booking*, BL, commodity*, shipper*, consignee*, peso bruto, selo, origem, destino, Free Days*, taxa de demurrage em USD por dia*, taxa de detention em USD por dia e Free Days de detention, organizados em seções com grade de 3 colunas em tela larga, 2 em tela média e 1 em tela estreita.
2. THE Tela_Containers SHALL apresentar embarque, navio, BL, commodity, shipper, consignee, origem e destino como Combo_Referencia alimentado pelos cadastros reais: embarques, navios, bill of lading, produtos, clientes e portos.
3. THE Tela_Containers SHALL apresentar o número do container como Campo_Mascarado no formato `AAAA 0000000` (quatro letras e sete dígitos) e SHALL normalizá-lo para maiúsculas e sem espaços.
4. IF o número do container não atende a ISO 6346, incluindo o dígito verificador, THEN THE Backend_EIP SHALL responder HTTP 422 indicando o campo `containerNumber`, usando `Iso6346`, e THE Frontend_EIP SHALL exibir "Número de container inválido".
5. IF o número do container já existe no Tenant em um container que não está `DEVOLVIDO`, THEN THE Servico_Containers SHALL responder HTTP 409 com a mensagem "Container já ativo".
6. WHEN o usuário seleciona um embarque, THE Tela_Containers SHALL preencher navio, booking, shipper (exportador), consignee (importador), commodity, origem e destino com os valores do embarque e manter esses campos somente leitura.
7. IF o embarque informado tem navio, booking, exportador, importador ou commodity diferente dos enviados, THEN THE Servico_Containers SHALL responder HTTP 422 indicando o campo divergente.
8. IF Free Days, taxa de demurrage ou taxa de detention é negativo, THEN THE Servico_Containers SHALL responder HTTP 422 indicando o campo.
9. IF o peso bruto informado é menor que a tara, THEN THE Servico_Containers SHALL responder HTTP 422, pela regra de `ContainerPesosValidator` já existente.
10. THE Servico_Containers SHALL estender a tabela `container` por migration a partir de V60 com tamanho, status, `navio_id`, booking, `bill_of_lading_id`, `commodity_id` (produto), `shipper_id` e `consignee_id` (clientes), `porto_origem_id`, `porto_destino_id`, Free Days, taxas, moeda, Free Days de detention, datas de gate-in, embarque (load), descarga, gate-out e devolução, `version`, `updated_at` e `created_by`, todas anuláveis ou com valor padrão, sem apagar linhas existentes e sem duplicar o cadastro usado pelo formulário de embarque.
11. THE Servico_Containers SHALL tratar como o mesmo registro o container criado na Tela_Containers e o container criado na aba Containers do formulário de embarque, e SHALL fazer o `containerCount` do embarque igual à quantidade de containers vinculados por `embarque_id`.
12. WHEN o usuário salva o container com sucesso, THE Tela_Containers SHALL exibir a confirmação, recarregar a lista e abrir o detalhe do container criado.
13. THE Servico_Containers SHALL aceitar a edição e a mudança de status do container, e SHALL exigir que cada mudança de status registre a data correspondente (Requisito 7, critério 8).
14. THE Servico_Containers SHALL controlar edições concorrentes por `version` e responder HTTP 409 quando o `version` enviado difere do persistido.
15. THE Servico_Containers SHALL registrar criação, edição e mudança de status no Historico_Alteracoes.
16. IF o usuário não tem a permissão `logistica/containers` `create`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_Containers SHALL ocultar "Novo Container".

### Requirement 7: Detalhe do container e cálculo determinístico de demurrage

**User Story:** Como analista de logística, quero o detalhe do container com datas e custo de demurrage, para agir antes de pagar sobre-estadia.

#### Acceptance Criteria

1. WHEN o usuário abre o detalhe de um container, THE Servico_Containers SHALL devolver as abas Informações, Datas e Demurrage.
2. THE Servico_Containers SHALL devolver na aba Informações shipper, consignee, commodity, peso, selo, BL, origem, destino e o número da exportação vinculada (obtido do embarque), com nome e identificador de cada cadastro referenciado.
3. THE Servico_Containers SHALL devolver na aba Datas gate-in, embarque (load), descarga, gate-out, devolução e a data da última atualização.
4. THE Motor_Indicadores SHALL calcular os dias de demurrage utilizados como a quantidade de dias corridos entre a data de descarga e a data de gate-out, ou entre a data de descarga e a data de consulta quando o gate-out não existe, e SHALL devolver 0 quando a data de descarga não existe.
5. THE Motor_Indicadores SHALL calcular os Free Days restantes como o maior valor entre 0 e (Free Days contratados menos os dias de demurrage utilizados), e os dias excedentes como o maior valor entre 0 e (dias de demurrage utilizados menos Free Days contratados).
6. THE Motor_Indicadores SHALL calcular o custo de demurrage como dias excedentes multiplicados pela taxa de demurrage por dia; o custo de detention como os dias de detention (entre o gate-out e a devolução, ou entre o gate-out e a data de consulta) menos os Free Days de detention, com mínimo 0, multiplicados pela taxa de detention por dia; e o custo acumulado como a soma dos dois, em duas casas decimais com arredondamento HALF_UP.
7. THE Motor_Indicadores SHALL calcular a projeção como o custo acumulado acrescido do custo dos 7 dias seguintes à data de consulta, mantidas as taxas e a ausência de gate-out, e SHALL devolver Sem_Dados para a projeção quando a data de descarga não existe.
8. THE Servico_Containers SHALL exigir a data por status: `GATE_IN` exige data de gate-in; `CARREGADO` exige data de embarque; `CHEGOU` exige data de descarga; `GATE_OUT` exige data de gate-out; `DEVOLVIDO` exige data de devolução; e SHALL responder HTTP 422 indicando o campo ausente.
9. IF as datas de movimentação do container violam a ordem gate-in ≤ embarque ≤ descarga ≤ gate-out ≤ devolução entre as datas informadas, THEN THE Servico_Containers SHALL responder HTTP 422 com a mensagem "Datas fora de ordem".
10. THE Motor_Indicadores SHALL classificar o container como em risco de demurrage quando o container é Container_Ativo, tem data de descarga, não tem gate-out e tem Free Days restantes menores ou iguais a 2.
11. THE Motor_Indicadores SHALL calcular Total Ativos como a quantidade de Container_Ativo, Risco Demurrage como a quantidade de containers em risco, Custo Demurrage Total como a soma dos custos acumulados dos Container_Ativo, e Dwell Time Médio como a média, em dias com uma casa decimal, dos dias entre o gate-in e o gate-out (ou a data de consulta) dos Container_Ativo com gate-in.
12. IF não existe Container_Ativo com gate-in, THEN THE Servico_Containers SHALL devolver Sem_Dados para o Dwell Time Médio, em lugar de zero.
13. THE Servico_Containers SHALL devolver a moeda de cada valor monetário e SHALL exibir o custo em USD, sem converter por taxa de câmbio digitada manualmente.
14. THE Servico_Containers SHALL exibir Sem_Dados, com o motivo "Sem fonte do armador ou terminal", em qualquer valor de demurrage cobrado por terceiros.
15. FOR ALL entradas iguais (datas, Free Days, taxas e data de consulta), THE Motor_Indicadores SHALL produzir resultados iguais (determinismo).
16. FOR ALL containers com gate-out ausente e dias excedentes maiores que zero, avançar a data de consulta em um dia SHALL aumentar o custo de demurrage exatamente pela taxa de demurrage por dia (metamórfica).
17. THE Servico_Containers SHALL devolver um resumo de IA do container com `model`, `generatedAt` e `cached`, gerado apenas a partir dos indicadores calculados, e THE Tela_Containers SHALL exibi-lo com o rótulo "Gerado por IA".
18. IF o identificador do container pertence a outro Tenant ou não existe, THEN THE Backend_EIP SHALL responder HTTP 404.

### Requirement 8: Containers, exportação CSV e PDF e vocabulários

**User Story:** Como analista de logística, quero exportar a lista de containers em CSV e PDF, para enviar o relatório ao time.

#### Acceptance Criteria

1. WHEN o usuário aciona "CSV" ou "PDF" na Tela_Containers, THE Servico_Containers SHALL gerar o arquivo no servidor, com os filtros e o status em vigor e todas as páginas do conjunto filtrado, no padrão do relatório de Embarques, e THE Frontend_EIP SHALL remover o uso de `ExportService` nesta tela.
2. THE Servico_Containers SHALL gerar o CSV com separador `;`, BOM UTF-8, datas `dd/MM/aaaa`, números no formato pt-BR e escape dos prefixos `=`, `+`, `-` e `@`.
3. THE Servico_Containers SHALL gerar o PDF com o nome do Tenant, a data e hora da geração, os filtros aplicados e os KPIs do conjunto.
4. THE Contrato_DTO `docs/containers-contract.md` SHALL definir os vocabulários únicos: status (`RESERVADO`, `GATE_IN`, `CARREGADO`, `EM_TRANSITO`, `CHEGOU`, `GATE_OUT`, `DEVOLVIDO`, `RETIDO`), tamanho (`20FT`, `40FT`, `40HC`, `45HC`) e tipo (`DRY`, `REEFER`, `OPEN_TOP`, `FLAT_RACK`, `TANK`), com os rótulos em pt-BR dos chips.
5. THE Frontend_EIP SHALL trocar os valores em inglês de `ContainerStatus` (`BOOKED`, `LOADED`, `IN_TRANSIT`, `ARRIVED`, `DETAINED`, `RETURNED`) pelos valores do Contrato_DTO em filtros, chips, tabela e detalhe.
6. THE Servico_Containers SHALL registrar cada exportação no log de auditoria com usuário, Tenant e filtros.
7. WHILE a lista está carregando, THE Tela_Containers SHALL exibir o indicador de carregamento e desabilitar "CSV" e "PDF".
8. IF o usuário não tem a permissão `logistica/containers` `export`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_Containers SHALL ocultar "CSV" e "PDF".

### Requirement 9: Licenças, KPIs e painel "Restrições e Embargos Ativos"

**User Story:** Como gestor de compliance, quero KPIs e o painel de restrições ativas, para ver de imediato o risco regulatório da operação.

#### Acceptance Criteria

1. WHEN o usuário abre a Tela_Licencas, THE Servico_Licencas SHALL devolver os KPIs Licenças Ativas, Vencidas, Vencendo em 30 dias, Não Conformidades, Exportações Bloqueadas e Score Compliance Médio, calculados pelo Motor_Compliance sobre as licenças do Tenant (Requisito 15).
2. THE Servico_Licencas SHALL devolver o painel "Restrições e Embargos Ativos" com as Restricao_Regulatoria cuja vigência inclui a data de consulta, contendo país, produto, tipo da restrição, descrição, severidade, data de início, data de fim, fonte e o link da fonte.
3. THE Tela_Licencas SHALL exibir no painel, para cada restrição, o rótulo da fonte e a data de início, ordenando por severidade decrescente e por data de início decrescente.
4. WHERE o Tenant não tem Restricao_Regulatoria vigente, THE Tela_Licencas SHALL exibir o estado vazio "Nenhuma restrição cadastrada" (Sem_Dados), em lugar de restrições fixas.
5. THE Servico_Licencas SHALL permitir o cadastro e o encerramento de Restricao_Regulatoria por usuário com a permissão `compliance/licencas` `edit`, exigindo país (Combo_Referencia), produto (Combo_Referencia), tipo, severidade, data de início (Campo_Data), fonte e, opcionalmente, data de fim e link.
6. IF a data de fim da restrição é anterior à data de início, THEN THE Servico_Licencas SHALL responder HTTP 422 com a mensagem "Data fim deve ser maior ou igual à data início".
7. THE Contrato_DTO `docs/licencas-contract.md` SHALL definir a severidade da restrição (`BAIXA`, `MEDIA`, `ALTA`, `CRITICA`) e o tipo (`EMBARGO`, `PROIBICAO`, `RESTRICAO_SANITARIA`, `RESTRICAO_FITOSSANITARIA`, `SANCAO`, `OUTRA`).
8. THE Servico_Licencas SHALL ler o tratamento administrativo da DU-E vinculada, pelo Gateway_Regulatorio em modo somente leitura, e exibi-lo como restrição de fonte "Siscomex" apenas quando o órgão devolve o dado.
9. WHEN o usuário aciona "Atualizar" ou quando uma licença, restrição ou validação é criada ou alterada, THE Tela_Licencas SHALL recarregar os KPIs e o painel.
10. IF o usuário não tem a permissão `compliance/licencas` `view`, THEN THE Backend_EIP SHALL responder HTTP 403.

### Requirement 10: Licenças, lista e filtros

**User Story:** Como analista de compliance, quero filtrar e paginar as licenças, para localizar rapidamente a licença que preciso tratar.

#### Acceptance Criteria

1. THE Servico_Licencas SHALL devolver a lista paginada de licenças do Tenant com: número da licença, tipo, empresa, produto, país de destino, órgão regulador, Status_Efetivo_Licenca, data de validade, score de compliance, risco e dias para o vencimento.
2. THE Servico_Licencas SHALL aceitar os filtros busca (número da licença, número oficial, empresa ou produto), tipo, status efetivo, órgão regulador, país de destino, risco, data de validade início e data de validade fim, combinados com E lógico, e aplicar a busca sem diferenciar maiúsculas, minúsculas e acentos.
3. WHEN os filtros de validade início e fim são informados, THE Servico_Licencas SHALL devolver as licenças com data de validade dentro do intervalo, com os dois limites incluídos.
4. IF a data de validade início é posterior à data de validade fim, THEN THE Servico_Licencas SHALL responder HTTP 422 com a mensagem "Data início deve ser menor ou igual à data fim".
5. THE Servico_Licencas SHALL paginar a lista no servidor com tamanho de página padrão de 20 e máximo de 100, ordenada por data de validade crescente, e aceitar ordenação por validade, score e risco.
6. THE Tela_Licencas SHALL exibir os filtros órgão regulador, país de destino e empresa como Combo_Referencia, os filtros de validade como Campo_Data, e os filtros tipo, status e risco como seleção com os valores do Contrato_DTO.
7. THE Tela_Licencas SHALL exibir em cada linha as ações Ver detalhe, Renovar e Validar, habilitando cada ação conforme a permissão do usuário.
8. WHEN o usuário aciona "Limpar", THE Tela_Licencas SHALL recarregar KPIs, painel e lista sem filtros.
9. FOR ALL conjuntos de filtros, a soma das licenças por Status_Efetivo_Licenca SHALL ser igual ao total de licenças devolvido (invariante).
10. THE Tela_Licencas SHALL destacar visualmente as linhas de licenças vencidas e de risco `ALTO` ou `CRITICO`.

### Requirement 11: Nova Licença (cadastro)

**User Story:** Como analista de compliance, quero cadastrar uma licença com dados gerais e vínculos, para controlar as autorizações exigidas pela operação.

#### Acceptance Criteria

1. WHEN o usuário aciona "Nova Licença", THE Tela_Licencas SHALL abrir o diálogo com as abas Dados Gerais e Vinculações.
2. THE Tela_Licencas SHALL apresentar na aba Dados Gerais o número da licença (gerado e somente leitura), o número oficial no órgão, tipo*, empresa*, produto*, país de destino*, órgão regulador*, data de emissão, data de validade e responsável, em grade de 2 colunas em tela larga e 1 coluna em tela estreita.
3. THE Tela_Licencas SHALL apresentar na aba Vinculações os campos exportação vinculada, código do produto e contrato vinculado.
4. THE Tela_Licencas SHALL apresentar empresa, produto, país de destino, órgão regulador, responsável, exportação vinculada e contrato vinculado como Combo_Referencia alimentado pelos cadastros reais de clientes e empresas, produtos, países, órgãos reguladores (Servico_Referencias), usuários do Tenant, exportações e contratos.
5. WHEN o usuário seleciona o produto, THE Tela_Licencas SHALL preencher o código do produto com o código do cadastro de produtos e manter o campo somente leitura.
6. WHEN o usuário seleciona a exportação vinculada, THE Tela_Licencas SHALL preencher produto, empresa e país de destino com os valores da exportação e manter os campos somente leitura, e THE Servico_Licencas SHALL rejeitar valores divergentes com HTTP 422.
7. THE Servico_Licencas SHALL gerar o número da licença no formato `LIC-AAAA-NNNNN` por sequência atômica por Tenant e ano, no padrão de `certificate_number_sequence`, e THE Frontend_EIP SHALL remover a geração por `Math.random()`.
8. FOR ALL licenças criadas em paralelo no mesmo Tenant e ano, THE Servico_Licencas SHALL gerar números de licença distintos (unicidade).
9. IF a data de validade é anterior à data de emissão, THEN THE Servico_Licencas SHALL responder HTTP 422 indicando o campo `expiryDate`.
10. IF o número oficial já existe para o mesmo órgão no Tenant, THEN THE Servico_Licencas SHALL responder HTTP 409 com a mensagem "Número oficial já cadastrado para o órgão".
11. THE Servico_Licencas SHALL estender a tabela `licenca` por migration a partir de V60 com número oficial, `empresa_id`, `product_id`, código do produto, país de destino, `orgao_regulador_id`, `responsavel_id`, `export_id`, identificador de contrato, observações, score de compliance, data do cálculo do score, risco, status oficial lido do órgão, data da última sincronização, `updated_at`, `created_by` e `updated_by`, todas anuláveis, preservando as linhas existentes.
12. THE Servico_Licencas SHALL estender o vocabulário de status da licença para `ATIVA`, `PENDENTE`, `EM_RENOVACAO`, `SUSPENSA`, `VENCIDA` e `CANCELADA`, e THE Frontend_EIP SHALL usar os mesmos valores.
13. THE Servico_Licencas SHALL estender o vocabulário de tipo para `EXPORTACAO`, `REGISTRO_ESPECIAL`, `SANITARIA`, `FITOSSANITARIA`, `AMBIENTAL`, `PRODUTOS_CONTROLADOS` e `OUTRAS`.
14. WHEN o usuário salva a licença com sucesso, THE Servico_Licencas SHALL calcular o score e as verificações (Requisito 16), registrar o evento "Cadastro da Licença" na Timeline_Licenca e publicar o evento de auditoria, e THE Tela_Licencas SHALL exibir a confirmação e abrir o detalhe.
15. THE Servico_Licencas SHALL controlar edições concorrentes por `version` e responder HTTP 409 quando o `version` enviado difere do persistido.
16. IF o usuário não tem a permissão `compliance/licencas` `create`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_Licencas SHALL ocultar "Nova Licença".

### Requirement 12: Detalhe da licença

**User Story:** Como analista de compliance, quero o detalhe da licença em abas, para ver dados, validações, exigências, restrições, planos de ação e histórico.

#### Acceptance Criteria

1. WHEN o usuário abre o detalhe de uma licença, THE Servico_Licencas SHALL devolver as abas Dados Gerais, Validações, Exigências por País, Restrições, Planos de Ação, Timeline e Documentos e IA.
2. THE Servico_Licencas SHALL devolver na aba Dados Gerais todos os campos do cadastro, com nome e identificador de cada cadastro referenciado, o Status_Efetivo_Licenca, o score, o risco e a data do cálculo.
3. THE Servico_Licencas SHALL devolver na aba Validações o resultado persistido de cada verificação do Requisito 16, com tipo da verificação, status (`CONFORME`, `NAO_CONFORME`, `PENDENTE`, `EM_ANALISE`), pontuação de risco, data, autor e observações.
4. THE Servico_Licencas SHALL devolver na aba Exigências por País as linhas de `certificate_requirement` do país de destino e do prefixo de NCM do produto, com certificado exigido, nível, órgão emissor, prazo estimado e validade, e, para cada exigência `OBRIGATORIO`, o certificado vigente correspondente em `export_certificate` ou a indicação "Ausente".
5. WHERE o país ou o NCM do produto não tem exigência cadastrada, THE Servico_Licencas SHALL devolver Sem_Dados com o motivo "Sem exigência cadastrada", em lugar de exigências inventadas.
6. THE Servico_Licencas SHALL devolver na aba Restrições as Restricao_Regulatoria vigentes do país e do produto da licença.
7. THE Servico_Licencas SHALL permitir, na aba Planos de Ação, criar, editar e concluir planos com título*, descrição, responsável* (Combo_Referencia de usuários), prazo* (Campo_Data), prioridade (`BAIXA`, `MEDIA`, `ALTA`, `CRITICA`), status (`ABERTO`, `EM_ANDAMENTO`, `CONCLUIDO`, `CANCELADO`) e evidências anexadas pelo Requisito 22.
8. THE Servico_Licencas SHALL devolver na aba Timeline os eventos da Timeline_Licenca em ordem decrescente de data, com evento, data e hora, usuário, origem (`EIP` ou nome do órgão) e detalhes, paginados com tamanho padrão de 50.
9. THE Servico_Licencas SHALL registrar na Timeline_Licenca cada cadastro, edição, renovação, suspensão, cancelamento, validação, sincronização, anexo e mudança de plano de ação, sem permitir edição ou exclusão de eventos.
10. THE Servico_Licencas SHALL devolver na aba Documentos e IA a lista de documentos anexados e o resumo de IA com `model`, `generatedAt` e `cached`.
11. IF o identificador da licença pertence a outro Tenant ou não existe, THEN THE Backend_EIP SHALL responder HTTP 404.
12. WHEN o Servico_Licencas devolve lista vazia para uma aba, THE Tela_Licencas SHALL exibir o estado vazio da aba, sem registros fixos.

### Requirement 13: Renovar, suspender e cancelar licença

**User Story:** Como analista de compliance, quero renovar uma licença, para manter a operação autorizada.

#### Acceptance Criteria

1. WHEN o usuário aciona "Renovar" em uma licença, THE Tela_Licencas SHALL abrir o diálogo com a nova data de validade (Campo_Data) e o número oficial da renovação opcional.
2. IF a nova data de validade não é posterior à data de validade atual, THEN THE Servico_Licencas SHALL responder HTTP 422 com a mensagem "Nova validade deve ser posterior à atual".
3. WHEN a renovação é concluída, THE Servico_Licencas SHALL atualizar a validade, recalcular o score e as verificações, registrar "Licença renovada" na Timeline_Licenca e publicar o evento de auditoria.
4. IF a licença está `CANCELADA`, THEN THE Servico_Licencas SHALL responder HTTP 409 com a mensagem "Licença cancelada não pode ser renovada".
5. THE Servico_Licencas SHALL permitir suspender e cancelar licença com motivo obrigatório, e registrar o motivo na Timeline_Licenca.
6. IF o usuário não tem a permissão `compliance/licencas` `edit`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_Licencas SHALL ocultar ou desabilitar "Renovar".

### Requirement 14: Validar licença e Validar Exportação

**User Story:** Como analista de compliance, quero validar uma licença e uma exportação, para saber se a operação pode prosseguir.

#### Acceptance Criteria

1. WHEN o usuário aciona "Validar" em uma licença, THE Servico_Licencas SHALL executar as verificações do Requisito 16 pelo Motor_Compliance, persistir os resultados, atualizar score e risco e devolver o detalhe atualizado.
2. WHEN o usuário aciona "Validar Exportação", THE Tela_Licencas SHALL abrir o diálogo com a exportação como Combo_Referencia obrigatório.
3. WHEN o usuário confirma a validação de exportação, THE Servico_Licencas SHALL devolver `score`, a lista de pendências (`issues`) com tipo, descrição e referência de origem, e `canProceed`, calculados pelo Motor_Compliance a partir das licenças vinculadas à exportação, dos certificados exigidos por país e NCM, das restrições vigentes e do status da DU-E.
4. THE Motor_Compliance SHALL definir `canProceed` como verdadeiro somente quando a exportação não atende a nenhuma regra de bloqueio do Requisito 18.
5. THE Servico_Licencas SHALL devolver cada pendência com o identificador do registro de origem (licença, certificado, restrição ou DU-E), para que a tela abra o registro.
6. THE Servico_Licencas SHALL manter a validação de exportação sem escrita em órgão regulador e sem alteração na exportação.
7. IF a exportação informada pertence a outro Tenant ou não existe, THEN THE Backend_EIP SHALL responder HTTP 404.
8. IF o usuário não tem a permissão `compliance/licencas` `validate`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_Licencas SHALL ocultar ou desabilitar "Validar" e "Validar Exportação".
9. THE Servico_Licencas SHALL registrar cada validação no log de auditoria com usuário, Tenant e a exportação ou licença validada.
10. FOR ALL exportações e datas de consulta iguais, THE Servico_Licencas SHALL devolver `score`, `issues` e `canProceed` iguais (determinismo).

### Requirement 15: Cálculo determinístico de status, KPIs, score e risco

**User Story:** Como gestor de compliance, quero números calculados por regra fixa, para confiar nos KPIs e nos alertas.

#### Acceptance Criteria

1. THE Motor_Compliance SHALL calcular o Status_Efetivo_Licenca na data de consulta: `VENCIDA` quando o status persistido é `ATIVA`, `PENDENTE` ou `EM_RENOVACAO`, a data de validade existe e é anterior à data de consulta; caso contrário, o status persistido.
2. THE Motor_Compliance SHALL calcular Licenças Ativas como a quantidade de licenças com Status_Efetivo_Licenca `ATIVA`, e Vencidas como a quantidade com `VENCIDA`.
3. THE Motor_Compliance SHALL calcular Vencendo em 30 dias como a quantidade de licenças com Status_Efetivo_Licenca `ATIVA` e data de validade entre a data de consulta e a data de consulta mais 30 dias, com os dois limites incluídos.
4. THE Motor_Compliance SHALL calcular Não Conformidades como a quantidade de verificações mais recentes, uma por tipo e por licença, com status `NAO_CONFORME`, em licenças com Status_Efetivo_Licenca diferente de `CANCELADA`.
5. THE Motor_Compliance SHALL calcular Score Compliance Médio como a média aritmética, em uma casa decimal, dos scores persistidos das licenças com Status_Efetivo_Licenca `ATIVA` ou `EM_RENOVACAO` e score calculado, e SHALL devolver Sem_Dados quando nenhuma licença tem score.
6. THE Motor_Compliance SHALL calcular o score da licença, de 0 a 100, como o arredondamento de 100 multiplicado pela soma dos pesos das verificações `CONFORME` dividida pela soma dos pesos das verificações aplicáveis, com os pesos e a aplicabilidade de cada verificação definidos no Contrato_DTO.
7. THE Motor_Compliance SHALL derivar o risco do score: `MUITO_BAIXO` para 90 a 100, `BAIXO` para 75 a 89, `MEDIO` para 60 a 74, `ALTO` para 40 a 59 e `CRITICO` para 0 a 39, e SHALL elevar o risco para `CRITICO` quando o Status_Efetivo_Licenca é `VENCIDA`, `SUSPENSA` ou `CANCELADA`.
8. WHERE a licença não tem verificação calculada, THE Motor_Compliance SHALL devolver Sem_Dados para score e risco, em lugar de um valor padrão.
9. FOR ALL licenças e datas de consulta, THE Motor_Compliance SHALL produzir Status_Efetivo_Licenca, score e risco iguais para entradas iguais (determinismo).
10. FOR ALL conjuntos de licenças, a soma das quantidades por Status_Efetivo_Licenca SHALL ser igual ao total de licenças (invariante).
11. FOR ALL licenças, avançar a data de consulta SHALL manter ou aumentar a quantidade de licenças com Status_Efetivo_Licenca `VENCIDA` (metamórfica).
12. THE Motor_Compliance SHALL reaproveitar a regra de vigência de `export_certificate.expiry_date` do Modulo_Customs para definir "certificado vigente", por meio de uma porta `api` do módulo `customs`.

### Requirement 16: Verificações de compliance da licença

**User Story:** Como analista de compliance, quero verificações automáticas e explicáveis, para entender por que uma licença está conforme ou não.

#### Acceptance Criteria

1. THE Motor_Compliance SHALL executar, por licença, as verificações: Documentação Completa (existência de ao menos um documento anexado), Validade (data de validade posterior à data de consulta), Dados Obrigatórios (empresa, produto, país, órgão, emissão e validade preenchidos), Exigências do País (cada certificado `OBRIGATORIO` do país e do NCM tem certificado vigente), Restrições (ausência de Restricao_Regulatoria vigente com severidade `ALTA` ou `CRITICA` para o país e o produto) e Status Oficial (status oficial lido do órgão, quando existe, compatível com o status da licença).
2. WHERE o órgão da licença não tem integração configurada, THE Motor_Compliance SHALL marcar a verificação Status Oficial como `PENDENTE` e não aplicável.
3. THE Motor_Compliance SHALL devolver, em cada verificação, o identificador e o tipo dos registros de origem usados, para que a tela abra os registros.
4. WHEN a licença, um certificado vinculado, uma restrição do país e do produto ou o status oficial muda, THE Servico_Licencas SHALL refletir o resultado recalculado na próxima leitura, sem cache com validade maior que 60 segundos.
5. WHEN uma verificação muda de status, THE Servico_Licencas SHALL registrar o evento na Timeline_Licenca com o status anterior e o novo.
6. THE Servico_Licencas SHALL devolver a pontuação de risco de cada verificação como número inteiro de 0 a 100 definido no Contrato_DTO, sem pontuação gerada pelo Servico_IA.

### Requirement 17: Sincronizar licenças (somente leitura)

**User Story:** Como analista de compliance, quero sincronizar o status das licenças com os órgãos, para conferir a situação oficial sem digitar dados de órgãos.

#### Acceptance Criteria

1. WHEN o usuário aciona "Sincronizar", THE Servico_Licencas SHALL consultar, pelo Gateway_Regulatorio e somente por leitura (HTTP GET), o status oficial de cada licença cujo órgão regulador tem integração disponível e que tem número oficial informado.
2. THE Servico_Licencas SHALL consultar licenças do tipo LPCO (Siscomex e MAPA/Vigiagro) por `LpcoLookupApi`, e SHALL manter o BACEN fora da sincronização de licenças, por não emitir licenças.
3. THE Servico_Licencas SHALL guardar o status oficial lido, a fonte, o ambiente e a data e hora da consulta na licença, sem alterar o status persistido da licença.
4. WHERE o órgão da licença é ANVISA ou outro órgão sem fonte real integrada, THE Servico_Licencas SHALL devolver Sem_Dados com o motivo "Órgão sem integração", sem inventar status.
5. IF a credencial do Siscomex não está configurada, THEN THE Servico_Licencas SHALL devolver o estado "Não configurado", manter o último status oficial registrado com a sua data e manter as demais ações da tela disponíveis.
6. IF o órgão está indisponível ou recusa a consulta, THEN THE Servico_Licencas SHALL devolver o código de erro estável do Gateway_Regulatorio e preservar o último status oficial registrado.
7. THE Servico_Licencas SHALL aplicar o limite de uma consulta por licença a cada 5 minutos por Tenant, reaproveitando o último resultado dentro do intervalo.
8. WHEN a sincronização termina, THE Servico_Licencas SHALL devolver um resumo com a quantidade de licenças consultadas, atualizadas, sem integração e com falha, e THE Tela_Licencas SHALL exibi-lo e recarregar KPIs e lista.
9. WHEN o status oficial lido diverge do Status_Efetivo_Licenca, THE Servico_Licencas SHALL registrar a divergência na Timeline_Licenca e na verificação Status Oficial, sem alterar o status persistido automaticamente.
10. THE Tela_Licencas SHALL exibir o rótulo "Fonte: Siscomex" ou "Fonte: MAPA" com a data da consulta ao lado de cada status oficial.
11. THE Backend_EIP SHALL manter segredos, tokens e JWT fora de respostas, logs e mensagens de erro.

### Requirement 18: Exportações bloqueadas

**User Story:** Como gestor de compliance, quero saber quais exportações estão bloqueadas e por quê, para agir antes do embarque.

#### Acceptance Criteria

1. THE Motor_Compliance SHALL classificar uma exportação não concluída como Exportacao_Bloqueada quando ao menos uma das regras ocorre: existe Restricao_Regulatoria vigente do tipo `EMBARGO` ou `PROIBICAO` para o país de destino e o produto da exportação; existe licença vinculada à exportação com Status_Efetivo_Licenca `VENCIDA`, `SUSPENSA` ou `CANCELADA`; ou existe exigência `OBRIGATORIO` do país e do NCM sem certificado vigente vinculado à exportação.
2. THE Servico_Licencas SHALL devolver o KPI Exportações Bloqueadas como a quantidade de Exportacao_Bloqueada e a lista com a exportação e os motivos de bloqueio, cada motivo com o registro de origem.
3. WHEN o usuário seleciona o KPI Exportações Bloqueadas, THE Tela_Licencas SHALL exibir a lista de exportações bloqueadas com os motivos.
4. THE Servico_Licencas SHALL calcular as exportações bloqueadas pela mesma regra usada em "Validar Exportação" (`canProceed` falso se e somente se a exportação é Exportacao_Bloqueada).
5. WHERE o Tenant não tem exportação, THE Servico_Licencas SHALL devolver zero e a lista vazia.
6. THE Backend_EIP SHALL expor ao dashboard principal e à Tela_Embarques o indicador de exportação bloqueada pelo mesmo caminho de cálculo, por meio de uma nova porta `api` do módulo `compliance`, sem alterar o significado de `ComplianceAlertCountPort`.

### Requirement 19: Exportar PDF de licenças

**User Story:** Como gestor de compliance, quero exportar o PDF de licenças, para compartilhar o relatório com auditoria e diretoria.

#### Acceptance Criteria

1. WHEN o usuário aciona "Exportar PDF", THE Servico_Licencas SHALL gerar o PDF no servidor com o nome do Tenant, a data e hora da geração, os filtros aplicados, os KPIs, o painel de restrições e a lista completa do conjunto filtrado.
2. THE Servico_Licencas SHALL gerar o PDF com datas `dd/MM/aaaa`, números no formato pt-BR e os mesmos valores de status, score e risco exibidos na Tela_Licencas.
3. THE Servico_Licencas SHALL registrar cada exportação no log de auditoria com usuário, Tenant e filtros.
4. WHILE o PDF está sendo gerado, THE Tela_Licencas SHALL exibir o indicador de carregamento e desabilitar "Exportar PDF".
5. IF o usuário não tem a permissão `compliance/licencas` `export`, THEN THE Backend_EIP SHALL responder HTTP 403 e THE Tela_Licencas SHALL ocultar "Exportar PDF".

### Requirement 20: Eliminação de mocks e ativação dos serviços reais

**User Story:** Como gestor de exportação, quero que as três telas usem somente serviços reais, para que nenhum dado fictício apareça em produção.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL ligar a Tela_Navios, a Tela_Containers e a Tela_Licencas apenas a serviços HTTP que consomem o Backend_EIP.
2. THE Frontend_EIP SHALL remover `NaviosMockService`, `ContainersMockService` e `LicencasMockService` e as importações deles nas três telas, nos diálogos e nos detalhes.
3. THE Frontend_EIP SHALL fornecer os serviços HTTP reais em produção sem depender de flag de ambiente.
4. WHEN uma chamada ao Backend_EIP falha, THE Frontend_EIP SHALL exibir a mensagem de erro em pt-BR com o `correlationId` do envelope padrão e manter a tela sem dados fictícios.
5. WHEN o Backend_EIP responde lista vazia, THE Frontend_EIP SHALL exibir o estado vazio da tela.
6. THE Frontend_EIP SHALL remover das três telas `Math.random`, atrasos simulados com `delay`, listas fixas de registros e textos fixos de IA.
7. WHEN a verificação de qualidade do Frontend_EIP é executada, THE Frontend_EIP SHALL falhar a verificação se encontrar `Math.random`, `console.log("Mock` ou importação de `*MockService` nos arquivos da Tela_Navios, da Tela_Containers e da Tela_Licencas.
8. THE Backend_EIP SHALL registrar as telas `logistica/navios`, `logistica/containers` e `compliance/licencas` e as ações `view`, `create`, `edit`, `delete`, `export` e `validate` no catálogo RBAC e em `docs/rbac-guia-permissoes.md`, e THE Frontend_EIP SHALL usar essas permissões nas três telas.
9. THE Backend_EIP SHALL migrar as concessões existentes de `compliance/painel` para as ações equivalentes de `compliance/licencas` sem remover o acesso dos perfis que já têm permissão.

### Requirement 21: Contrato de DTOs e migrations

**User Story:** Como desenvolvedor, quero um contrato único entre backend e frontend, para que os campos tenham o mesmo nome nos dois lados.

#### Acceptance Criteria

1. THE Backend_EIP SHALL publicar um Contrato_DTO por tela em `docs/navios-contract.md`, `docs/containers-contract.md` e `docs/licencas-contract.md`, no padrão de `docs/embarques-contract.md`.
2. THE Contrato_DTO SHALL listar cada endpoint com caminho, método, ação de RBAC, parâmetros, DTO de entrada, DTO de saída, vocabulários, fórmulas e pesos.
3. THE Backend_EIP SHALL nomear cada campo de DTO exatamente como o campo correspondente do Tipo_TS, em camelCase.
4. THE Frontend_EIP SHALL declarar um Tipo_TS por DTO em `src/types/` e SHALL alinhar `navios.ts`, `containers.ts` e `licencas.ts` ao Contrato_DTO, incluindo os nomes de campo e os valores de vocabulário.
5. THE Backend_EIP SHALL criar o esquema novo por migrations Flyway numeradas a partir de V60, sem editar migrations já aplicadas (V1 a V59).
6. THE Backend_EIP SHALL criar cada tabela nova com `organization_id`, RLS `ENABLE` e `FORCE` e a política de isolamento no padrão de V9 e V48, e conceder às tabelas novas os mesmos grants do papel `eip_app` usados em V54 e V55.
7. THE Backend_EIP SHALL criar tabelas novas apenas para o que não existe (restrição regulatória, verificação de licença, plano de ação, evidência do plano de ação, documento da licença, evento da Timeline_Licenca, sequência do número da licença, cache de consulta oficial e insight de IA de navio, container e licença) e SHALL reaproveitar `navio`, `container`, `licenca`, `embarque` e `certificate_requirement`.
8. THE Backend_EIP SHALL criar o catálogo `orgao_regulador` como dado de referência global somente leitura (sigla, nome, país, tipo) com órgãos federais reais, permitir órgãos adicionais por Tenant e expor o catálogo em `/bff/referencias/orgaos-reguladores` no formato `RefOption`.
9. THE Backend_EIP SHALL migrar o texto livre existente em `licenca.orgao` para `orgao_regulador_id` por correspondência exata com a sigla ou o nome do catálogo, e SHALL manter o texto original em coluna de legado quando não há correspondência.
10. FOR ALL DTOs do Contrato_DTO, serializar para JSON e desserializar SHALL produzir um objeto equivalente (propriedade de ida e volta).
11. THE Backend_EIP SHALL incluir testes de snapshot de contrato de chaves JSON backend × frontend para os DTOs das três telas, no padrão de `portos-keys.contract.spec.ts` e `PortoDtoKeysContractTest`.
12. WHEN um endpoint recebe corpo com campo obrigatório ausente ou inválido, THE Backend_EIP SHALL responder HTTP 422 com o envelope `{code,message,correlationId,errors}` e a lista de campos inválidos, reaproveitando `LogisticsException` e seu handler no módulo `logistics` e um handler equivalente no módulo `compliance`.
13. WHEN dois usuários editam o mesmo registro e o `version` enviado difere do persistido, THE Backend_EIP SHALL responder HTTP 409.
14. THE Backend_EIP SHALL fornecer dados de desenvolvimento somente em migrations de perfil `dev`, e as migrations de produção SHALL ficar sem dados de exemplo.

### Requirement 22: Arquivos, OCR e documentos na GCP

**User Story:** Como analista de compliance, quero anexar documentos à licença e ao container e extrair os dados por OCR, para reduzir digitação.

#### Acceptance Criteria

1. WHEN o usuário anexa um arquivo a uma licença, a um plano de ação ou a um container, THE Servico_Armazenamento SHALL gravar o arquivo no bucket GCS do Tenant com a chave canônica de `buildKey`.
2. THE Backend_EIP SHALL aceitar arquivos PDF, PNG e JPEG de até 15 MB.
3. IF o arquivo excede 15 MB ou tem tipo diferente de PDF, PNG e JPEG, THEN THE Backend_EIP SHALL responder HTTP 422 com a causa.
4. WHEN o arquivo de uma licença é gravado, THE Servico_OCR SHALL extrair número oficial, órgão, produto, país, data de emissão e data de validade, e devolver sugestões `{campo, valorAtual, valorSugerido, confianca}`.
5. THE Servico_Licencas SHALL aplicar uma sugestão do OCR apenas por ação explícita do usuário.
6. WHEN o OCR devolve órgão, produto, país ou empresa sem correspondência no cadastro, THE Servico_Licencas SHALL registrá-lo como discrepância e manter o campo sem alteração.
7. WHEN o OCR devolve data em formato inválido ou o campo não consta do documento, THE Servico_Licencas SHALL devolver o campo sem sugestão, em lugar de inferir valor.
8. WHEN o usuário solicita o download, THE Servico_Armazenamento SHALL devolver uma URL assinada de curta duração.
9. THE Backend_EIP SHALL registrar cada anexo e cada aplicação de sugestão na Timeline_Licenca (licença) ou no Historico_Alteracoes (container).
10. IF o Servico_OCR falha ou a franquia de IA está esgotada, THEN THE Backend_EIP SHALL manter o arquivo gravado e informar que a extração não foi feita.
11. THE Backend_EIP SHALL medir cada chamada de OCR na franquia de IA do Tenant.

### Requirement 23: Combos de dados existentes em outras telas

**User Story:** Como usuário, quero escolher os dados de cadastro em listas com busca, para evitar erros de digitação e divergência entre telas.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL apresentar como Combo_Referencia, nas três telas, todo campo que representa país, porto, cliente ou empresa, shipper, consignee, produto ou commodity, navio, bandeira, transportadora ou operador, embarque, exportação, contrato, bill of lading, órgão regulador, responsável (usuário), moeda ou unidade de cadastro.
2. THE Frontend_EIP SHALL alimentar cada Combo_Referencia a partir do cadastro real: países, portos, moedas e unidades pelo Servico_Referencias; órgãos reguladores por `/bff/referencias/orgaos-reguladores`; clientes e empresas pelo cadastro de clientes; produtos pelo cadastro de produtos; navios e transportadoras pelo `LogisticsRegistrosHttpService`; embarques, exportações, contratos e bill of lading pelos endpoints de leitura definidos no Contrato_DTO; usuários pelo cadastro de usuários do Tenant.
3. WHEN o usuário digita em um Combo_Referencia, THE Frontend_EIP SHALL filtrar as opções por nome ou código, sem diferenciar maiúsculas, minúsculas e acentos.
4. IF o texto digitado não corresponde a nenhuma opção ao sair do campo, THEN THE Frontend_EIP SHALL limpar o campo e exibir "Selecione um item da lista".
5. THE Backend_EIP SHALL validar cada identificador de cadastro recebido contra o Tenant e responder HTTP 422 quando o identificador não existe.
6. THE Backend_EIP SHALL devolver nos DTOs de leitura o identificador e o nome de cada cadastro referenciado, para que a tela exiba o nome sem consulta adicional.
7. WHERE o cadastro de origem não tem endpoint de leitura de combo, THE Backend_EIP SHALL expor um endpoint de leitura com `value`, `nome` e `codigo`, no formato de `RefOption`.
8. THE Frontend_EIP SHALL carregar cada lista de combo uma vez por sessão de tela e reaproveitar a lista nas abas e nos diálogos.
9. THE Frontend_EIP SHALL aplicar `ref-autocomplete` aos campos de bandeira, operador, navio, shipper, consignee, commodity, empresa, produto, país de destino e órgão que hoje são texto livre em `novo-navio-dialog`, `novo-container-dialog` e `licenca-dialog`.
10. WHERE o cadastro de origem tem mais de 500 itens, THE Frontend_EIP SHALL buscar as opções no servidor por termo, com limite de 50 resultados por consulta.

### Requirement 24: Máscaras, validadores e datas

**User Story:** Como usuário, quero máscara e validação nos campos de documento e contato e datas no calendário ou digitadas, para registrar apenas valores válidos com rapidez.

#### Acceptance Criteria

1. THE Frontend_EIP SHALL aplicar `InputMaskDirective` e o validador de `br-document.validators.ts` a todo campo de CPF, CNPJ e telefone das três telas, incluindo os de empresa, shipper, consignee e responsável que apareçam em formulário ou detalhe editável.
2. WHEN o usuário digita um CNPJ, THE Campo_Mascarado SHALL formatar o valor como `00.000.000/0000-00`; WHEN digita um CPF, SHALL formatar como `000.000.000-00`; WHEN digita um telefone, SHALL formatar como `(00) 0000-0000` ou `(00) 00000-0000`.
3. IF o CPF ou o CNPJ não tem o tamanho correto, repete um único dígito ou falha nos dígitos verificadores, THEN THE Frontend_EIP SHALL marcar o campo como inválido e exibir "CPF inválido" ou "CNPJ inválido".
4. IF o telefone não tem 10 ou 11 dígitos, THEN THE Frontend_EIP SHALL marcar o campo como inválido e exibir "Telefone inválido".
5. THE Backend_EIP SHALL repetir a validação de CPF, CNPJ e telefone, responder HTTP 422 quando o valor é inválido e persistir esses valores apenas com dígitos.
6. FOR ALL strings de dígitos válidas, aplicar a máscara e depois remover a máscara SHALL produzir a string de dígitos original (propriedade de ida e volta).
7. FOR ALL strings de dígitos, aplicar a máscara duas vezes SHALL produzir o mesmo resultado que aplicar uma vez (idempotência).
8. THE Frontend_EIP SHALL apresentar todo campo de data das três telas como Campo_Data, incluindo os filtros de validade, as datas de emissão, validade, prazo do plano de ação, início e fim da restrição, e as datas de gate-in, embarque, descarga, gate-out e devolução do container.
9. WHEN o usuário clica no Campo_Data ou no ícone de calendário, THE Campo_Data SHALL abrir o calendário.
10. WHEN o usuário digita no Campo_Data, THE Campo_Data SHALL aceitar o formato `dd/MM/aaaa` e atualizar o valor do formulário.
11. IF o texto digitado não é uma data de calendário válida (por exemplo 31/02/2025), THEN THE Campo_Data SHALL marcar o campo como inválido e exibir "Data inválida".
12. THE Frontend_EIP SHALL enviar datas ao Backend_EIP no formato ISO `aaaa-MM-dd` e exibi-las no formato `dd/MM/aaaa`, sem deslocamento de fuso horário, e SHALL usar o locale `pt-BR` no calendário, com semana iniciando no domingo.
13. FOR ALL datas válidas, formatar para `dd/MM/aaaa` e interpretar o texto SHALL produzir a data original (propriedade de ida e volta).

### Requirement 25: Integrações regulatórias (somente leitura)

**User Story:** Como analista de compliance, quero ver o status oficial de DU-E, LPCO e câmbio, para conferir a operação sem digitar dados de órgãos.

#### Acceptance Criteria

1. THE Backend_EIP SHALL acessar Siscomex, MAPA/Vigiagro e BACEN somente por operações de leitura (HTTP GET) no Gateway_Regulatorio.
2. THE Backend_EIP SHALL manter sem escrita, envio ou registro em órgão regulador toda operação das três telas.
3. WHEN uma licença ou exportação tem DU-E vinculada, THE Servico_Licencas SHALL consultar a DU-E por `DueLookupApi` e o LPCO vinculado por `LpcoLookupApi`, e devolver o status oficial, a data da consulta e o ambiente, os mesmos valores exibidos pelo Modulo_Customs e pela Tela_Embarques para a mesma DU-E.
4. WHERE a validação de exportação precisa converter valor monetário, THE Servico_Licencas SHALL usar a cotação PTAX lida por `PtaxLookupApi`, com a data da cotação.
5. WHERE o órgão não tem fonte real integrada (por exemplo ANVISA), THE Backend_EIP SHALL devolver Sem_Dados com o motivo "Órgão sem integração" e a Tela_Licencas SHALL exibi-lo.
6. THE Backend_EIP SHALL aplicar limite de uma consulta por DU-E ou licença a cada 5 minutos por Tenant, reaproveitando o último resultado dentro do intervalo, e persistir o último resultado no cache regulatório com data da consulta.
7. THE Backend_EIP SHALL deixar sem integração, nesta entrega, o rastreamento de navios (AIS) e a fonte externa de demurrage, e a Tela_Navios e a Tela_Containers SHALL exibir Sem_Dados nos indicadores que dependeriam delas.
8. THE Backend_EIP SHALL manter segredos, tokens e JWT fora de respostas, logs e mensagens de erro.

### Requirement 26: Regras de IA e determinismo

**User Story:** Como gestor, quero que a IA apenas sugira e resuma, para confiar nos números e alertas exibidos.

#### Acceptance Criteria

1. THE Motor_Indicadores e THE Motor_Compliance SHALL calcular todo score, alerta, risco, status derivado, KPI, bloqueio e custo sem chamar o Servico_IA.
2. FOR ALL entradas iguais, THE Motor_Indicadores e THE Motor_Compliance SHALL produzir saídas iguais (determinismo).
3. THE Servico_IA SHALL gerar apenas texto de resumo e sugestões, a partir dos indicadores já calculados, reaproveitando `LogisticsAiService` nas telas de logística e a mesma estrutura de guarda e cache no módulo `compliance`.
4. THE Servico_IA SHALL receber instrução para responder "Sem informação" quando o dado necessário não está na entrada, em lugar de estimar.
5. THE Servico_IA SHALL receber instrução para citar normas apenas quando o texto da norma consta da entrada.
6. WHEN o texto devolvido contém número, data, código ou norma ausente da entrada, THE Backend_EIP SHALL descartar o trecho antes de devolvê-lo à tela.
7. THE Backend_EIP SHALL devolver em cada resposta de IA os campos `model`, `generatedAt` e `cached`, e cachear o resumo por hash dos dados de entrada.
8. THE Tela_Navios, THE Tela_Containers e THE Tela_Licencas SHALL exibir os campos de IA com o rótulo "Gerado por IA" e separá-los visualmente dos indicadores calculados.
9. THE Backend_EIP SHALL usar o provedor Vertex AI no profile `cloud` e remover o provedor mock dos caminhos das três telas.
10. THE Backend_EIP SHALL registrar cada chamada ao Servico_IA no ledger de uso de IA, com tarefa, tokens e resultado.
11. IF a franquia de IA do Tenant está esgotada ou o Servico_IA falha, THEN THE Backend_EIP SHALL devolver os indicadores calculados sem o texto de IA e informar o motivo.

### Requirement 27: Consistência entre telas

**User Story:** Como gestor, quero ver os mesmos números em todas as telas, para confiar na plataforma.

#### Acceptance Criteria

1. THE Backend_EIP SHALL calcular ETA, dias de atraso, status do tracking, score de risco e embarques ativos em um único componente (Motor_Indicadores), reutilizado por Servico_Navios, Servico_Containers, Embarques, Portos, Transportadoras e dashboard principal.
2. FOR ALL embarques, os campos número, status, ETA, ATA, dias de atraso e `containerCount` SHALL ser iguais na Tela_Navios (aba Embarques Vinculados), na Tela_Containers, na Tela_Embarques e nos detalhes de porto e de transportadora.
3. FOR ALL navios, a quantidade de embarques vinculados exibida na Tela_Navios SHALL ser igual à quantidade de embarques com o mesmo `navio_id` na Tela_Embarques.
4. FOR ALL containers com `embarque_id`, o navio, o booking e o BL exibidos na Tela_Containers SHALL ser iguais aos do embarque na Tela_Embarques e aos do bill of lading no Modulo_Customs.
5. WHEN o status de um embarque, container ou licença muda, THE Backend_EIP SHALL refletir a mudança em KPIs, listas, detalhes e dashboard principal na próxima leitura, sem cache com validade maior que 60 segundos.
6. WHEN o status de DU-E, RE, invoice, packing list, BL ou certificado muda no Modulo_Customs, THE Servico_Licencas SHALL devolver o status novo nas verificações, nas exigências por país e na validação de exportação na próxima leitura.
7. THE Servico_Licencas SHALL ler certificados e DU-E das tabelas do Modulo_Customs por porta `api`, sem copiar o conteúdo para tabelas do módulo `compliance`.
8. WHEN o cadastro de um navio, porto, transportadora, cliente, produto ou órgão é alterado, THE Backend_EIP SHALL devolver o nome novo em todos os DTOs que o referenciam, por identificador, sem cópia de texto.
9. THE Backend_EIP SHALL expor ao dashboard principal os indicadores de licenças vencidas, licenças vencendo em 30 dias, não conformidades e exportações bloqueadas pelo mesmo cálculo do Motor_Compliance (Requisito 15), e os containers em risco de demurrage pelo mesmo cálculo do Requisito 7.

### Requirement 28: Segurança, acesso e isolamento

**User Story:** Como administrador, quero acesso por perfil e isolamento por organização, para proteger os dados do Tenant.

#### Acceptance Criteria

1. THE Backend_EIP SHALL proteger cada endpoint novo com `@PreAuthorize("@rbac.can(tela, ação)")`, usando as telas `logistica/navios`, `logistica/containers` e `compliance/licencas` e as ações `view`, `create`, `edit`, `delete`, `export` e `validate`.
2. IF o usuário não tem a permissão exigida, THEN THE Backend_EIP SHALL responder HTTP 403.
3. THE Backend_EIP SHALL aplicar RLS por `organization_id` a toda consulta das três telas, incluindo agregações de KPI e consultas a outros módulos feitas por portas `api`.
4. IF um identificador pertence a outro Tenant, THEN THE Backend_EIP SHALL responder HTTP 404.
5. THE Backend_EIP SHALL validar toda entrada nos limites da API e usar consultas parametrizadas.
6. THE Backend_EIP SHALL registrar no log de auditoria as exportações (CSV e PDF), as validações, as sincronizações e as alterações de status, com usuário, Tenant e parâmetros.
7. THE Frontend_EIP SHALL ocultar ou desabilitar as ações "Rastrear Navio", "Novo Container", "Nova Licença", "Renovar", "Validar", "Sincronizar", "CSV" e "PDF" quando o usuário não tem a permissão correspondente.
8. THE Backend_EIP SHALL manter as dependências do módulo `logistics` e do módulo `compliance` restritas às portas `api` dos outros módulos (`customs`, `integration`, `reference`, `export`, `document`).

### Requirement 29: Qualidade e verificação

**User Story:** Como mantenedor, quero testes automatizados, para evitar regressões na entrega por tela.

#### Acceptance Criteria

1. THE Backend_EIP SHALL incluir testes de unidade do Motor_Indicadores e do Motor_Compliance para cada fórmula do Contrato_DTO, incluindo datas ausentes, divisão por zero, amostra vazia e limites de faixa (score 39/40, 59/60, 74/75, 89/90).
2. THE Backend_EIP SHALL incluir testes de propriedade para determinismo, invariante de soma por status, ida e volta de DTO, ida e volta e idempotência de máscara, ida e volta de data, unicidade do número da licença, validação de IMO e ISO 6346, e a propriedade metamórfica do custo de demurrage (Requisitos 1.8, 5.3, 7.15, 7.16, 10.9, 11.8, 15.9, 15.10, 15.11, 21.10, 24.6, 24.7, 24.13, 26.2).
3. THE Backend_EIP SHALL incluir testes de integração com PostgreSQL real que comprovem o isolamento por RLS entre dois Tenants nas tabelas novas e nas tabelas estendidas.
4. THE Backend_EIP SHALL incluir testes de arquitetura (ArchUnit) que mantenham as dependências dos módulos `logistics` e `compliance` dentro das portas `api` dos outros módulos.
5. THE Backend_EIP SHALL incluir testes de contrato dos clientes de Siscomex e MAPA com respostas gravadas, sem chamada a órgão real no pipeline.
6. THE Frontend_EIP SHALL incluir testes de componente para os formulários das três telas, cobrindo máscara, Campo_Data, Combo_Referencia e estados de carregamento, vazio e erro.
7. THE Frontend_EIP SHALL incluir testes de snapshot de chaves JSON backend × frontend (`navios-keys.contract.spec.ts`, `containers-keys.contract.spec.ts`, `licencas-keys.contract.spec.ts`).
8. WHEN um requisito de uma tela é entregue, THE Backend_EIP SHALL passar a suíte de testes e o build do Frontend_EIP SHALL concluir sem erro de tipo.
9. THE Backend_EIP SHALL testar a migração dos dados existentes (`licenca.orgao` para `orgao_regulador_id`, `embarque.eta_original`, status de container) com linhas pré-existentes, sem perda de linhas.
