# Compliance & Licenças — contrato
Módulo `compliance`. Sem mocks: os números vêm de dados persistidos do Tenant e o cálculo é do `MotorCompliance` (`compliance.domain.motor`, funções puras, sem I/O, sem relógio, sem IA). A IA só resume indicadores já calculados (`ComplianceAiService`). Onde não há dado real, o campo é omitido do JSON (Sem_Dados), nunca estimado. DTOs Java em `com.eip.modules.compliance.adapter.in.bff.dto.licenca` (records, `camelCase`, `@JsonInclude(NON_NULL)`); tipos TS em `src/types/licencas.ts` com os mesmos nomes de campo (Requisitos 21.3 e 21.4). Datas em JSON: `aaaa-MM-dd` (`LocalDate`) e ISO-8601 com fuso (`Instant`). Integrações regulatórias continuam somente leitura (`LpcoLookupApi`, GET).

Os testes `LicencaDtoKeysContractTest` (backend) e `licencas-keys.contract.spec.ts` (frontend) comparam as chaves de cada DTO com `backend/src/test/resources/contract/licencas-keys.json`. Regravar o snapshot após mudança intencional: `mvn -o -Dtest=LicencaDtoKeysContractTest -Dcontract.update=true test`.

## 1. Convenções
**Vocabulários** (valores de fio, sem acento):

| Vocabulário | Valores |
|---|---|
| `status` da licença | `ATIVA`, `PENDENTE`, `EM_RENOVACAO`, `SUSPENSA`, `VENCIDA`, `CANCELADA` |
| `tipo` da licença | `EXPORTACAO`, `REGISTRO_ESPECIAL`, `SANITARIA`, `FITOSSANITARIA`, `AMBIENTAL`, `PRODUTOS_CONTROLADOS`, `OUTRAS` |
| `risco` | `MUITO_BAIXO`, `BAIXO`, `MEDIO`, `ALTO`, `CRITICO` |
| `status` da verificação | `CONFORME`, `NAO_CONFORME`, `PENDENTE`, `EM_ANALISE` |
| tipo da verificação | `DOCUMENTACAO`, `VALIDADE`, `DADOS_OBRIGATORIOS`, `EXIGENCIAS_PAIS`, `RESTRICOES`, `STATUS_OFICIAL` |
| severidade da restrição | `BAIXA`, `MEDIA`, `ALTA`, `CRITICA` |
| tipo da restrição | `EMBARGO`, `PROIBICAO`, `RESTRICAO_SANITARIA`, `RESTRICAO_FITOSSANITARIA`, `SANCAO`, `OUTRA` |
| plano de ação | prioridade `BAIXA`/`MEDIA`/`ALTA`/`CRITICA`; status `ABERTO`/`EM_ANDAMENTO`/`CONCLUIDO`/`CANCELADO` |
| nível da exigência | `OBRIGATORIO`, `RECOMENDADO`, `OPCIONAL` |
| regra de bloqueio | `RESTRICAO`, `LICENCA`, `CERTIFICADO` |
| `sourceKind` | `LICENCA`, `EXIGENCIA`, `RESTRICAO`, `EXPORTACAO` |

Status da exportação (módulo `export`): `RASCUNHO`, `CONFIRMADA`, `CANCELADA` (Ponto de atenção A6). Exportação **não concluída** = `shipped = false` e status diferente de `CANCELADA`.

**Erros**: envelope `{code, message, correlationId, errors:[{field, message}]}` (`ComplianceExceptionHandler`). 422 campo inválido ou regra de negócio; 409 `version` divergente, número oficial duplicado para o órgão ou licença cancelada; 403 sem permissão; 404 id de outro Tenant (RLS e checagem explícita).

**Migração de dados (V68)**: `status` fora do vocabulário vira `PENDENTE` e `tipo` fora do vocabulário vira `OUTRAS`, com o valor original em `observacoes`. `licenca.orgao` (texto) vira `orgao_regulador_id` por correspondência exata (sem diferenciar caixa) com sigla ou nome; sem correspondência, o texto fica em `orgao_legado`.

