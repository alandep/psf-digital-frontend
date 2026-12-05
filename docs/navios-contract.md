# Navios — contrato
Módulo `logistics` (`NaviosBffController`, `NavioRelatorioBffController`), mesmo padrão de `docs/portos-contract.md`. Sem mocks. Os números vêm de dados persistidos do Tenant; o cálculo é do `MotorIndicadoresService` (determinístico, sem IA, data de consulta como parâmetro). Onde não há dado real o campo vem nulo e o motivo está em `semDados`, nunca um valor estimado. DTOs Java em `com.eip.modules.logistics.adapter.in.bff.dto.navio` (records, `camelCase`); tipos TS em `src/types/navios.ts` com os mesmos nomes de tipo e de campo (Requisitos 21.3 e 21.4). Datas em JSON: `aaaa-MM-dd` (`LocalDate`). Snapshot de chaves: `backend/src/test/resources/contract/navios-keys.json` (teste `NavioDtoKeysContractTest`; frontend `src/types/navios-keys.contract.spec.ts`).

## 1. Convenções
**Vocabulários únicos** (valor de fio = nome da constante; iguais em banco, DTO, tipo TS, filtros e rótulos):
- `vesselType`: `BULK_CARRIER`, `CONTAINER_SHIP`, `TANKER`, `REEFER`, `RORO`, `GENERAL_CARGO`.
- `status` (derivado, nunca persistido): `EM_TRANSITO`, `NO_PORTO`, `SEM_VIAGEM`. Os status `FUNDEADO`, `EM_MANUTENCAO`, `CARREGANDO` e `DESCARREGANDO` saíram do vocabulário (nenhuma fonte real os informa).
- `capacityUnit`: `DWT`, `TEU`, `MT`.
- `role` da escala: `ORIGEM`, `TRANSBORDO`, `DESTINO`; `arrivalKind`: `ATA` ou `ETA`.
- `shipmentStatus` do embarque: `PLANEJADO`, `EM_TRANSITO`, `ENTREGUE`, `CANCELADO` (`docs/embarques-contract.md`). Embarque_Ativo = status diferente de `ENTREGUE` e `CANCELADO`.

**Sem_Dados**: campo nulo no DTO. Em `NavioDetalhe.semDados` cada chave é o nome do campo e o valor é o motivo exibido: `speed`, `position` e `realtimeRoute` = "Sem fonte AIS"; `location` = "Sem escala registrada"; `etaOriginal` = "Sem ETA original registrado"; `owner`, `operatorName`, `yearBuilt`, `length`, `beam`, `draft`, `grossTonnage`, `deadweight`, `capacity`, `voyageNumber` = "Não preenchido no cadastro".

**Erros**: envelope `{code, message, correlationId, errors:[{field, message}]}`.
- 422 `VALIDATION_ERROR`: campo obrigatório ausente; `imoNumber` inválido ("IMO inválido"); `capacity` ≤ 0 ("Capacidade deve ser maior que zero"); `flagCode` fora do cadastro de países; `operatorId` fora do cadastro de transportadoras; `version` ausente em PUT; filtro `tipo`/`status` inválido.
- 409 `CONFLICT` "IMO já cadastrado" (IMO único por Tenant); 409 `VERSION_CONFLICT` quando `version` difere do persistido.
- 403 `ACCESS_DENIED` sem a permissão da ação; 404 `NOT_FOUND` para id inexistente ou de outro Tenant (RLS mais checagem explícita).

## 2. Dados
Cadastro em `navio` (V9 + V62): `name`, `imo` (único por Tenant, índice parcial), `bandeira` (código ISO alpha-2 de `country`, V30; valor antigo sem correspondência exata foi para `bandeira_legado`), `tipo`, `capacidade`, `unidade_capacidade`, `transportadora_id` (operador), `proprietario`, `ano_construcao`, `comprimento`, `boca`, `calado`, `arqueacao_bruta`, `porte_bruto`, `numero_viagem`, `version`, `created_at`, `updated_at`. Vínculo navio↔embarque: `embarque.navio_id`. `embarque.eta_original` (V63): primeiro ETA informado, gravado uma única vez pelo serviço de embarque e carregado retroativamente do histórico quando existe; sem valor é Sem_Dados. Cache de IA: `navio_ai_insight` (V64). Histórico: `logistics_historico_alteracao` com `entity_type = NAVIO` (e `AuditEvent`).

