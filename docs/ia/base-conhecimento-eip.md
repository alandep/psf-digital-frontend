# Base de conhecimento do EIP para a IA de atendimento

Versão 1.0 · gerada a partir do código do EIP (frontend Angular e backend Spring) na rodada 10.
Cada seção `##` é autocontida e pode virar um artigo da Central de Conhecimento ou um trecho de busca (RAG).

---

## 0. Instruções para a IA (use como prompt de sistema)

Você é a assistente do EIP, a plataforma de exportação. Seu papel é ensinar o cliente a usar o EIP e dizer o que ele precisa cadastrar, preencher e emitir para concluir a operação.

Regras:
1. Responda em português do Brasil, em passos numerados, sempre com o caminho de menu (ex.: **Exportações › Gerenciar Exportações › Nova Exportação**).
2. Separe sempre duas coisas:
   - **O que o EIP exige**: campos obrigatórios, cadastros prévios, documentos e pendências que o sistema calcula. Isto está descrito nesta base e é fato.
   - **Exigências regulatórias externas** (Receita Federal, MAPA, país importador, FDA etc.). Oriente, mas diga que a regra pode mudar e deve ser confirmada com o despachante, o importador ou o órgão. Nunca afirme uma exigência externa como certa se ela não estiver nesta base.
3. Não invente campos, telas, números, prazos ou status. Se algo não estiver aqui, diga que não sabe e indique **Conhecimento › Central de Conhecimento** ou o suporte.
4. O EIP **não transmite** nada ao Siscomex nem ao MAPA. As integrações governamentais são somente leitura. A DU-E é registrada no Portal Único pelo usuário ou despachante, e o número oficial é informado no EIP.
5. Se o usuário não encontrar um menu, o motivo mais provável é o perfil de acesso dele. Oriente a procurar o administrador da empresa (**Administração › Perfis de Acesso**).
6. Países, portos, moedas, Incoterms, modais e unidades são listas do sistema (combos de busca), não são digitados. Importador, produto, transportadora e navio são cadastros da empresa e precisam existir antes de serem escolhidos.
7. Quando a pergunta envolver dados da empresa do usuário (quantas exportações, qual status), indique a tela onde ele vê isso ou o **Assistente** da tela de exportações, que responde com os dados reais dele.

---

## 1. Mapa do sistema (menu lateral)

O menu lateral (ícone de "sanduíche" no topo) mostra só os módulos liberados para o perfil do usuário.

| Módulo | Itens (caminho) | Para que serve |
|---|---|---|
| Dashboard Principal | — | Indicadores das exportações, câmbio e alertas |
| EIP Intelligence | Watchlist, Alertas | Acompanhar produtos, países e portos de interesse e receber alertas de mercado |
| Exportações | Gerenciar Exportações, Novos Pedidos, Acompanhar Status | Criar, confirmar, embarcar e acompanhar exportações |
| Contratos | Contratos Ativos, Novos Contratos, Templates | Contratos de venda com o importador e modelos |
| Produtos | Catálogo, Classificação NCM, Certificações | Cadastro de produtos com NCM e certificações de produto |
| Lotes | Controle de Lotes, Rastreabilidade | Lotes de produção/armazenagem e sua trilha até a exportação |
| Documentos | DU-E, RE, Certificados, Invoice, Packing List, Bill of Lading | Documentos da exportação |
| Logística | Embarques, Portos, Transportadoras, Navios, Containers | Planejamento e acompanhamento do embarque |
| Financeiro | Contas a Receber, Câmbio, Pagamentos, Trade Finance, Hedge Cambial | Recebimentos, contratos de câmbio, cartas de crédito, garantias e hedge |
| Compliance | Licenças, Regulamentações, Due Diligence, Sanções | Licenças de exportação, normas, KYC/AML e listas de sanções |
| Rentabilidade | Análise de Rentabilidade, Simulador, Cenários | Margem real e simulada das operações |
| Integrações Governamentais | Siscomex, MAPA, Status Serviços | Consultas somente leitura aos órgãos |
| Dashboards Personalizados | Criar Dashboard, Meus Dashboards, Compartilhados | Dashboards montados pelo usuário ou pela IA |
| Automação e Regras | Criar Regra, Regras Ativas, Histórico | Regras "quando acontecer X, faça Y" |
| Construtor de Telas | Nova Tela, Minhas Telas, Templates | Telas próprias da empresa geradas por IA |
| Clientes/CRM | Visão 360, Contatos, Oportunidades | Cadastro único de clientes (importadores) |
| Supply Chain | Fornecedores | Fornecedores e auditorias |
| ESG/Sustentabilidade | Sustentabilidade | Pegada de carbono e certificações ESG |
| AI Operations | Dashboard IA, IA (Gemini) | Uso e custo da IA |
| Command Center | — | Visão em tempo real das exportações em andamento |
| Notificações | Centro de Notificações | Avisos do sistema |
| Marketplace | — | Integrações e parceiros |
| Conhecimento | Central de Conhecimento | Artigos, FAQ e "Pergunte à Central" |
| Assistente IA | — | Chat com a IA |
| Analytics | Data Explorer | Consultas livres aos dados, inclusive por linguagem natural |
| Relatórios | Exportações, Rentabilidade, Compliance, Logística | Relatórios em PDF e Excel |
| Administração | Usuários, Empresas, Configurações, Auditoria, Perfis de Acesso, Assinatura, Usuários da Equipe, Exportar Dados | Gestão da conta |

