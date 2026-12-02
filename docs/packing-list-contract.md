# Packing List — contrato

Módulo `customs` (prefixo `Pack*`), mesmo padrão de Invoice/Certificados (DueException, eventos, cache de IA por hash, storage `document :: storage`, OCR/IA via `ai :: analysis`). Sem mocks.

## 1. Domínio
Status: `RASCUNHO`, `PENDENTE_VALIDACAO`, `VALIDADO`, `APROVADO`, `VINCULADO_EMBARQUE`, `FINALIZADO` (+ `statusLabel`). Fluxo: RASCUNHO → PENDENTE_VALIDACAO (enviar para validação) → VALIDADO (`/validar` sem falha CRITICAL) → APROVADO → VINCULADO_EMBARQUE (exige `embarqueId`) → FINALIZADO. Editar VALIDADO/APROVADO volta a PENDENTE_VALIDACAO; VINCULADO_EMBARQUE/FINALIZADO não editam (422). Número `PL-AAAA-NNNN` por org.
Tipos de embalagem (lista fixa, código/rótulo): `SACARIA` Sacaria, `BIG_BAG` Big bag, `CAIXA` Caixa, `PALETE` Palete, `FARDO` Fardo, `TAMBOR` Tambor, `CONTEINER_GRANEL` Granel em contêiner, `OUTRO`.

## 2. Dados (Flyway V47, RLS ENABLE+FORCE igual V46, grants `eip_app`)
`packing_list` (id, organization_id, packing_list_number, status, invoice_id → `commercial_invoice`, exporter_name, exporter_cnpj, buyer_id → `customer`, buyer_name, buyer_country ISO2, port_origin, port_destination, embarque_id → `embarque`, issue_date, observations, total_packages, total_gross_weight, total_net_weight, total_volume_m3, invoice_gross_weight, invoice_net_weight, weight_discrepancy_percent, completeness_score, created_by, created_at, updated_at, version), `packing_list_item` (product_id → `product`, product_name, description, ncm, quantity, unit, net_weight_kg, gross_weight_kg, package_type, package_count, dimensions, marks, volume_m3), `packing_list_document`, `packing_list_event`, `packing_list_ai_insight`, sequência. Totais e discrepância calculados no backend (discrepância = |Σ bruto − bruto da invoice| / bruto da invoice × 100, 2 casas; pesos da invoice = Σ itens `commercial_invoice_item`).

## 3. Validações (score = 100 × pesos aprovados/total; CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1)
Invoice vinculada existente (CRITICAL); ao menos 1 item (CRITICAL); NCM 8 dígitos (HIGH); líquido ≤ bruto e > 0 (HIGH); quantidade > 0 (HIGH); tipo e quantidade de volumes (MEDIUM); discrepância de peso bruto e líquido em relação à invoice: ≤ 1% pass, ≤ 3% warning (MEDIUM), > 3% fail (HIGH); itens coerentes com a invoice (mesmos NCM, quantidades): divergência = warning (MEDIUM); comprador e portos (MEDIUM); marcas/dimensões preenchidas (LOW); vínculo com embarque quando status ≥ APROVADO (LOW). `completeness_score` = % dos campos obrigatórios preenchidos.

## 4. Endpoints `/bff/packing-lists` (RBAC `documentos/packing-list`)
| Caminho | Descrição |
|---|---|
| `GET /`, `/metricas`, `/opcoes` | Lista (filtros `status, comprador, inicio, fim, q` — q busca número, invoice, exportador, comprador), métricas `{totalPackingLists, pendentesValidacao, scoreCompletudeMedia, vinculadosEmbarques}` e opções (status, tipos de embalagem, compradores). |
| `POST /`, `POST /da-invoice/{invoiceId}` | Cria vazia ou a partir da invoice (cabeçalho, comprador, portos, itens com NCM/quantidade/unidade/pesos; volumes a preencher). Uma invoice pode ter no máximo uma packing list ativa (não arquivada): duplicada → 409. |
| `GET/PUT /{id}` (version, 409), `GET/PUT /{id}/itens` | Cabeçalho e itens (ids resolvem nomes/NCM). |
| `GET /{id}/validacoes`, `/timeline`, `/documentos` | Abas. |
| `POST /{id}/validar`, `POST /{id}/status` `{status, embarqueId?}` | Fluxo da seção 1. |
| `POST /{id}/arquivo` (multipart), `POST /{id}/aplicar-sugestoes`, `GET /{id}/arquivo/download` | PDF/PNG/JPEG ≤ 15 MB → storage GCS + OCR docKind `PACKING_LIST` (existe; campos: reference, totalGrossWeightKg, totalNetWeightKg, linhas). Sugestões: número da PL, pesos totais (discrepância) e por linha quando o número de linhas confere; divergência de linhas vira discrepância. |
| `POST|GET /{id}/ia/insights` | `{completenessScore, weightDiscrepancyPercent, alerts[{severity,message}], suggestions[{field,suggestion,reason,source,confidence,impact}], executiveSummary, model, generatedAt, cached}`; scores/alerts determinísticos; IA só suggestions/summary sem inventar (cache por hash). |
| `GET /{id}/pdf`, `GET /relatorio.pdf`, `GET /relatorio.csv` | Packing list em inglês (layout comercial: partes, portos, tabela de itens com volumes/pesos, totais); relatório da lista em PDF e CSV (`;`, UTF-8 com BOM, números pt-BR). |

## 5. Frontend
Remover `PackingListMockService`; CSV e PDF do topo vêm do backend (filtros aplicados). Lista com filtros (comprador por combo), "Nova Packing List" (diálogo: a partir de uma invoice [autocomplete das invoices reais] ou vazia → formulário). Formulário em grid 3/2/1: Invoice vinculada (autocomplete), Comprador (CRM), País, Portos origem/destino (referências), Data de emissão (datepicker pt-BR com digitação), observações; grade de itens: produto do catálogo (preenche NCM), unidade (referências), tipo de embalagem (select), número de volumes, dimensões, marcas, pesos; totais e discrepância ao vivo. Detalhe com abas: Informações Gerais/Pesos/Completude, Itens, Documentos (arquivo + OCR + sugestões + relacionados), Validação, Timeline, IA & Insights (aviso de créditos), ações Validar/Status/Vincular a embarque (autocomplete de embarques reais)/PDF.