# Certificados de Exportação — contrato

Certificados por operação (fitossanitário, origem, sanitário, halal etc.), no módulo `customs` (prefixo `Cert*`). Não confundir com `compliance/certificacao` (certificações da empresa, ISO etc.), que fica como está. Sem mocks.

## 1. Domínio
Tipos (código / rótulo): `FITOSSANITARIO` Fitossanitário, `ORIGEM` Certificado de Origem, `QUALIDADE` Qualidade, `ANALISE_LABORATORIAL` Análise Laboratorial, `HALAL` Halal, `KOSHER` Kosher, `ORGANICO` Orgânico, `SANITARIO` Sanitário (CSI), `FUMIGACAO` Fumigação.
Status: `SOLICITADO`, `PENDENTE`, `EMITIDO`, `VALIDO`, `VINCULADO`, `VENCIDO`, `ARQUIVADO` (+ `statusLabel`). `VENCIDO` é calculado na leitura quando `expiry_date < hoje` e o status era EMITIDO/VALIDO/VINCULADO (sem job).
Órgãos emissores (lista do backend): MAPA, Câmaras de comércio/Federações (origem), Laboratório credenciado, Certificadora halal, Certificadora kosher, Certificadora orgânica, Empresa de fumigação credenciada, Outro.

## 2. Dados (Flyway V45, RLS ENABLE+FORCE como V44, grants `eip_app`)
- `export_certificate`: id, organization_id, certificate_number (gerado `CERT-AAAA-NNNNN` por org se vazio; único por org), tipo, status, product_id (FK lógica a `product`), product_name, ncm, destination_country (ISO2 de `country`), exporter_name, importer_id (FK lógica a `customer`), importer_name, issuing_authority, issue_date, expiry_date, export_id (FK lógica `export`), due_id (FK lógica `due_declaration`), lot_number (texto livre: não há cadastro de lote), compliance_score, rejection_risk LOW|MEDIUM|HIGH, notes, created_by, created_at, updated_at, version.
- `export_certificate_document`: arquivo do certificado (storage_key, mime, tamanho, ocr_summary jsonb) e documentos relacionados (DU-E, invoice, packing list, exportação) com `document_type`, `document_number`, `entity`.
- `export_certificate_event` (timeline/auditoria), `export_certificate_ai_insight` (payload, input_hash, model).
- `certificate_requirement`: exigências por país/produto. Global (organization_id NULL, só leitura) + próprias da empresa. Campos: country ISO2 ou `*`, ncm_prefix (2–8 dígitos) ou `*`, tipo, level `OBRIGATORIO|RECOMENDADO|OPCIONAL`, issuing_authority, estimated_processing_days, validity_months, notes, source. RLS: linha visível se `organization_id IS NULL OR = org`. Seed global conservador (só regras gerais, `source` explícita): FITOSSANITARIO OBRIGATORIO para NCM capítulos 06–14 e 44 em qualquer país (Convenção Internacional de Proteção dos Vegetais — exigência do país importador), SANITARIO OBRIGATORIO para capítulos 02, 03, 04, 05 e 16 (produtos de origem animal; MAPA), FUMIGACAO RECOMENDADO para capítulo 44 e embalagem de madeira (NIMF 15), ORIGEM RECOMENDADO para países do Mercosul e com acordo preferencial (AR, PY, UY, BO, CL, PE, CO, EC, VE, MX) para obter redução tarifária. Nada além disso; a empresa cadastra as específicas.

## 3. Validações determinísticas (score = 100 × pesos aprovados / total; CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1)
Produto existe no catálogo e NCM 8 dígitos (HIGH); país existe em `country` (HIGH); importador existe no CRM (MEDIUM); órgão emissor compatível com o tipo (MEDIUM); emissão ≤ validade (CRITICAL); não vencido (CRITICAL); vence em até 30 dias (warning, MEDIUM); arquivo do certificado anexado quando EMITIDO/VALIDO (HIGH); vinculado a exportação ou DU-E (LOW); exigências OBRIGATORIAS do país/NCM cobertas por algum certificado da mesma exportação/DU-E (HIGH, warning se não há vínculo). `rejection_risk`: HIGH se falha CRITICAL; MEDIUM se falha HIGH ou score < 70; senão LOW.