## 2. Dados
| Tabela | Migration | Observação |
|---|---|---|
| `licenca` (estendida) | V11 + V68 | `numero` = número interno `LIC-AAAA-NNNNN`; `numero_oficial` único por `(organization_id, orgao_regulador_id)` quando ambos existem |
| `licenca_numero_sequence` | V69 | `(organization_id, ano)`, incremento atômico |
| `licenca_verificacao` | V70 | append-only (`SELECT`/`INSERT`); leitura = mais recente por `(licenca_id, tipo)` |
| `restricao_regulatoria` | V71 | `CHECK (data_fim IS NULL OR data_fim >= data_inicio)` |
| `licenca_plano_acao`, `licenca_plano_acao_evidencia` | V72 | evidências no Servico_Armazenamento |
| `licenca_documento` | V73 | PDF/PNG/JPEG até 15 MB; estado e sugestões de OCR |
| `licenca_timeline_evento` | V74 | append-only; `origem` = `EIP` ou nome do órgão |
| `licenca_consulta_oficial` | V75 | cache da consulta somente leitura, TTL de 5 minutos na aplicação |
| `licenca_ai_insight` | V76 | cache de IA por hash dos indicadores |

Todas com `organization_id`, RLS `ENABLE`+`FORCE` e `GRANT` a `eip_app` em bloco `DO $$`. RBAC fica em código (`AccessPolicyService`); não há V60.

## 3. Endpoints (RBAC `compliance/licencas`; ações `view`, `create`, `edit`, `delete`, `validate`, `export`)
Filtros da lista (E lógico): `q` (sem caixa e sem acento), `tipo`, `status` (efetivo), `orgaoId`, `pais`, `risco`, `validadeInicio`, `validadeFim` (os dois limites incluídos; início > fim = 422 "Data início deve ser menor ou igual à data fim"), `page` (0), `size` (20, máx. 100).

| Caminho (`/bff/compliance/licencas`) | Método | RBAC | Entrada | Saída |
|---|---|---|---|---|
| `/` | GET | `view` | filtros | `LicencaPaginaDTO` |
| `/kpis` | GET | `view` | filtros | `LicencaKpisDTO` |
| `/{id}` | GET | `view` | — | `LicencaDetalheDTO` |
| `/{id}/validacoes` | GET | `view` | — | `VerificacaoDTO[]` |
| `/{id}/exigencias` | GET | `view` | — | `ExigenciaPaisDTO[]` |
| `/{id}/restricoes` | GET | `view` | — | `RestricaoDTO[]` |
| `/{id}/planos-acao` | GET | `view` | — | `PlanoAcaoDTO[]` |
| `/{id}/timeline` | GET | `view` | `page` (tamanho fixo 50) | `TimelineEventoDTO[]` (ordem decrescente) |
| `/{id}/documentos` | GET | `view` | — | lista de anexos |
| `/{id}/ia` | GET | `view` | — | resumo (`ComplianceAiService`) |
| `/exportacoes-bloqueadas` | GET | `view` | — | `ExportacaoBloqueadaDTO[]` |
| `/` | POST | `create` | `LicencaEntradaDTO` | `LicencaDetalheDTO` (201) |
| `/{id}` | PUT | `edit` | `LicencaEntradaDTO` (com `version`) | `LicencaDetalheDTO` |
| `/{id}/renovar`, `/suspender`, `/cancelar` | POST | `edit` | nova validade / motivo | `LicencaDetalheDTO` |
| `/{id}/planos-acao` | POST, PUT | `edit` | plano | `PlanoAcaoDTO` |
| `/{id}/documentos`, `/documentos/{docId}/ocr`, `/documentos/{docId}/aplicar-sugestao` | POST | `edit` | arquivo / ação | anexo |
| `/sincronizar` | POST | `edit` | — | `SincronizacaoResumoDTO` |
| `/{id}/validar` | POST | `validate` | — | `VerificacaoDTO[]` |
| `/validar-exportacao` | POST | `validate` | `{exportId}` | `ValidacaoExportacaoDTO` |
| `/relatorio.pdf` | GET | `export` | filtros | PDF |
| `/bff/compliance/restricoes` | GET, POST | `view`, `edit` | — | `RestricaoDTO[]` / `RestricaoDTO` |
| `/bff/compliance/restricoes/{id}/encerrar` | POST | `edit` | — | `RestricaoDTO` |
| `/bff/referencias/orgaos-reguladores` | GET | autenticado | — | `RefOption[]` |

**Corpos e detalhes dos endpoints** (implementação em `compliance.adapter.in.bff`):

