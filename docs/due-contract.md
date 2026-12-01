# DU-E (Declaração Única de Exportação) — contrato

Fonte única para backend e frontend da tela `documentos/due`. Sem mocks: todo dado vem do banco, da IA (Vertex/Gemini via módulo `ai`), do OCR (`OcrExtractionUseCase`), do storage (`StoragePort`, GCS em cloud) ou do Portal Único (módulo `integration`, só leitura).

## 1. Regras de produto
- A DU-E nasce como RASCUNHO no EIP, pode ser criada vazia ou **pré-preenchida a partir de uma exportação** (`export` + `export_item`) e por **OCR de documentos** (invoice, packing list).
- O EIP **não registra** DU-E no Portal Único nesta entrega (escrita em órgão proibida). "Enviar" = marcar `PRONTO_ENVIO` e orientar o registro no Portal Único; o número oficial informado pelo usuário permite **sincronizar** (leitura `GET /due/api/ext/due/numero-da-due/{numero}`).
- Score de conformidade e completude são **determinísticos** (regras abaixo). A IA gera gargalos, recomendações e resumo executivo, sempre marcados como IA, com confiança e fonte; nunca inventa número de documento, data ou norma.
- Valores monetários em BigDecimal; pesos em kg com 3 casas.

## 2. Status
`RASCUNHO`, `VALIDACAO`, `PRONTO_ENVIO`, `ENVIADO`, `RECEBIDO`, `EM_ANALISE`, `LIBERADO`, `AVERBADO`, `CONCLUIDO`, `REJEITADO` (sem acento no código; rótulo pt-BR vem do backend em `statusLabel`). Transições manuais permitidas: RASCUNHO↔VALIDACAO→PRONTO_ENVIO; PRONTO_ENVIO→ENVIADO (usuário confirma que registrou no Portal e informa `numeroOficial`); demais status só via sincronização Siscomex. Toda mudança gera evento na timeline.
## 3. Dados (Flyway V42, módulo `customs`, todas com `organization_id`, RLS ENABLE+FORCE, grants a `eip_app`)
- `due_declaration`: id, organization_id, export_id (nullable), reference (`BR` + ano + sequência por org, ex. `BR202600000017`), numero_oficial (nullable), status, exporter_name, exporter_cnpj, importer_name, destination_country, port_origin, port_destination, incoterm, transport_mode, contract_number, invoice_number, currency (padrão USD), total_value, compliance_score, rejection_probability, last_siscomex_sync, siscomex_snapshot jsonb, created_by, created_at, updated_at, version.
- `due_item`: id, due_id, organization_id, product_name, ncm (8 dígitos), quantity, unit, unit_price, total_value, net_weight_kg, gross_weight_kg, lots text[].
- `due_attribute`: id, due_id, organization_id, ncm, name, value, required, ai_suggested, ai_confidence (0..100), source (`USUARIO`, `IA`, `OCR`, `SISCOMEX`).
- `due_document`: id, due_id, organization_id, document_id (FK lógica ao módulo document), doc_type (`COMMERCIAL_INVOICE`, `PACKING_LIST`, `CERTIFICADO_ORIGEM`, `CERTIFICADO_FITOSSANITARIO`, `BL_AWB`, `CONTRATO`, `OUTRO`), doc_number, issue_date, status (`VALID`, `EXPIRED`, `PENDING`, `MISSING`), ocr_score, ocr_summary jsonb, linked_at.
- `due_event`: id, due_id, organization_id, kind (`STATUS`, `AUDIT`), status, action, details, integration (`EIP`, `IA`, `OCR`, `SISCOMEX`), user_id, user_name, ip, created_at. Timeline = kind STATUS; auditoria = todos.
- `due_ai_insight`: due_id PK, organization_id, payload jsonb, input_hash, model, generated_at.

## 4. Validações determinísticas (score = 100 × pesos aprovados / pesos totais; severidade → peso CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1)
Exportador e CNPJ válidos (CRITICAL); importador (HIGH); país destino (HIGH); porto origem (MEDIUM); incoterm Incoterms 2020 (MEDIUM); ao menos 1 item (CRITICAL); todo item com NCM de 8 dígitos (CRITICAL), quantidade > 0 e preço > 0 (HIGH), peso líquido ≤ bruto e > 0 (HIGH); total = soma dos itens (MEDIUM); invoice vinculada (HIGH); packing list vinculada (MEDIUM); documento vencido (HIGH); atributos obrigatórios preenchidos (HIGH). Cada validação: `{id, checkName, status pass|fail|warning, severity, message, suggestion}`. Completude = % dos campos/coleções obrigatórios preenchidos. `rejectionProbability` = 100 − score, ajustada pela IA no máximo ±15 pontos, com o motivo no insight.

