# Rodada 7: Perfis de Acesso, Equipe, SaaS Command Center, Eventos de Produto e CMS Intelligence

Migração `V100__saas_parametros_suspensao_cms.sql`: tabela `saas_parametro` (global), colunas de suspensão em `subscription`
(`suspended_from_status`, `suspension_reason`, `suspended_at`), `intelligence_item.scheduled_at` e grants de SELECT para o
papel `eip_report` (invoice, plan, export, customer, product, document, demo_request, organization_membership, app_user,
legal_entity, saas_parametro).

## Perfis de Acesso (`/bff/admin/perfis-acesso`, RBAC `admin/perfis-acesso`)

| Endpoint | Descrição |
|---|---|
| `GET /painel` | Perfis de sistema + personalizados, com usuários, telas liberadas e permissões |
| `GET /opcoes` | Perfis atribuíveis (combos de Equipe e Usuários); `admin/usuarios` ou `admin/perfis-acesso` view |
| `POST /`, `PUT /{id}` | `{name, description, color, permissions}`; `permissions` = JSON `[{screenId, actions[]}]`; 422 com `errors` |
| `DELETE /{id}` | Bloqueado se houver usuários com o perfil |

- **Perfis de sistema** (fixos, só visualização; podem ser duplicados): Administrador (`ADMINISTRADOR`, tudo),
  Operacional (`ANALISTA`, tudo exceto `admin/` e `integracoes/`) e Visualizador (`VISUALIZADOR`, somente leitura das telas
  operacionais). Papéis legados (GERENTE, OPERADOR, COMPLIANCE, FINANCEIRO, LEITOR, ADMIN) aparecem só quando há membros.
- **Perfil personalizado**: a membership recebe o papel `PERFIL:<uuid>`. O `AccessPolicyService` lê as permissões do
  `access_profile` e aplica nas telas do catálogo (`platform.security.CatalogoTelas`, 65 telas / 269 permissões, espelhado em
  `src/services/catalogo-telas.ts`). Telas fora do catálogo seguem a regra operacional. A licença (READ_ONLY etc.) e os
  módulos do plano continuam valendo por cima do perfil. `/bff/acesso/me` devolve `profileName` e `permissions`, e o
  frontend espelha a mesma regra.
- Validações: nome obrigatório, único no Tenant e diferente dos perfis de sistema (até 80 caracteres); cor `#RRGGBB`; ao
  menos uma permissão; telas e ações fora do catálogo são descartadas. O cache de acesso é invalidado a cada alteração.

## Usuários da Equipe (`/bff/admin/usuarios`)

| Endpoint | Descrição |
|---|---|
| `POST /convites` | `{email, nome?, role}`: cria o usuário pendente (CPF não exigido) e envia o e-mail de ativação |
| `DELETE /{id}` | Remove o vínculo com a empresa (pode ser convidado de novo) |
| `PUT /{id}` | Troca de perfil inline (fluxo existente) |
| `POST /{id}/reset-senha` | Reenvio do convite |

Regras: o papel é validado (sistema ou perfil existente do Tenant; `ADMIN` legado vira `ADMINISTRADOR`). Ninguém remove a
si mesmo, e a empresa nunca fica sem um Administrador ativo. A faixa do cabeçalho mostra `limit.users` do plano real
(ilimitado ou "N de M"). As telas de Usuários também passaram a usar os perfis reais.

## SaaS Command Center (`/bff/super-admin/saas`, somente Super Admin)

| Endpoint | Descrição |
|---|---|
| `GET /painel[?atualizar=true]` | Painel completo (cache de 5 min) |
| `GET/PUT /parametros` | Alíquota de impostos, custos fixos, cloud mensal, storage por GB/mês e cotação USD de reserva |
| `GET /planos` | Planos ativos |
| `GET /tenants/{orgId}/assinatura` | Assinatura e últimas 12 faturas |
| `POST /tenants/{orgId}/plano` | `{planCode, intervalo?}`: reaproveita o `BillingService.changePlan` do Tenant (gateway, franquias, outbox) |
| `POST /tenants/{orgId}/suspender` | `{motivo}`: status SUSPENDED (licença BILLING_ONLY), guardando o status anterior |
| `POST /tenants/{orgId}/reativar` | Restaura o status anterior |