| Endpoint | Corpo / resposta |
|---|---|
| `POST /{id}/renovar` | `{ "expiryDate": "aaaa-MM-dd" }`; 422 se não for posterior à validade atual, 409 se a licença está cancelada. Status vira `ATIVA` (licença `SUSPENSA` continua suspensa) |
| `POST /{id}/suspender`, `/cancelar` | `{ "reason": "..." }` obrigatório (422); 409 se já cancelada |
| `POST /validar-exportacao` | `{ "exportId": "uuid" }`; 404 para exportação de outro Tenant |
| `POST /` e `PUT /{id}` | `LicencaEntradaDTO`; obrigatórios: `licenseType`, `companyId`, `productId`, `destinationCountryCode` (ISO2), `regulatoryBodyId`, `issueDate`, `expiryDate`; PUT exige `version`. 422 em divergência de país ou produto com a exportação vinculada |
| `GET /{id}/timeline` | `?page=0`, 50 por página, ordem decrescente |
| `GET/POST /{id}/planos-acao`, `PUT /{id}/planos-acao/{planoId}` | corpo `{title, description, responsibleId, dueDate, priority, status, version}` (version só no PUT) |
| `GET/POST /{id}/planos-acao/{planoId}/evidencias` | POST multipart `file` (PDF/PNG/JPEG até 15 MB) |
| `GET/POST /{id}/documentos` | POST multipart `file`; resposta `{id, licenseId, fileName, contentType, sizeBytes, ocrStatus, uploadedBy, uploadedAt}`; `ocrStatus` ∈ `NAO_EXECUTADO`, `CONCLUIDO`, `FALHA`, `SEM_FRANQUIA` |
| `GET /{id}/documentos/{docId}/download` | `{url, expiresAt}` (URL assinada) |
| `POST /{id}/documentos/{docId}/ocr` | `{documentId, ocrStatus, score, needsReview, discrepancies[], suggestions[{field, currentValue, suggestedValue, confidence}]}`; `docKind` de OCR `LICENCA_REGULATORIA` (módulo `ai`); falha de OCR ou franquia esgotada mantém o arquivo |
| `POST /{id}/documentos/{docId}/aplicar-sugestao` | `{ "fields": ["officialNumber", "regulatoryBodyId", "productId", "destinationCountryCode", "issueDate", "expiryDate"] }`; só aplica o que foi sugerido e devolve `LicencaDetalheDTO` |
| `GET /{id}/ia` | `{summary, suggestions[], model, generatedAt, cached, discarded}` (rótulo "Gerado por IA" fica no frontend) |
| `POST /sincronizar` | `SincronizacaoResumoDTO`; somente consulta (`LpcoLookupApi`), cache de 5 min por licença; só `SISCOMEX` e `MAPA` consultam |
| `POST /bff/compliance/restricoes` | `{countryCode, productId, type, severity, description, startDate, endDate, source, sourceUrl}`; 422 "Data fim deve ser maior ou igual à data início" |
| `POST /bff/compliance/restricoes/{id}/encerrar` | define `data_fim` = hoje (ou a data de início, se futura) |
| `GET /relatorio.pdf` | mesmos filtros da lista; `Content-Disposition: attachment; filename=licencas.pdf`; registra `LICENCA_EXPORT_PDF` em `audit_event` |

Migration **V77** (`licenca_documento.storage_uri`) guarda a URI `gs://` lida pelo OCR; `storage_key` continua sendo a chave da URL assinada.

**Restrições de fonte "Siscomex" (Requisito 9.8, implementado).** `RestricoesService.vigentes()` soma às restrições cadastradas o tratamento administrativo lido, somente leitura, da DU-E vinculada a cada exportação não concluída: busca o número oficial em `due_declaration` (`RestricaoRegulatoriaPort.numeroOficialDue`), consulta `DueLookupApi.due(...)` e extrai os campos `tratamento(s)Administrativo(s)` do JSON oficial (`SiscomexTratamentoParser`). Cada tratamento vira uma restrição `OUTRA`/`MEDIA`, `fonte = "Siscomex"`, vigente a partir da data de consulta, sem gravar em `restricao_regulatoria`. Sem número oficial, falha da consulta (`LookupException`) ou sem o campo no retorno do órgão, nada é incluído.

