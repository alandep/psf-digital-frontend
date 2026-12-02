# RE (Registro de Exportação legado) e cadastros de referência — contrato

O RE foi substituído pela DU-E no Portal Único. A tela **importa REs legados** (arquivo do ERP ou documento digitalizado), **confere com os cadastros atuais do EIP** e **converte em DU-E rascunho** (módulo `customs`). Sem mocks.

## A. Cadastros de referência (combos; nada de campo livre quando existe cadastro)
Endpoints autenticados (qualquer usuário logado) em `/bff/referencias`:
| Caminho | Fonte | Item |
|---|---|---|
| `GET /portos?tipo=ORIGEM|DESTINO&pais=XX&q=` | nova tabela global `porto_referencia` (V43, sem RLS, somente leitura para `eip_app`) com UN/LOCODE, nome, país ISO2, modal; mais os portos da tabela `porto` da organização | `{codigo, nome, pais, modal, origem:"REFERENCIA"|"EMPRESA"}` |
| `GET /incoterms` | Incoterms 2020 | `{codigo, descricao}` |
| `GET /modais` | MARITIMO, AEREO, RODOVIARIO, FERROVIARIO, FLUVIAL, POSTAL, MULTIMODAL | `{codigo, descricao}` |
| `GET /unidades` | TON, KG, SC60, UN, L, M3, CX, FD | `{codigo, descricao}` |
| `GET /moedas` | USD, EUR, BRL, CNY, GBP, JPY | `{codigo, descricao}` |
Países: reutilizar `GET /bff/paises` (tabela `country`). Importador: CRM `GET /bff/crm/clientes`.

Seed `porto_referencia` (só UN/LOCODE conhecidos): BR origem Santos BRSSZ, Paranaguá BRPNG, Rio Grande BRRIG, Itajaí BRITJ, Navegantes BRNVT, São Francisco do Sul BRSFS, Vitória BRVIX, Rio de Janeiro BRRIO, Itaguaí BRIGI, Salvador BRSSA, Suape BRSUA, Pecém BRPEC, Itaqui BRITQ, Vila do Conde BRVDC, Manaus BRMAO, Santarém BRSTM, aeroportos Guarulhos BRGRU, Viracopos BRVCP, Galeão BRGIG. Destino: Xangai CNSHA, Ningbo CNNGB, Qingdao CNTAO, Tianjin CNTSN, Roterdã NLRTM, Antuérpia BEANR, Hamburgo DEHAM, Valência ESVLC, Algeciras ESALG, Houston USHOU, Nova York USNYC, Savannah USSAV, Los Angeles USLAX, Yokohama JPYOK, Busan KRPUS, Singapura SGSIN, Jebel Ali AEJEA, Buenos Aires ARBUE, Callao PECLL, San Antonio CLSAI.

Frontend: país, portos, incoterm, modal, unidade, moeda, importador e produto (se houver catálogo real) viram `mat-select`/`mat-autocomplete` com busca, **sem aceitar texto fora da lista**, nas telas RE e DU-E. CPF/CNPJ/telefone sempre com `InputMaskDirective` e os validadores de `shared/validators/br-document.validators`.
## B. RE (módulo `customs`, Flyway V44, RLS ENABLE+FORCE, grants `eip_app`)
Tabelas: `re_record` (id, organization_id, re_number, status, exporter_name, exporter_cnpj, client_name, destination_country, incoterm, port_origin, transport_mode, operation_nature, currency, total_value, original_source `ARQUIVO_ERP|DOCUMENTO_OCR|MANUAL`, original_date, migration_score, consistency_score, linked_due_id, linked_export_id, created_by, created_at, imported_at, updated_at, version), `re_item` (produto, ncm, quantidade, unidade, valor, pesos kg, lote), `re_document` (tipo, número, status VALID|EXPIRED|PENDING|CONVERTED, emissão, storage_key, ocr_summary jsonb), `re_event` (timeline/auditoria), `re_ai_insight` (payload, input_hash, model).
Status: `IMPORTADO`, `VALIDADO`, `DIVERGENTE`, `PENDENTE`, `CONVERTIDO`, `ARQUIVADO` (+ `statusLabel`).

Endpoints `/bff/re` (RBAC `documentos/re`):
| Caminho | Descrição |
|---|---|
| `GET /`, `GET /metricas`, `GET /opcoes` | Lista (filtros `status, exportador, pais, produto, inicio, fim, vinculoDue=COM|SEM, q`), métricas e opções reais. |
| `GET /importar/modelo` | CSV modelo (cabeçalho documentado). |
| `POST /importar` (multipart `file`) | CSV/XLSX/JSON do ERP **ou** PDF/PNG/JPEG do RE (storage GCS + OCR docKind `REGISTRO_EXPORTACAO`). Cria REs `IMPORTADO`, valida e devolve `{importados:[RE], erros:[{linha, mensagem}]}`. |
| `POST /` | Cadastro manual. |
| `GET /{id}`, `PUT /{id}` (version, 409) | Detalhe e edição (exceto CONVERTIDO/ARQUIVADO). |
| `GET /{id}/itens`, `/{id}/documentos`, `/{id}/divergencias`, `/{id}/timeline` | Abas. |
| `POST /{id}/validar` | Conferência determinística com os cadastros atuais (exportador = legal_entity/CNPJ; cliente no CRM; país em `country`; porto na referência; incoterm; NCM 8 dígitos e em `ncm_classification` quando houver; pesos/valores; documentos vencidos). Divergências `{field, reValue, currentValue, severity HIGH|MEDIUM|LOW, suggestion, aiConfidence}` (100 nas regras). `migration_score` = completude para virar DU-E; `consistency_score` = aderência aos cadastros; status VALIDADO ou DIVERGENTE. |
| `POST /{id}/converter` | Só VALIDADO sem divergência HIGH: cria DU-E rascunho via `DueService` (cabeçalho + itens), grava `linked_due_id`, status CONVERTIDO, eventos nos dois lados. Devolve `{re, dueId, dueNumber}`. |
| `POST /{id}/arquivar` | ARQUIVADO. |
| `POST|GET /{id}/ia/insights` | Igual à DU-E (RISK_ANALYSIS, cache por hash): `{migrationScore, consistencyScore, conversionReadiness READY|NEEDS_REVIEW|NOT_READY, suggestions[{field,suggestion,reason,source,confidence}], executiveSummary, model, generatedAt, cached}`. Scores determinísticos; a IA não inventa normas, datas ou documentos. |
| `GET /{id}/pdf`, `GET /relatorio.pdf` | PDF do RE e da lista filtrada. |