## 4. Endpoints `/bff/certificados` (RBAC `documentos/certificados`)
| Caminho | Descrição |
|---|---|
| `GET /`, `/metricas`, `/opcoes` | Lista (filtros `tipo, status, pais, produto, orgao, validadeInicio, validadeFim, q`), métricas (`total, validos, vencidos, pendentes, vencendo30, scoreMedio`) e opções (tipos, status, órgãos com rótulo; países e produtos presentes). |
| `POST /`, `GET/PUT /{id}` (version, 409) | Cadastro e edição. Body com `productId`, `importerId`, `destinationCountry` (ISO2), `exportId`, `dueId` — o backend preenche nomes/NCM a partir dos cadastros (ignora nomes enviados quando há id). |
| `GET /{id}/validacoes`, `/{id}/timeline`, `/{id}/documentos`, `/{id}/exigencias` | Abas. Exigências = regras de `certificate_requirement` aplicáveis ao país + NCM, com `atendida` (há certificado do tipo vinculado à mesma exportação/DU-E). |
| `POST /{id}/validar` | Recalcula e grava score/risco, evento. |
| `POST /{id}/status` | `{status, observacao?}`: SOLICITADO→PENDENTE→EMITIDO→VALIDO→VINCULADO; qualquer→ARQUIVADO. EMITIDO exige número, emissão e validade. |
| `POST /{id}/renovar` | Só VENCIDO ou vencendo em 30 dias: cria novo certificado SOLICITADO copiando dados (nova validade a definir), vincula `renewed_from`, eventos. |
| `POST /{id}/arquivo` (multipart `file`) | PDF/PNG/JPEG ≤ 15 MB → storage (GCS) + OCR docKind `CERTIFICADO_EXPORTACAO` (número, tipo, órgão, emissão, validade, produto, país, importador); devolve `{documento, ocr:{score, needsReview, discrepancies, sugestoes:[{campo, valorAtual, valorSugerido, confianca}]}}`. |
| `POST /{id}/aplicar-sugestoes` `{campos}` | Aplica sugestões do último OCR. |
| `GET /{id}/arquivo/download` | URL assinada. |
| `POST /{id}/documentos` / `DELETE /{id}/documentos/{docId}` | Vincular documento relacionado (`documentType`, `documentNumber`, `entity`; preferir ids de DU-E/exportação reais). |
| `GET/POST /exigencias`, `PUT/DELETE /exigencias/{id}` | CRUD das exigências da empresa (globais só leitura). |
| `POST|GET /{id}/ia/insights` | Igual à DU-E (RISK_ANALYSIS, cache por hash): `{complianceScore, rejectionRisk, alerts[{severity,message,detectedAt}], suggestions[{action,reason,norm,confidence,impact}], countryRequirements[...], executiveSummary, model, generatedAt, cached}`. Score/risco/alerts/exigências determinísticos; a IA só gera suggestions e summary e não pode citar norma, número ou data fora da entrada (`norm` vazio se não houver base). |
| `GET /{id}/pdf`, `GET /relatorio.pdf` | PDFs. |

## 5. Frontend
Remover `CertificadosExportacaoMockService`. Formulário de novo/edição em grid 3/2/1: Produto (`ref-autocomplete` de `/bff/produtos`, preenche NCM somente leitura), País (países), Importador (CRM), Exportação (`/bff/exportacoes`) e DU-E (`/bff/due`) como autocomplete, Tipo/Órgão/Status como `mat-select`, datas com `mat-datepicker` (clicar abre calendário e aceita digitação dd/mm/aaaa, locale pt-BR), lote livre, observações. Upload do arquivo com OCR e revisão de sugestões; abas reais; IA com aviso de créditos; renovar; PDF.