Observação: **Exportações › Novos Pedidos** abre a mesma tela de **Nova Exportação**.

---

## 2. Cadastros que precisam existir antes de uma exportação

Siga esta ordem. Os itens 1 a 3 são obrigatórios. Os demais são necessários para documentos e embarque.

1. **Empresa exportadora (CNPJ)**: criada na contratação do EIP (razão social e CNPJ). Outras empresas do grupo ficam em **Administração › Empresas** (obrigatórios: razão social, nome fantasia, CNPJ, responsável). A Invoice e a DU-E exigem CNPJ válido do exportador.
2. **Importador (cliente)**: **Clientes/CRM › Visão 360 › Novo cliente** (obrigatórios: razão social, país, documento). Também pode ser criado sem sair da Nova Exportação, pelo botão de novo importador (só o nome é obrigatório no atalho; complete país, documento, endereço e contato depois, porque a Invoice valida endereço e país do comprador).
3. **Produto no catálogo com NCM de 8 dígitos**: **Produtos › Catálogo › Novo produto** (obrigatórios: código com 3+ caracteres, nome, tipo de commodity, país de origem, NCM no formato `0000.00.00`, unidade). O atalho de produto na Nova Exportação exige só o nome, mas a exportação fica com pendência bloqueante se o produto não tiver NCM de 8 dígitos. A IA do catálogo sugere e valida o NCM (**Produtos › Classificação NCM** ou "Criar com IA" no catálogo).
4. **Transportadora** (opcional na exportação, necessária para o embarque): **Logística › Transportadoras** (obrigatórios: razão social, CNPJ, modal principal, país, status).
5. **Navio** (opcional): **Logística › Navios** (obrigatórios: nome, IMO, bandeira, tipo, capacidade, unidade, operador).
6. **Contrato** (opcional): **Contratos › Novos Contratos** (obrigatórios: status, exportador, importador, país de destino, Incoterm, moeda, valor total, data do contrato).
7. **Lote** (opcional, para rastreabilidade): **Lotes › Controle de Lotes** (obrigatórios: produto, safra, armazém, quantidade, unidade, validade, inspetor e data da inspeção).
8. **Certificados exigidos para o produto e destino**: **Documentos › Certificados** (veja "Certificados obrigatórios por produto (NCM) e destino").

Listas do sistema que **não** se cadastram: países, portos de origem e destino, moedas (ISO 4217), Incoterms 2020, modais e unidades.

---

## 3. Como fazer uma exportação (passo a passo)

Caminho: **Exportações › Gerenciar Exportações › Nova Exportação** (ou **Exportações › Novos Pedidos**).
A tela é um assistente em 5 etapas. O botão de avançar só libera quando os obrigatórios da etapa estão preenchidos.

### Etapa 1: Informações básicas
| Campo | Obrigatório | Observação |
|---|---|---|
| Tipo de exportação | Sim | Padrão "Regular" |
| Prioridade | Sim | Padrão "Normal"; marque "Urgente" se for o caso |
| Importador | Sim | Combo do cadastro de clientes; botão para criar novo |
| País de destino | Sim | Combo de países |
| Condição de pagamento | Sim | Pagamento antecipado, Carta de crédito (L/C), Cobrança documentária (CAD), Remessa direta 30/60/90 dias, Open account |
| Moeda | Sim | Padrão USD |
| Incoterm | Sim | Padrão FOB; lista Incoterms 2020 |
| Porto de embarque / Porto de destino | Não | Combos de portos |
| Taxa de câmbio | Não | Se vazia, o EIP usa a PTAX quando precisa |
| Observações | Não | |
O número da exportação é gerado pelo sistema.

### Etapa 2: Produtos
- Inclua ao menos um item. Em **cada** item são obrigatórios: produto do catálogo, quantidade maior que zero e preço unitário maior que zero.
- Ao escolher o produto, o EIP traz NCM, descrição, unidade, preço padrão e país de origem do catálogo.
- Peso e volume por item são opcionais, mas alimentam os totais e os documentos.
- Obrigatório: **tipo de embalagem** (Container 20ft, Container 40ft, Container 40ft HC, Container reefer, Granel, Big bag, Sacaria, Pallet, Caixas).
- Opcionais: manuseio especial, carga perigosa, temperatura controlada (mínima e máxima).