## 3. Endpoints `/bff/logistica/navios` (RBAC `logistica/navios`)
Filtros comuns de lista, KPIs e exportação (E lógico): `q` (nome ou IMO, sem caixa e sem acento), `tipo`, `status`, `bandeira` (código alpha-2).
| Caminho | Método | RBAC | Parâmetros | Entrada | Saída |
|---|---|---|---|---|---|
| `/` | GET | `view` | filtros comuns, `page` (0), `size` (20, máx. 100) | — | `NavioPagina` (ordem: nome, id) |
| `/kpis` | GET | `view` | filtros comuns | — | `NavioKpis` |
| `/opcoes` | GET | `logistica/navios` `view` **ou** `logistica/embarque` `view` | — | — | `{id, name, imo}[]` (combo de navios; formato do antigo `GET /bff/logistica/navios`, movido para cá) |
| `/{id}` | GET | `view` | `id` | — | `NavioDetalhe` (abas Especificações e Viagem Atual; `ia` só se já houver texto salvo) |
| `/{id}/escalas` | GET | `view` | `page` (0), `size` (50, máx. 200) | — | `NavioEscala[]` |
| `/{id}/embarques` | GET | `view` | `id` | — | `NavioEmbarqueVinculado[]` |
| `/{id}/ia` | GET | `view` | `id` | — | `NavioIa` (gera ou lê do cache por hash; falha da IA volta em `aiNotice`, sem derrubar a tela) |
| `/` | POST | `create` | — | `NavioEntrada` | `NavioDetalhe` (201) |
| `/{id}` | PUT | `edit` | `id` | `NavioEntrada` com `version` | `NavioDetalhe` |
| `/relatorio.csv` | GET | `export` | filtros comuns | — | `text/csv` (`navios.csv`) |
| `/relatorio.pdf` | GET | `export` | filtros comuns | — | `application/pdf` (`navios.pdf`) |

`NavioEntrada`: `name`, `imoNumber`, `flagCode`, `vesselType`, `capacity`, `capacityUnit`, `operatorId` obrigatórios; `voyageNumber` opcional. Os campos de especificação (`owner`, `yearBuilt`, `length`, `beam`, `draft`, `grossTonnage`, `deadweight`) são opcionais e, em PUT, valor nulo preserva o atual. `flagCode` é normalizado para maiúsculas.

CSV: separador `;`, UTF-8 com BOM, datas `dd/MM/aaaa`, números pt-BR, prefixos `=`, `+`, `-`, `@`, tab e CR neutralizados com apóstrofo. Colunas: Nome, IMO, Bandeira, Tipo, Capacidade, Unidade, Operador, Último porto registrado, ETA, Status, Dias de atraso, Embarques vinculados. PDF: Tenant, data e hora, filtros aplicados e total. Cada exportação entra no log de auditoria (`NAVIO_EXPORT_CSV` / `NAVIO_EXPORT_PDF`) com usuário, Tenant e filtros.

## 4. Fórmulas
`hoje` é sempre parâmetro. Dias de atraso: `calcularDiasAtraso(eta, ata, hoje)`, a mesma função da Tela_Embarques.

**F1 — Status do navio (Requisitos 1.2, 1.3; Ponto de atenção A1)**
- `viagemAtual` = Embarque_Ativo do navio (`navio_id`) de menor `eta`; sem `eta` ordena por último; empate por `shipmentNumber` e depois `id`.
- `SEM_VIAGEM` se não há `viagemAtual` ou se ela está `PLANEJADO` sem `ata`; `NO_PORTO` se tem `ata` (e não é `ENTREGUE`); `EM_TRANSITO` se está `EM_TRANSITO` sem `ata`.
- `delayed = viagemAtual != null && delayDays > 0`; `eta` do resumo é o da `viagemAtual`.
- Invariante: `emTransito + noPorto + semViagem = totalRastreados` sobre o conjunto filtrado.
- `linkedShipmentsCount` = todos os embarques com `navio_id` do navio (qualquer status).

**F2 — Escalas e localização (Requisitos 1.5, 3.7, 3.8, 4.4; Ponto de atenção A5)**
- Cada embarque do navio gera até três linhas: origem (`departureDate = etd`), transbordo (sem datas; só quando há porto de transbordo) e destino (`arrivalDate = ata ?? eta`, `arrivalKind` `ATA` ou `ETA`).
- Ordenação por `arrivalDate ?? departureDate` decrescente, linhas sem data por último, empate por número do embarque, id e papel. `countryName` vem do cadastro de portos do Tenant (nome do país em pt-BR).
- **Escala registrada** = linha de destino com `ata`. `location` ("Último porto registrado") = porto da escala registrada de maior `ata`; sem escala registrada, `null` (Sem_Dados).

**F3 — IMO (Requisito 2.4)**: válido se e somente se tem exatamente 7 dígitos ASCII e `(d1*7 + d2*6 + d3*5 + d4*4 + d5*3 + d6*2) mod 10 = d7`, sem normalização.

**ETA original (Requisitos 3.4, 3.5)**: `viagemAtual.etaOriginal` = `embarque.eta_original` do embarque da viagem atual; nulo = Sem_Dados.

## 5. Aba Embarques Vinculados
Cada embarque com `navio_id` do navio, na ordem da Tela_Embarques (última atualização primeiro), com número, status, exportador, importador, portos, ETD, ETA, `delayDays` (mesma função da lista de Embarques) e `containerCount` (mesma contagem de `EmbarqueConsultaPort.containersDe` da Tela_Embarques). `containers` traz id, número, tamanho e status do cadastro de containers (`container.tamanho`, com fallback para o tipo legado, e `container.status`).

## 6. IA
`GET /{id}/ia` usa `LogisticsAiService` (`LogisticsInsightKind.NAVIO`, tabela `navio_ai_insight`). A IA recebe só indicadores já calculados (status, atraso, embarques vinculados, último porto, ETA, ETA original, velocidade = "Sem dados"), nunca calcula nada, e os trechos com número, data ou código ausentes da entrada são descartados pela guarda. A tela mostra o texto com o rótulo "Gerado por IA", separado dos indicadores calculados.