### Consistência (Requisitos 16.4, 27.9)
Resultado da tarefa 9.1, com base em busca no código:
- **Consumidores reais dos números de compliance no dashboard principal: nenhum além da contagem de alertas.** `DashboardAnalyticsService` usa só `ComplianceAlertCountPort.contarAlertas` (KPI `alertas`, contagem de `screening`), que o desenho manda não alterar. Não há no backend (`modules/export`) nem em `src/app` nenhum cartão ou alerta de licenças vencidas, vencendo em 30 dias, não conformidades ou exportações bloqueadas. O único `exportacoesBloqueadas` do frontend (`exportacao-real.service.ts`) é a contagem de exportações `CANCELADAS` do módulo de exportação, outra grandeza, e foi mantido.
- Por isso nenhum código de dashboard/Tela_Embarques foi criado ou trocado, e **o cache de no máximo 60 s não foi implementado**: sem consumidor, ele não teria o que armazenar. Quando um consumidor surgir, ele deve chamar `LicencaIndicadoresPort.indicadores()` e `ExportacaoBloqueadaPort.contarBloqueadas()` (ambas já existentes em `compliance.api`) e aplicar o cache por Tenant com relógio injetável, TTL ≤ 60 s.
- A porta e a Tela_Licenças usam o mesmo cálculo: `LicencaApplicationService.indicadores()` delega a `kpis(Filtro.vazio())`, que aplica `MotorCompliance.calcularKpis` (F7) e `ExportacaoBloqueadaPort.contarBloqueadas()` (F12). Garantido por `ConsistenciaDashboardLicencasPropertyTest` (Property 16). A consistência dos embarques ativos entre Navios, Containers e Embarques é coberta por `ConsistenciaIndicadoresPropertyTest`, `NavioApplicationServicePropertyTest` e `MotorIndicadoresContainersPropertyTest`.

Pendência conhecida: cache de 60 s dos KPIs (F10), a implementar junto do primeiro consumidor.

## 4. DTOs
`LicencaResumoDTO`, `LicencaPaginaDTO`, `LicencaKpisDTO`, `LicencaDetalheDTO` (campos de `LicencaResumoDTO` mais `issueDate`, `responsibleId`, `responsibleName`, `exportId`, `exportReference`, `contractId`, `productCode`, `notes`, `scoreCalculatedAt`, `verificacoes`), `VerificacaoDTO`, `ExigenciaPaisDTO`, `RestricaoDTO`, `PlanoAcaoDTO`, `TimelineEventoDTO`, `ValidacaoExportacaoDTO`, `ExportacaoBloqueadaDTO`, `SincronizacaoResumoDTO`, `LicencaEntradaDTO`, mais os auxiliares `StatusOficialDTO`, `OrigemDTO`, `IssueDTO` e `MotivoBloqueioDTO`. Chaves exatas: `licencas-keys.json`.

## 5. Fórmulas
`hoje` é sempre parâmetro (relógio injetado nos serviços).

**F6 — Status efetivo.** `VENCIDA` se o status persistido ∈ {`ATIVA`, `PENDENTE`, `EM_RENOVACAO`}, a validade existe e `validade < hoje`; senão o status persistido. No dia exato da validade a licença continua `ATIVA`.

**F7 — KPIs.** `ativas` = efetivo `ATIVA`; `vencidas` = efetivo `VENCIDA`; `vencendo30Dias` = efetivo `ATIVA` com `hoje ≤ validade ≤ hoje + 30`; `naoConformidades` = verificações mais recentes por `(licença, tipo)` com `NAO_CONFORME`, em licenças com efetivo ≠ `CANCELADA`; `scoreComplianceMedio` = média (1 casa, HALF_UP) dos scores das licenças `ATIVA` ou `EM_RENOVACAO` com score (Sem_Dados se nenhuma). A soma por status efetivo é igual ao total.

**F8 — Verificações, pesos e score.**

| Verificação | Peso | `CONFORME` quando | Aplicável |
|---|---|---|---|
| `DOCUMENTACAO` | 15 | existe ao menos um documento anexado | sempre |
| `VALIDADE` | 25 | `validade > hoje` (no dia exato é `NAO_CONFORME`, ponto A3) | sempre |
| `DADOS_OBRIGATORIOS` | 15 | empresa, produto, país, órgão, emissão e validade preenchidos | sempre |
| `EXIGENCIAS_PAIS` | 25 | cada exigência `OBRIGATORIO` do país e do NCM tem certificado vigente (`CertificadosVigentesPort`) | só se há exigência cadastrada |
| `RESTRICOES` | 15 | nenhuma restrição vigente de severidade `ALTA` ou `CRITICA` para país e produto | sempre |
| `STATUS_OFICIAL` | 5 | status oficial lido compatível com o status efetivo (tabela da seção 6) | só se o órgão tem integração e há status oficial lido; senão `PENDENTE` e fora do score |