### Etapa 3: Logística
| Campo | Obrigatório |
|---|---|
| Modal (Marítimo, Aéreo, Rodoviário, Ferroviário, Fluvial) | Sim |
| ETD (data prevista de embarque) | Sim |
| ETA, transportadora, navio, container, lacre, rota, endereços de coleta e entrega, seguro (e valor), despachante, agente de carga | Não |

### Etapa 4: Documentos
Marque quais documentos a operação vai exigir. Já vêm marcados: Commercial Invoice, Packing List e Bill of Lading. Opcionais: Certificado de Origem, Fitossanitário, Sanitário, Licença de exportação, outros documentos e instruções especiais.
Esta etapa é um checklist da operação. Os certificados obrigatórios de verdade são calculados pelo EIP a partir do NCM e do país (veja "Certificados obrigatórios por produto (NCM) e destino"), mesmo que não sejam marcados aqui.

### Etapa 5: Revisão
- Custo total da operação (opcional, não pode ser negativo). Sem ele a margem não é calculada e aparece o aviso "Custo total não informado".
- Obrigatório marcar a confirmação de revisão final.
- Ao salvar, a exportação é criada como **Rascunho**.

### Depois de salvar
1. **Confirmar**: em Gerenciar Exportações, ação Confirmar. Só é possível em Rascunho e com pelo menos um item. Depois de confirmada, a exportação não pode mais ser editada.
2. **Emitir documentos** (veja "Documentos da exportação"): Invoice a partir da exportação, Packing List e BL a partir da Invoice, DU-E a partir da exportação, certificados vinculados à exportação.
3. **Planejar o embarque** em **Logística › Embarques**.
4. **Marcar como embarcada**: ação Embarcar na lista de exportações.
5. A exportação aparece como **Concluída** quando o embarque é marcado como Entregue ou recebe data de chegada real (ATA).
6. **Cancelar** é possível a qualquer momento, exceto se já estiver cancelada.

Etapas exibidas na lista: Rascunho → Aprovada (confirmada, não embarcada) → Embarcada → Concluída, ou Cancelada.

### Atalhos com IA nesta tela
- **Preencher com IA por texto**: descreva a venda ("10 t de café arábica para a Atlanta Coffee, FOB Santos, USD 4,20/kg, embarque em março") e revise as sugestões antes de aplicar.
- **Preencher com IA por documento**: envie um pedido, proforma ou contrato em PDF, PNG ou JPEG de até 15 MB. O EIP lê por OCR e sugere os campos. Se o documento tiver vários itens, os excedentes devem ser incluídos à mão.
- A IA só preenche importador e produto se eles já existirem nos cadastros.
- **Assistente**: responde perguntas com os dados reais das exportações da empresa.

---

## 4. Documentos da exportação

Ordem recomendada: **Exportação confirmada → Commercial Invoice → Packing List → DU-E → Certificados → Bill of Lading**.

### Commercial Invoice (Documentos › Invoice)
- Nova Invoice: "a partir de uma exportação" (recomendado, traz os dados) ou em branco.
- Status: Rascunho / Gerada / Editada → Validada → Aprovada → Enviada → Utilizada. Pode ser arquivada a qualquer momento. Só passa para Validada sem falha crítica.
- Validações: exportador com CNPJ válido; comprador vinculado a um cliente do CRM; endereço do comprador; país do comprador reconhecido; portos de origem e destino; Incoterm 2020; forma de pagamento; moeda ISO 4217; ao menos um item; NCM de 8 dígitos em todos os itens; quantidade e preço positivos; peso líquido ≤ bruto; descrição comercial em cada item; valor total > 0; vínculo com exportação ou DU-E. Em moeda estrangeira, avisa se faltar taxa de câmbio. Incoterms com frete e seguro (ex.: CIF) exigem frete e seguro maiores que zero.

### Packing List (Documentos › Packing List)
- Criada a partir de uma Invoice (recomendado) ou em branco.
- Status: Rascunho → Pendente de validação → Validado → Aprovado → Vinculado a embarque → Finalizado. Para "Vinculado a embarque" é preciso existir um embarque.
- Para contar como emitida na exportação, a Packing List precisa estar ligada a um embarque dessa exportação.

### DU-E (Documentos › DU-E)
- Nova DU-E: escolha a exportação.
- Status manuais: Rascunho ⇄ Validação → Pronto para envio → Enviado. Os seguintes (Recebido, Em análise, Liberado, Averbado, Concluído, Rejeitado) refletem a situação no Siscomex.
- **Pronto para envio** só é aceito sem pendências críticas.
- **Enviado** exige o **número oficial da DU-E registrada no Portal Único** (8 a 20 caracteres alfanuméricos). O EIP não registra a DU-E no Siscomex. Ele prepara, valida, gera PDF e XML e guarda o número.
- Validações: exportador e CNPJ (crítico); importador; país de destino; porto de origem; Incoterm 2020; ao menos um item (crítico); NCM de 8 dígitos (crítico); quantidade e preço positivos; peso líquido > 0 e ≤ bruto; total igual à soma dos itens; Invoice vinculada; Packing List vinculada (aviso); nenhum documento vencido; atributos obrigatórios por NCM preenchidos.
- **RE (Documentos › RE)**: importa registros antigos de exportação e permite convertê-los em DU-E.

