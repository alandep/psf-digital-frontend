# Commercial Invoice — contrato

Módulo `customs` (prefixo `Inv*`), padrão idêntico ao RE/Certificados (DueException, eventos, cache de IA por hash, storage via `document :: storage`, OCR/IA via `ai :: analysis`). Sem mocks.

## 1. Domínio
Status: `RASCUNHO`, `GERADA`, `EDITADA`, `VALIDADA`, `APROVADA`, `ENVIADA`, `UTILIZADA`, `ARQUIVADA` (+ `statusLabel`). Transições: RASCUNHO/GERADA/EDITADA → VALIDADA (via `POST /validar` sem falha CRITICAL) → APROVADA → ENVIADA → UTILIZADA; qualquer → ARQUIVADA. Editar uma VALIDADA/APROVADA volta para EDITADA; ENVIADA/UTILIZADA/ARQUIVADA não editam (422).
Forma de pagamento (código/rótulo): `CARTA_CREDITO` Carta de Crédito (L/C), `PAGAMENTO_ANTECIPADO` Pagamento Antecipado, `COBRANCA_DOCUMENTARIA` Cobrança Documentária, `REMESSA_SEM_SAQUE` Remessa sem Saque (Open Account), `CONSIGNACAO` Consignação. Condição de venda: `A_VISTA`, `A_PRAZO_30`, `A_PRAZO_60`, `A_PRAZO_90`, `A_PRAZO_120`.
Número: `INV-AAAA-NNNNN` por org se vazio; único por org.

## 2. Dados (Flyway V46, RLS ENABLE+FORCE igual V45, grants `eip_app`)
`commercial_invoice`: id, organization_id, invoice_number, status, exporter_name, exporter_cnpj, buyer_id (→ `customer`), buyer_name, buyer_address, buyer_country (ISO2), port_origin, port_destination (nomes de `porto_referencia`/`porto`), incoterm, payment_method, sale_condition, currency, exchange_rate numeric(18,6), exchange_rate_date, exchange_rate_source ('BCB_PTAX'|'MANUAL'), issue_date, subtotal, freight, insurance, discount, other_expenses, total_value, total_net_weight, total_gross_weight, total_quantity, contract_number, export_id (→ `export`), due_id (→ `due_declaration`), packing_list_number (texto; módulo próprio virá depois), completion_percentage, doc_score, rejection_probability, created_by, created_at, updated_at, version.
`commercial_invoice_item` (product_id → `product`, product_name, commercial_description, technical_description, ncm, quantity, unit, net_weight_kg, gross_weight_kg, unit_price, total_value, country_origin ISO2 padrão BR, lot), `commercial_invoice_document` (ARQUIVO com storage/ocr_summary ou RELACIONADO tipo/número/status), `commercial_invoice_event`, `commercial_invoice_ai_insight`, sequência de número.
Totais calculados no backend: subtotal = Σ itens; total = subtotal + frete + seguro + outras − desconto (nunca negativo); pesos e quantidade somados.

## 3. Validações (score = 100 × pesos aprovados/total; CRITICAL 4, HIGH 3, MEDIUM 2, LOW 1)
Exportador e CNPJ válido (CRITICAL); comprador do CRM (HIGH) com endereço (MEDIUM); país em `country` (HIGH); portos de origem/destino informados (MEDIUM); incoterm 2020 (HIGH); coerência incoterm × frete/seguro (CIF/CIP exigem frete e seguro > 0; CFR/CPT exigem frete > 0; EXW/FCA/FAS/FOB com frete > 0 → warning) (MEDIUM); forma de pagamento (MEDIUM); moeda ISO (HIGH); ao menos 1 item (CRITICAL); todos com NCM 8 dígitos (CRITICAL), quantidade e preço > 0 (HIGH), peso líquido ≤ bruto (HIGH), descrição comercial (MEDIUM); total > 0 (CRITICAL); taxa de câmbio informada quando moeda ≠ BRL (LOW, warning); vínculo com exportação ou DU-E (LOW). `completion_percentage` = % dos campos obrigatórios preenchidos; `rejection_probability` = 100 − score.

## 4. Endpoints `/bff/invoices` (RBAC `documentos/invoice`)
| Caminho | Descrição |
|---|---|
| `GET /`, `/metricas`, `/opcoes` | Lista (filtros `status, comprador, pais, moeda, porto, inicio, fim, q`), métricas (`totalInvoices, draftCount, approvedCount, sentCount, totalValueUSD` = soma das em USD + conversão por `exchange_rate` quando houver, `avgDocScore`) e opções (status, formas de pagamento, condições, compradores/países/moedas/portos presentes). |
| `POST /`, `POST /da-exportacao/{exportId}` | Criação vazia (exportador = legal_entity) ou pré-preenchida da exportação (comprador, país, incoterm, moeda, itens com produto/NCM/preço). |
| `GET/PUT /{id}` (version, 409), `GET/PUT /{id}/itens` | Cabeçalho e itens. Ids (`buyerId`, `productId`, `exportId`, `dueId`) resolvem nomes/endereço/NCM no backend. |
| `POST /{id}/duplicar` | Nova RASCUNHO com cabeçalho e itens, número novo, sem vínculos de DU-E. |
| `GET /{id}/validacoes`, `/{id}/timeline`, `/{id}/documentos` | Abas. |
| `POST /{id}/validar`, `POST /{id}/status` `{status}` | Conforme seção 1. |
| `POST /{id}/documentos` (RELACIONADO), `DELETE /{id}/documentos/{docId}` | Documentos relacionados. |
| `POST /{id}/arquivo` (multipart) | PDF/PNG/JPEG ≤ 15 MB → storage + OCR docKind `COMMERCIAL_INVOICE` (já existe); sugestões `{campo, valorAtual, valorSugerido, confianca}` para invoiceNumber, currency, incoterm, totalValue, issueDate, itens; `POST /{id}/aplicar-sugestoes {campos}`; `GET /{id}/arquivo/download`. |
| `POST|GET /{id}/ia/insights` | `{docScore, rejectionProbability, alerts[{severity,message}], suggestions[{field,suggestion,reason,source,confidence,impact}], executiveSummary, model, generatedAt, cached}`; scores/alerts determinísticos; IA só suggestions/summary, sem inventar dados (cache por hash). |
| `GET /{id}/pdf`, `GET /{id}/docx`, `GET /relatorio.pdf`, `GET /relatorio.docx` | Invoice em inglês no layout comercial (exportador, comprador, condições, tabela de itens, totais por extenso não necessário) e relatórios. DOCX gerado sem dependência nova (WordprocessingML mínimo em ZIP). |

## 5. Frontend
Remover `InvoiceMockService`. Formulário (criar/editar) em grid 3/2/1 com grupos Partes / Logística / Condições comerciais / Câmbio / Vínculos / Custos: Comprador (CRM, autocomplete; endereço preenchido e editável), País (países), Portos origem/destino (referências), Incoterm/Moeda/Forma de pagamento/Condição (`mat-select`), Data de emissão (datepicker pt-BR com digitação), Exportação e DU-E (autocomplete), CNPJ com máscara+validador. Câmbio: botão "Buscar PTAX" chama `/bff/integracoes/bacen/ptax/cotacao?moeda=&data=` e preenche taxa + data efetiva + fonte BCB_PTAX (editável → MANUAL). Itens: produto do catálogo (autocomplete, preenche NCM/descrição), unidade (referências), país de origem (países, padrão Brasil), números com min 0. Totais calculados ao vivo e confirmados pelo backend. Abas reais, OCR com revisão, IA com aviso de créditos, Aprovar/Enviar/Duplicar, PDF/DOCX.