`score = round_HALF_UP(100 × Σ peso(CONFORME e aplicável) / Σ peso(aplicável))`; sem verificação aplicável, Sem_Dados. Pontuação de risco por verificação: `CONFORME` 0, `EM_ANALISE` 40, `PENDENTE` 50, `NAO_CONFORME` 100. Restrição vigente: `data_inicio ≤ hoje` e (`data_fim` nula ou `hoje ≤ data_fim`). A verificação `STATUS_OFICIAL` usa o status efetivo da licença.

**F9 — Risco.** Efetivo ∈ {`VENCIDA`, `SUSPENSA`, `CANCELADA`}: `CRITICO` (mesmo sem score, ponto A4). Sem score: Sem_Dados. Com score: 90–100 `MUITO_BAIXO`, 75–89 `BAIXO`, 60–74 `MEDIO`, 40–59 `ALTO`, 0–39 `CRITICO`.

**F10 — Recálculo e cache.** Cada leitura de lista ou detalhe carrega as entradas das verificações e calcula `hashEntrada = SHA-256(entrada, hoje)` (`LicencaVerificacaoService.hashEntrada`). Se difere do último calculado, roda o motor, grava novas linhas em `licenca_verificacao`, atualiza `score_compliance`, `risco` e `score_calculado_em` e registra na Timeline_Licenca cada verificação que mudou de status (anterior e novo). KPIs de lista: cache de no máximo 60 s por Tenant.

**F11 — Número da licença.** `LIC-` + ano da data atual + `-` + sequência de 5 dígitos com zeros à esquerda, por incremento atômico em `licenca_numero_sequence` (`NumeroLicencaGenerator`). Passa de 99999 sem erro (o número ganha dígitos). Cada Tenant e ano têm contagem própria.

**F12 — Bloqueio e `canProceed`.** Exportação não concluída é bloqueada se e somente se ocorre ao menos uma regra: (1) `RESTRICAO`: restrição vigente `EMBARGO` ou `PROIBICAO` para país de destino e produto; (2) `LICENCA`: licença vinculada com status efetivo ∈ {`VENCIDA`, `SUSPENSA`, `CANCELADA`}; (3) `CERTIFICADO`: exigência `OBRIGATORIO` do país e do NCM sem certificado vigente vinculado à exportação. `canProceed = !bloqueada`. Validar Exportação e o KPI Exportações Bloqueadas chamam a mesma função (`classificarBloqueio`); cada motivo e pendência traz `sourceKind` e `sourceId`. O `score` da validação agrega as verificações aplicáveis da exportação com os pesos de F8.

## 6. Equivalência de status oficial
`MotorCompliance.statusOficialCompativel` compara o texto lido no órgão com o status efetivo da licença. O texto é normalizado antes (sem acento, minúsculo, `_` trocado por espaço, espaços das pontas removidos) e deve ser igual a um dos valores abaixo. Texto fora da tabela é divergência. Divergência gera evento na Timeline_Licenca e verificação `STATUS_OFICIAL` `NAO_CONFORME`; o status persistido não muda (Requisito 17.9).

| Status efetivo no EIP | Textos oficiais compatíveis (normalizados) |
|---|---|
| `ATIVA` | `vigente`, `ativo`, `ativa`, `deferido`, `deferida` |
| `PENDENTE` | `pendente`, `em analise` |
| `EM_RENOVACAO` | `em renovacao`, `vigente`, `ativo`, `ativa`, `deferido`, `deferida` |
| `SUSPENSA` | `suspenso`, `suspensa` |
| `VENCIDA` | `vencido`, `vencida`, `expirado`, `expirada` |
| `CANCELADA` | `cancelado`, `cancelada` |

Integração por órgão (`orgao_regulador.integracao`): `SISCOMEX` (Receita Federal) e `MAPA` consultam via `LpcoLookupApi`; `NENHUMA` (ANVISA e demais) devolve Sem_Dados "Órgão sem integração" na sincronização, e a verificação `STATUS_OFICIAL` fica `PENDENTE` e fora do score.

## 7. Segurança e auditoria
Cada endpoint tem `@PreAuthorize` com `ComplianceRbac`. Identificador de outro Tenant resolve para 404. Validações, sincronizações, exportações e mudanças de status entram no log de auditoria (`audit_event`). Todo evento da Timeline_Licenca também é publicado em `audit_event` (ação `LICENCA_TIMELINE_EVENTO`). Segredos, tokens e JWT nunca aparecem em respostas, logs ou mensagens de erro.