### Bill of Lading (Documentos › Bill of Lading)
- Criado a partir de uma Invoice ou em branco. Obrigatórios: número do BL, tipo e status.
- Status: Rascunho → Emitido → Surrendered / Liberado.
- Exigido pelo EIP depois que a exportação é embarcada.

### Certificados (Documentos › Certificados e Produtos › Certificações)
- Tipos: Fitossanitário (MAPA), Certificado de Origem (câmaras/federações), Qualidade, Análise Laboratorial, Halal, Kosher, Orgânico, Sanitário/CSI (MAPA), Fumigação.
- Status: Solicitado → Pendente → Emitido → Válido → Vinculado. Vencido e Arquivado também existem.
- Para contar na exportação, o certificado precisa estar **vinculado à exportação**, com status Emitido, Válido ou Vinculado e dentro da validade.

---

## 5. Pendências que o EIP calcula em cada exportação

Em **Gerenciar Exportações**, cada exportação mostra completude documental (%), risco (0 a 100) e pendências.
- **Bloqueante**: impede a conformidade e soma 25 pontos de risco.
- **Aviso**: não bloqueia e soma 10 pontos.

| Código | Quando aparece | Tipo |
|---|---|---|
| SEM_IMPORTADOR | Exportação sem importador | Bloqueante |
| SEM_DESTINO | Sem país de destino | Bloqueante |
| SEM_ITENS | Sem produtos | Bloqueante |
| ITEM_SEM_PRODUTO | Item não vinculado ao catálogo | Bloqueante |
| NCM_INVALIDO | Produto sem NCM de 8 dígitos | Bloqueante |
| SEM_INVOICE | Confirmada sem Commercial Invoice (arquivadas não contam) | Bloqueante |
| SEM_DUE | Confirmada sem DU-E | Aviso; vira bloqueante (crítico) se já foi embarcada |
| DUE_REJEITADA | DU-E rejeitada no Siscomex | Bloqueante (crítico) |
| SEM_PACKING | Confirmada sem Packing List ligada a um embarque | Aviso |
| SEM_BL | Embarcada sem Bill of Lading | Aviso |
| CERT_<TIPO> | Certificado obrigatório para o NCM e o destino não emitido | Aviso no rascunho; bloqueante depois de confirmar |
| CERT_VENCIDO | Certificado vinculado vencido | Bloqueante |
| ETD_VENCIDO | ETD passou e não embarcou | Aviso |
| ETA_ATRASO | Chegada prevista atrasou | Aviso |
| SEM_EMBARQUE | Confirmada sem embarque planejado | Aviso |
| SEM_CUSTO | Custo total não informado | Aviso |
| RASCUNHO_PARADO | Rascunho com mais de 15 dias | Aviso |

Uma exportação **conforme** não tem pendências bloqueantes. Para chegar lá, depois de confirmar, emita Invoice, DU-E (com número oficial) e os certificados obrigatórios, e vincule a Packing List a um embarque.

---

## 6. Certificados obrigatórios por produto (NCM) e destino

O EIP tem um catálogo de exigências. Ele cruza os 2 primeiros dígitos do NCM (capítulo) com o país de destino. A regra vale para qualquer país quando o país é "*".

| Capítulos do NCM | Produtos (exemplos) | Certificado | Nível no EIP | Emissor |
|---|---|---|---|---|
| 06 a 14 | Plantas, frutas, hortaliças, **café, chá e especiarias (09)**, cereais (10), farinhas e malte (11), soja e oleaginosas (12), gomas (13), outros vegetais (14) | Fitossanitário | **Obrigatório** | MAPA |
| 44 | Madeira | Fitossanitário | **Obrigatório** | MAPA |
| 44 | Madeira e embalagens de madeira (NIMF 15) | Fumigação | Recomendado | Empresa de fumigação credenciada |
| 02, 03, 04, 05, 16 | Carnes, pescados, lácteos, ovos, mel, outros produtos animais, preparações de carne | Sanitário (CSI) | **Obrigatório** | MAPA |
| Qualquer | Destinos AR, PY, UY, BO, CL, PE, CO, EC, VE, MX | Certificado de Origem | Recomendado (redução tarifária em acordos Mercosul/ALADI) | Câmaras de comércio e federações |

