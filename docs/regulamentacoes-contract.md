# Contrato — Regulamentações (`/bff/compliance/regulamentacoes`)

RBAC `compliance/regulamentacoes` (`view`, `create`, `edit`, `export`). Tenant pelo contexto + RLS. Id de outro Tenant → 404. Erros no envelope `{code,message,correlationId,errors:[{field,message}]}` (422/409/403/404).

## Endpoints

| Método | Caminho | Permissão | Descrição |
|---|---|---|---|
| GET | `/` `?q,categoria,tipo,status,pais,produtoId,criticidade,page,size` | view | Lista paginada (padrão 20, máx. 100), vigência início desc. `status` filtra o status efetivo. Busca sem acento/maiúsculas em número, título, sigla e nome do órgão. |
| GET | `/kpis` | view | 8 KPIs (Fórmula R2). |
| GET | `/opcoes` | view | Vocabulários `{categorias,tipos,status,criticidades}` com rótulos pt-BR. |
| GET | `/opcoes/produtos` | view | Produtos do Tenant `{id,nome,ncm}`. |
| GET | `/matriz` `?pais,produtoId,page,size` | view | Matriz País × Produto (Fórmula R4). |
| GET | `/{id}` | view | Detalhe: regulamentação, histórico, anexos, impacto. |
| POST | `/` | create | Cadastro. `attachment` opcional vincula o arquivo enviado em `/ocr`. |
| PUT | `/{id}` | edit | Edição com `version` (409 "Registro alterado por outro usuário"). Cada campo alterado vira evento no histórico. |
| POST | `/analisar-impacto` `?id` | view | Motor_Impacto de uma regulamentação ou consolidado das ativas; grava evento "Análise de impacto". |
| POST | `/ocr` (multipart `file`) | create | Preencher com IA: Cloud Storage + OCR Gemini (`docKind=REGULAMENTACAO`). Só devolve sugestões. |
| GET/POST | `/{id}/arquivos` | view/edit | Anexos (PDF/PNG/JPEG até 15 MB, validados por magic bytes). |
| GET | `/{id}/arquivos/{arquivoId}/download` | view | URL assinada. |
| POST | `/{id}/arquivos/{arquivoId}/ocr` | edit | OCR de anexo existente. |
| GET | `/{id}/ia` | view | Resumo do impacto pelo Vertex AI (cache por hash da entrada, guarda anti-alucinação). |
| GET | `/relatorio.pdf` | export | PDF no servidor com KPIs, lista e matriz. |

## Corpo de POST/PUT

`officialNumber*`, `title*`, `description`, `country*` (ISO2), `regulatoryBodyId*`, `category*`, `regulationType*`, `status*`, `criticality*`, `publicationDate`, `effectiveStartDate*`, `effectiveEndDate`, `officialSource*`, `officialUrl*` (http/https), `affectedProducts[]` (ids), `affectedNcms[]` (2 a 8 dígitos), `attachment {id,nome,contentType,tamanhoBytes}`, `version` (PUT).

422 nos campos acima; `effectiveEndDate` anterior ao início; 409 "Regulamentação já cadastrada" para (país, órgão, número) repetido.

## Fórmulas

- **R1 status efetivo**: `EXPIRADA` quando gravado `ATIVA` e `vigenciaFim < hoje`.
- **R2 KPIs**: ativas = status efetivo ATIVA e hoje na vigência; alterações recentes = evento no histórico nos últimos 30 dias (exceto análise de impacto); operações impactadas = Motor_Impacto consolidado das ativas; não conformidades = pares (exportação não concluída, exigência `OBRIGATORIO` de `certificate_requirement`) sem certificado vigente; obrigações = licenças a vencer (Motor_Compliance) + certificados vigentes vencendo em 30 dias + regulamentações ativas com fim em 30 dias.
- **R3 Motor_Impacto**: afetado quando país de destino = país da regulamentação, hoje na vigência e (produto afetado ou NCM com prefixo afetado). Custo e prazo sempre Sem_Dados ("Sem fonte de custo ou prazo").
- **R4 Matriz**: Permitido `NAO` (embargo/proibição vigente), `CONDICIONAL` (exigência obrigatória ou licença cadastrada), `SIM`; Compliance `NAO_CONFORME` (embargo/proibição ou licença só vencida), `PENDENTE` (exigência sem certificado vigente), `CONFORME`; Risco `CRITICA`/`ALTA`/`MEDIA`/`BAIXA`. Sem regra → Sem_Dados "Sem regra cadastrada".
- **R5 score**: base pela criticidade (10/30/55/75) + 3 por operação afetada (máx. 15) + 5 por exigência sem cobertura (máx. 10), teto 100; fora de ATIVA, metade arredondada para cima.