## 5. Endpoints (`/bff/due`, RBAC tela `documentos/due`: view para GET, create/edit para escrita)
| Método e caminho | Descrição |
|---|---|
| `GET /` | Lista com filtros `status, exportador, pais, produto, porto, inicio, fim, q`; itens do tipo `DUE` do frontend. |
| `GET /metricas` | `{total, rascunhos, enviadas, aprovadas, scoreMedio, ...}` calculado no banco. |
| `GET /opcoes` | Valores distintos para os filtros (exportadores, países, produtos, portos) e lista de status com rótulo. |
| `POST /` | Cria rascunho. Body parcial; exportador padrão = organização (razão social + CNPJ da legal_entity). |
| `POST /da-exportacao/{exportId}` | Cria rascunho pré-preenchido com dados e itens da exportação. |
| `GET /{id}`, `PUT /{id}` | Detalhe e atualização (otimista por `version`; 409 se conflito). |
| `PUT /{id}/itens` | Substitui itens. |
| `GET /{id}/itens`, `/{id}/atributos`, `/{id}/documentos`, `/{id}/validacoes`, `/{id}/timeline`, `/{id}/auditoria` | Abas do detalhe. |
| `PUT /{id}/atributos` | Salva atributos. |
| `POST /{id}/status` | Body `{status, numeroOficial?, observacao?}` com as transições da seção 2. |
| `POST /{id}/documentos` (multipart `file`, `docType`) | Salva no storage (GCS), cria `document`, roda OCR quando o tipo for INVOICE/PACKING_LIST e devolve `{documento, ocr:{score, needsReview, discrepancies, sugestoes:[{campo, valorAtual, valorSugerido, confianca}]}}`. Não aplica sozinho. |
| `POST /{id}/aplicar-sugestoes` | Body `{campos:[...]}` aplica as sugestões aceitas (origem OCR/IA registrada na auditoria). |
| `GET /{id}/documentos/{docId}/download` | URL assinada de download. |
| `POST /{id}/ia/insights` | Gera (ou devolve do cache se `input_hash` igual) o insight da IA: `{complianceScore, rejectionProbability, bottlenecks[], suggestions[{field, suggestion, reason, source, confidence, impact}], executiveSummary, model, generatedAt, cached}`. Debita a franquia de IA. |
| `GET /{id}/ia/insights` | Último insight salvo ou 404. |
| `POST /{id}/ia/atributos` | IA sugere atributos por NCM dos itens (`ai_suggested=true`, `source=IA`, confiança), sem sobrescrever valor do usuário. |
| `POST /{id}/siscomex/sincronizar` | Requer `numeroOficial` e credencial Siscomex; lê a DU-E oficial, guarda snapshot, atualiza status/datas e evento SISCOMEX. Erros do módulo integration repassados (NOT_CONFIGURED etc.). |
| `GET /{id}/pdf` | PDF do espelho da DU-E (servidor). |
| `GET /{id}/xml` | XML de conferência do EIP (não é o layout oficial de registro; rotulado assim). |
| `GET /relatorio.pdf` | PDF da lista filtrada (mesmos filtros do `GET /`). |

Erros no envelope padrão; mensagens pt-BR; nenhuma resposta 200 com dado inventado.
## 6. IA, OCR e storage (reuso, sem duplicar)
- IA: `AnalyzeUseCase` do módulo `ai` (expor `com.eip.modules.ai.domain.port.in` como `@NamedInterface("analysis")`). Insight usa a tarefa `RISK_ANALYSIS` com prompt estruturado em pt-BR, enviando só os dados da DU-E e as validações determinísticas, e exigindo JSON; validar o JSON e descartar campos fora do esquema. Sugestão de atributos usa `NCM_CLASSIFICATION`. Se a IA falhar, as validações continuam e o insight retorna erro claro (sem conteúdo fictício).
- OCR: `OcrExtractionUseCase.extract(storageKey, mediaType, docKind)` (docKind `COMMERCIAL_INVOICE` ou `PACKING_LIST`) e mapeamento dos campos extraídos para sugestões da DU-E (importador, país, incoterm, invoice, moeda, total, itens com NCM, quantidade, preço e pesos).
- Storage: `StoragePort` do módulo `document` (`buildKey`, `upload`, `signedDownload`). Limite 15 MB; tipos PDF, PNG, JPEG.
- Siscomex: `SiscomexQueryService.due(...)` do módulo `integration` (expor uma `@NamedInterface("query")` mínima).

## 7. Frontend
Remover `DueMockService` e tipos órfãos; serviço HTTP com token (padrão `services/integracoes`). Todas as ações da tela chamam o backend: filtros, métricas, criar (vazia ou da exportação), editar, abas, upload com OCR e revisão das sugestões (aceitar por campo), gerar insights da IA (botão com custo em créditos e estado de carregamento), sugerir atributos, mudar status, sincronizar Siscomex e baixar PDF/XML. Estados vazios e erros visíveis em pt-BR.