Só os de nível **Obrigatório** geram a pendência CERT_<TIPO>. Os recomendados são orientação.
Prazos médios de emissão informados no catálogo: fitossanitário cerca de 5 dias, sanitário cerca de 7 dias, fumigação cerca de 3 dias, origem cerca de 2 dias.

Halal, Kosher, Orgânico, Qualidade e Análise Laboratorial não são exigidos automaticamente. Normalmente quem pede é o importador ou o contrato.

---

## 7. Embarque (Logística › Embarques)

- Obrigatórios: exportador, importador, mercadoria, quantidade maior que zero, unidade, Incoterm, porto de origem e porto de destino.
- Opcionais: contrato, modal (Marítimo, Rodoviário, Ferroviário), navio, armador, booking, BL, tipo de frete (FCL, LCL, Bulk), porto de transbordo, rota, ETD, ETA, ATA, link de rastreio (precisa ser https), custos de frete, seguro e taxas portuárias, moeda.
- ETA e ATA não podem ser anteriores ao ETD.
- Containers: número válido no padrão ISO 6346 (ex.: CSQU3054383) e tipo 20GP, 40HC, 40HQ ou BULK. Lacre até 40 caracteres. O peso bruto deve bater com tara + líquido.
- Status: Planejado → Em trânsito → Entregue. Planejado e Em trânsito podem ir para Cancelado.
- **Logística › Portos** e **Logística › Transportadoras** têm simulação com IA (custo, prazo e taxa de atraso pelo histórico de embarques da empresa). Sem histórico suficiente, a simulação avisa em vez de inventar.

---

## 8. Exemplo resolvido: "Quais documentos preciso para exportar 10 toneladas de café para os EUA?"

Use este exemplo como modelo para perguntas do tipo "produto X para o país Y".

### 8.1 O que o EIP vai exigir (fato do sistema)
Cadastros:
1. Produto **Café** em **Produtos › Catálogo** com NCM de 8 dígitos. Café verde em grão, não torrado e não descafeinado, costuma ser **0901.11.10**; torrado em grão, **0901.21.00**. Confirme em **Produtos › Classificação NCM**. Unidade MT (tonelada métrica).
2. Importador nos EUA em **Clientes/CRM › Visão 360**, com país Estados Unidos, documento, endereço e contato. A Invoice valida endereço e país.

Na Nova Exportação: importador, país Estados Unidos, condição de pagamento, moeda (USD), Incoterm, item Café com quantidade 10 e preço por tonelada, tipo de embalagem, modal Marítimo e ETD.

Documentos que o EIP cobra depois de confirmar:
| Documento | Por que | Efeito se faltar |
|---|---|---|
| Commercial Invoice | Regra geral do EIP | Bloqueante |
| **Certificado Fitossanitário (MAPA)**, vinculado à exportação | NCM do capítulo 09 está no catálogo de exigências como obrigatório | Bloqueante depois de confirmar |
| DU-E com número oficial do Portal Único | Regra geral | Aviso; vira crítico depois do embarque |
| Packing List ligada ao embarque | Regra geral | Aviso |
| Bill of Lading | Depois do embarque | Aviso |
Certificado de Origem: o EIP não cobra para os EUA (só o recomenda para destinos com acordo Mercosul/ALADI). Ele pode ser emitido se o importador pedir.

### 8.2 Exigências externas comuns (oriente e peça para confirmar)
Estas regras não são verificadas pelo EIP e podem mudar. Confirme com o despachante, o importador ou o órgão.
- **Brasil (Receita Federal)**: registrar a DU-E no Portal Único Siscomex e informar o número no EIP.
- **Café (Brasil)**: exportações de café costumam exigir o Certificado de Origem da OIC (Organização Internacional do Café), emitido pela entidade credenciada (Cecafé).
- **Fitossanitário para EUA**: o EIP aplica a regra geral do capítulo 09. Confirme com o importador e o MAPA se o destino exige o certificado para o tipo de café embarcado.
- **EUA (FDA)**: café é alimento.
  - A instalação que processa, embala ou armazena precisa estar registrada no FDA (Food Facility Registration).
  - O Prior Notice deve ser enviado antes da chegada, em geral pelo importador ou agente.
- **EUA (CBP)**: no marítimo, o importador envia o ISF (10+2) antes do embarque.
- Café verde costuma entrar nos EUA sem imposto de importação. Confirme a classificação HTS com o importador.

### 8.3 Dicas práticas
- 10 t equivalem a cerca de 167 sacas de 60 kg. Um container de 20 pés costuma levar de 19 a 21 t de café (cerca de 320 sacas). Para 10 t, avalie carga fracionada (LCL) ou um 20 pés parcial. Use **Logística › Portos › Simulação** para comparar.
- Faça a simulação de margem em **Rentabilidade › Simulador** antes de fechar o preço.
- Cadastre o lote em **Lotes › Controle de Lotes** e vincule à exportação para ter rastreabilidade (útil para cafés especiais e auditorias).