Fórmulas (leituras cross-tenant pelo papel `eip_report`):
- **MRR** = soma das assinaturas ACTIVE (valor do cupom vigente; anual ÷ 12). ARR = MRR × 12; ARPA = MRR ÷ empresas ativas.
- **Churn** = cancelamentos (`canceled_at`) em 30 dias ÷ (ativas + cancelamentos).
- **Receita bruta** = faturas pagas nos últimos 30 dias; **taxas** = valor − `net_value` (Asaas); **impostos** = receita × alíquota.
- **IA/OCR** = `ai_usage_event.provider_cost` (USD, mesmas linhas que consomem franquia) × PTAX venda do BCB (reserva:
  parâmetro). OCR = operações `OCR_DOCUMENT`/`DOCUMENT_EXTRACTION`. **Storage** = GB usados (`UsageQuotaService`) × custo/GB.
  **Cloud** = custo mensal ÷ empresas operando.
- Margem de contribuição = receita − taxas − impostos − IA/OCR/Cloud. Break-even = custos fixos ÷ margem média por cliente.
- Unit economics: score Saudável ≥ 60%, Atenção ≥ 30%, Crítico < 30%, Sem receita (trial).
- **North Star** = empresas com exportação criada nos últimos 30 dias, comparada aos 30 dias anteriores.
- **Funil (90 dias)**: demonstrações solicitadas → cadastros → trials → pagantes → ativados (produto ou cliente) →
  primeira exportação. "Visitantes" foi retirado porque não há analytics de site.
- **Alertas**: faturas com falha/vencidas, trials vencendo em 24 h e 7 dias, inadimplentes, franquia de IA ou storage ≥ 90%,
  cotação indisponível e parâmetros não configurados.
- **IA analisa seu SaaS**: o Gemini (Vertex AI) recebe só os números calculados (prompt fechado). Se falhar, um texto local é
  gerado (origem LOCAL).

## Eventos de Produto (`/bff/super-admin/eventos-produto`)

`GET /resumo?dias=7|30|90`, `GET /fluxo?dias&tipo&q` (500 mais recentes) e `GET /tipos`. Os eventos de negócio são
derivados das tabelas de origem de todos os tenants:

| Evento | Origem |
|---|---|
| SIGNUP_COMPLETED | `organization` |
| ONBOARDING_STARTED | `subscription` |
| CHECKOUT_COMPLETED | `invoice.paid_at` |
| PRODUCT_CREATED | `product` |
| CUSTOMER_CREATED | `customer` |
| EXPORT_CREATED / FIRST_EXPORT_CREATED | `export` |
| DOCUMENT_GENERATED | `document` |
| AI_USED | `ai_usage_event` |

Eventos de interface gravados em `product_event` complementam a lista. O histórico aparece completo sem depender de
instrumentação nova.

## CMS Intelligence (`/bff/cms/intelligence`, Super Admin)

| Endpoint | Descrição |
|---|---|
| `GET /curadoria` | Contagens + itens (datas, fonte, agendamento) |
| `POST /{id}/aprovar`, `/{id}/publicar`, `/{id}/arquivar` | Fluxo existente |
| `POST /curadoria/{id}/rejeitar` | Rejeita e retira da vitrine se estava publicado ou agendado |
| `POST /curadoria/{id}/agendar` | `{quando}`: só aprovados, de 5 min a 180 dias; publicado pelo job a cada minuto |
| `POST /curadoria/{id}/analisar-ia` | Gemini devolve `{impacto, analise}` validado contra a lista de impactos; a revisão humana continua obrigatória |

KPIs: Coletados (total), Agrupados (temas distintos tipo + setor + país), Analisados (com análise de IA), Publicados e
Aguardando revisão.