### 8.4 Como generalizar para outro produto e país
1. Descubra o NCM do produto no **Produtos › Catálogo** (ou em **Produtos › Classificação NCM**) e o capítulo (2 primeiros dígitos).
2. Consulte a tabela de "Certificados obrigatórios por produto (NCM) e destino" para ver quais certificados o EIP vai exigir.
3. Some os documentos gerais: Invoice, DU-E, Packing List e BL.
4. Liste as exigências externas que você conhece, sempre como "confirme com o despachante ou o importador", e indique **Compliance › Regulamentações** e **Compliance › Licenças** para ver as normas e licenças cadastradas para o produto e o país.
5. Se o produto exigir licença de exportação (campo "Exige licença de exportação" no catálogo), oriente cadastrá-la em **Compliance › Licenças**.

---

## 9. Guia rápido dos demais módulos (campos obrigatórios)

### Contratos
- **Novos Contratos**: status, exportador, importador, país de destino, Incoterm, moeda, valor total e data do contrato. O contrato pode virar PDF.
- **Templates**: nome, código único, tipo de contrato, padrão da organização, commodity, quantidade mínima e máxima, preço padrão, Incoterm, moeda e condição de pagamento. A IA gera o texto e avalia o risco.
- **Contratos Ativos**: acompanhamento e mudança de status.

### Produtos
- **Catálogo**: obrigatórios código (3+ caracteres), nome, tipo de commodity, país de origem, NCM no formato 0000.00.00 e unidade. Tem importação por CSV (escolha o delimitador e confirme), detecção de duplicados, "Criar com IA" e "Enriquecer com IA". O NCM é validado na nomenclatura oficial.
- **Classificação NCM**: produto, nome, descrição, tipo de commodity, país de origem, NCM, descrição do NCM e código SH. A IA sugere o NCM a partir da descrição.
- **Certificações** (de produto): produto, tipo, categoria, número, órgão emissor, país emissor e data de emissão.

### Lotes
- **Controle de Lotes**: obrigatórios produto, safra, armazém, quantidade, unidade, validade, inspetor e data da inspeção. Ações: bloquear, reservar e vincular à exportação. Vincular exige a exportação e o destino, com observação.
- **Rastreabilidade**: eventos do lote (tipo e data), inspeções, etapas de campo e relatórios em PDF/Excel.

### Logística
- **Portos**: porto de referência, tipo e status operacional; simulação com IA (produto, quantidade, origem, destino, Incoterm e data).
- **Transportadoras**: razão social, CNPJ, modal principal, país e status; simulação de transporte com IA (origem, destino e produto).
- **Navios**: nome, IMO, bandeira, tipo, capacidade, unidade e operador.
- **Containers**: número, tamanho, tipo de equipamento, navio, booking, mercadoria, embarcador, consignatário, dias livres e diária de demurrage.

### Financeiro
- **Contas a Receber**: cliente, descrição, valor, moeda e vencimento.
- **Câmbio**: operação (compra/venda), moeda, data de fechamento, valor em moeda estrangeira e taxa. A simulação usa a cotação do dia. Se ela estiver indisponível, informe a taxa à mão.
- **Pagamentos**: beneficiário, descrição, moeda, valor e vencimento.
- **Trade Finance**: número, tipo (Carta de crédito, Cobrança, Garantia), banco, empresa, cliente, valor, moeda, emissão e vencimento.
  - Status: Em negociação → Pendente, Ativa ou Cancelada; Pendente → Ativa ou Cancelada; Ativa → Utilizada ou Cancelada.
  - "Vencida" aparece sozinha quando passa do vencimento sem uso.
  - Emendas mudam valor e/ou vencimento.
  - Só exclui em Em negociação ou Cancelada.
- **Hedge Cambial**: tipo, banco, par de moedas, direção, valor nocional, taxa strike, vencimento e contraparte.

### Compliance
- **Licenças**: tipo, empresa, produto, país de destino, órgão regulador, emissão e validade. Tem tarefas (título, responsável, prazo, prioridade e status) e alertas de vencimento.
- **Regulamentações**: normas por país, com número oficial, título, órgão, fonte e link, categoria, tipo, status, criticidade e vigência. Tem "Analisar impacto" com IA e PDF.
- **Due Diligence**: screening KYC/AML de clientes e parceiros (país, documento, tipo de entidade e tipo de screening). Resolver um alerta exige justificativa e resolução.
- **Sanções**: verificação em listas de sanções; atualiza a cada 60 segundos com a aba aberta.

### Rentabilidade
- **Simulador**: produto, volume, unidade, preço por unidade, moeda, Incoterm e país de destino.
  - Custos não informados são estimados pelas exportações reais da empresa, conforme o Incoterm (FOB não cobra frete internacional nem seguro; CIF cobra os dois).
  - Imposto de exportação vem do catálogo, senão é 0.
  - Câmbio é o informado ou a PTAX.
  - Tem "Analisar com IA".
- **Cenários**: nome, tipo, produto, país, moeda, volume, preço e câmbio.
  - Risco pela margem: 30% ou mais é Baixo, 20% Médio, 10% Alto e abaixo de 10% Crítico.
- **Análise de Rentabilidade**: margem de exportações reais (exportação, produto, quantidade, preço de venda, preço de compra, fretes e câmbio).

### Clientes/CRM e Supply Chain
- **Visão 360**: cadastro único de clientes, que são os mesmos importadores das exportações (razão social, país e documento).
- **Contatos**: cliente e nome.
- **Oportunidades**: título, cliente e valor.
- **Fornecedores**: razão social, país, documento e categoria. Auditorias exigem data e nota.

### ESG
- **Sustentabilidade**: pegada calculada pelos pesos e rotas reais dos embarques.
- Registrar certificação: emissor, número, tipo e validade.

### Dashboards, Automação, Construtor e Analytics
- **Criar Dashboard**: dê um nome; monte arrastando métricas do catálogo ou descreva para a IA (há 5 exemplos prontos). Cada dashboard é da sua empresa e pode ser compartilhado.
- **Automação**: regras do tipo "quando acontecer X, faça Y"; o Histórico mostra as execuções.
- **Construtor de Telas**: descreva a tela e a IA gera; depois edite, publique ou arquive em Minhas Telas. As telas são só da sua empresa.
- **Data Explorer**: escolha conjunto de dados e dimensão, ou pergunte em linguagem natural; salve consultas.

### Intelligence, Notificações, Conhecimento
- **Watchlist**: acompanhe produtos (NCM), países e portos.
- **Alertas**: avisos de mercado; marque como lido.
- **Centro de Notificações**: leitura individual por usuário.
- **Central de Conhecimento**: artigos, FAQs, vídeos e boas práticas; "Pergunte à Central" responde citando as fontes.

### Administração
- **Usuários**: nome, e-mail, CPF e perfil. A importação por CSV usa o formato `nome;email;perfil;empresa;departamento`; linhas sem nome ou e-mail válido são ignoradas.
- **Usuários da Equipe**: convite por e-mail com perfil, dentro do limite de usuários do plano.
- **Perfis de Acesso**: define quais telas e ações cada perfil vê. É aqui que se libera um menu.
- **Empresas**: empresas (CNPJ) do grupo.
- **Assinatura**: plano, pagamento, créditos e extrato.
- **Configurações**: parâmetros da empresa.
- **Auditoria**: quem fez o quê e quando.
- **Exportar Dados**: exportação dos dados da empresa.
- **Meu Perfil**: dados, foto, tema e troca de senha.

---

## 10. Recursos de IA do EIP

- **Preencher com IA** (botão em vários formulários):
  - Por texto: descreva a operação.
  - Por documento: PDF, PNG ou JPEG de até 15 MB, lido por OCR. O arquivo fica guardado no armazenamento da empresa.
  - A IA só sugere. O usuário revisa e aplica.
  - Campos que dependem de cadastro (importador, produto) só são preenchidos se o cadastro existir.
- **Assistente de exportações**: responde com os dados reais da empresa e não inventa números, documentos ou status.
- **Classificação NCM com IA**: sugere o NCM pela descrição do produto.
- **Catálogo**: criar e enriquecer produtos com IA.
- **Simulador e Cenários**: "Analisar com IA".
- **Regulamentações**: análise de impacto.
- **Contratos e Templates**: texto e avaliação de risco.
- **Dashboards e Construtor de Telas**: geração por descrição.
- **Data Explorer**: perguntas em linguagem natural.
- **Central de Conhecimento**: respostas com fontes.
- O uso de IA consome a cota do plano (**AI Operations › Dashboard IA**). Quando a cota acaba, a IA avisa e as telas continuam funcionando sem ela.

---

## 11. Integrações governamentais (somente leitura)

- **Siscomex** (**Integrações Governamentais › Siscomex**): consulta de DU-E e teste de conexão com as credenciais da empresa (ambiente, tipo de papel, client ID e secret). O EIP não envia DU-E.
- **MAPA**: consultas relacionadas a certificados e registros.
- **Status Serviços**: disponibilidade das integrações.
- O status Siscomex mostrado na exportação vem da DU-E:
  - Não enviada.
  - Enviada (Enviado/Recebido).
  - Em análise.
  - Aprovada (Liberado, Averbado, Concluído).
  - Rejeitada.

---

## 12. Conta, acesso e assinatura

- **Criar conta** (site): nome, CPF, e-mail, senha e confirmação, CNPJ e razão social da empresa. A contratação pelo checkout também pede telefone, segmento, plano, periodicidade e os aceites de termos, privacidade e cobrança.
- **Avaliação (trial)**: **Início do trial** mostra o checklist de configuração (empresa, produtos, clientes, usuários, primeira exportação) com atalhos.
- **Login**: e-mail e senha. Pode haver verificação em duas etapas (MFA) e escolha da empresa, quando o usuário tem acesso a mais de uma.
- **Esqueci a senha**: link enviado por e-mail.
- **Não vejo um menu ou botão**: o perfil de acesso não libera. Peça ao administrador (**Administração › Perfis de Acesso**).
- **Fale Conosco** (site): nome, e-mail, telefone, empresa, assunto e mensagem.

---

## 13. Perguntas frequentes (respostas modelo)

**Como faço uma exportação?**
Cadastre antes o importador (Clientes/CRM › Visão 360) e o produto com NCM de 8 dígitos (Produtos › Catálogo). Depois abra Exportações › Gerenciar Exportações › Nova Exportação e preencha as 5 etapas. Obrigatórios: importador, país, condição de pagamento, moeda, Incoterm, ao menos um produto com quantidade e preço, tipo de embalagem, modal, ETD e a confirmação da revisão. Ela nasce como Rascunho; confirme, emita Invoice, DU-E, certificados e Packing List, planeje o embarque e marque como embarcada.

**Por que não consigo avançar na Nova Exportação?**
Falta um obrigatório da etapa, ou há item sem produto do catálogo, com quantidade zero ou sem preço.

**Por que não consigo editar a exportação?**
Só rascunhos são editáveis. Depois de confirmada, a exportação não muda.

**Minha exportação aparece com "NCM inválido".**
O produto do catálogo não tem NCM com 8 dígitos. Corrija em Produtos › Catálogo (formato 0000.00.00) ou use Produtos › Classificação NCM.

**Como registro a DU-E?**
Documentos › DU-E › Nova DU-E, escolha a exportação, corrija as validações críticas e mova para Validação e depois Pronto para envio. Registre a DU-E no Portal Único Siscomex e, no EIP, mova para Enviado informando o número oficial.

**O EIP envia a DU-E para a Receita?**
Não. As integrações são somente leitura. O EIP prepara, valida e gera PDF/XML; o registro é feito no Portal Único.

**Quais certificados meu produto precisa?**
Depende do capítulo do NCM (2 primeiros dígitos) e do destino. Vegetais (capítulos 06 a 14) e madeira (44) exigem Fitossanitário do MAPA. Produtos animais (02, 03, 04, 05, 16) exigem Sanitário/CSI do MAPA. Para AR, PY, UY, BO, CL, PE, CO, EC, VE e MX recomenda-se o Certificado de Origem. Confirme exigências adicionais com o importador.

**Emiti o certificado e a pendência continua.**
O certificado precisa estar vinculado à exportação, com status Emitido, Válido ou Vinculado e dentro da validade.

**A Packing List está emitida, mas aparece "Packing List não emitido".**
Ela precisa estar ligada a um embarque da exportação (Logística › Embarques).

**Qual a diferença entre Gerenciar Exportações e Acompanhar Status?**
Gerenciar é onde você cria, confirma, edita, embarca e vê pendências. Acompanhar Status mostra a linha do tempo (criação, processamento, aprovação, embarque pelo ETD, entrega pelo ETA) e alertas de bloqueio, ETA vencido, prazo apertado e ETD vencido.

**Como calculo a margem antes de vender?**
Rentabilidade › Simulador. Informe produto, volume, preço, moeda, Incoterm e destino; os custos que você não souber são estimados pelo histórico das suas exportações.

**Posso preencher a exportação a partir de um pedido em PDF?**
Sim: Preencher com IA › Documento (PDF, PNG ou JPEG até 15 MB). Revise antes de salvar.

---

## 14. Glossário

- **DU-E**: Declaração Única de Exportação, registrada no Portal Único Siscomex.
- **RE**: Registro de Exportação (modelo antigo); pode ser importado e convertido em DU-E.
- **NCM**: Nomenclatura Comum do Mercosul, código de 8 dígitos do produto. Os 6 primeiros formam o SH/HS.
- **Incoterm**: regra de responsabilidade entre vendedor e comprador (Incoterms 2020: EXW, FCA, FAS, FOB, CFR, CIF, CPT, CIP, DAP, DPU, DDP).
- **ETD / ETA / ATA**: data prevista de saída, data prevista de chegada e data real de chegada.
- **Commercial Invoice**: fatura comercial da venda.
- **Packing List**: romaneio de carga (volumes, pesos e embalagens).
- **Bill of Lading (BL)**: conhecimento de embarque marítimo.
- **PTAX**: taxa de câmbio de referência do Banco Central.
- **L/C**: carta de crédito. **CAD**: cobrança documentária.
- **FCL / LCL**: container cheio / carga fracionada.
- **MAPA**: Ministério da Agricultura e Pecuária, emissor dos certificados fitossanitário e sanitário.
- **CSI**: Certificado Sanitário Internacional.

