# Rodada 6: Relatórios operacionais, Configurações e Trilha de Auditoria

Todos os endpoints passam pelo BFF, exigem sessão e são isolados por tenant (RLS por `organization_id`).

## Relatórios (`modules/bi`)

| Endpoint | Descrição |
|---|---|
| `GET /bff/relatorios/rentabilidade[/resumo]` | Linhas por exportação e KPIs |
| `GET /bff/relatorios/rentabilidade/relatorio.{pdf\|xlsx}` | Arquivo |
| `GET /bff/relatorios/logistica[/resumo]` | Embarques com transit/pontualidade, KPIs, grupos por porto e armador |
| `GET /bff/relatorios/logistica/relatorio.{pdf\|xlsx}` | Arquivo |
| `GET /bff/relatorios/compliance[/resumo]` | Requisitos calculados e score por área |
| `GET /bff/relatorios/compliance/relatorio.pdf` | Arquivo |

Fórmulas:
- **Margem** = (valor − custo) / valor. As somas usam só USD; as outras moedas são contadas à parte. "Acima/Abaixo da Meta" compara com `financeiro.meta_margem_pct`.
- **OTIF**: um embarque é pontual quando ATA ≤ ETA original (ou ETA, se não houver original). Sem ATA, o embarque fica sem avaliação.
- **Atrasado**: não pontual, ou sem ATA com previsão vencida e status diferente de PLANEJADO.
- **Transit** = ATA − ETD. Para embarques EM_TRANSITO, usa-se a data de hoje no lugar da ATA. Substitui o "dwell time" do print, porque não há dados de terminal.
- **Custo/container** = (frete + seguro + taxas) / containers.
- **Compliance**: cada requisito vem de dados reais (DU-E, invoice, licenças, regulamentações, due diligence, credencial Siscomex). A cobertura é ok/total: 100% = CONFORME, ≥ 70% = PARCIAL, abaixo disso NAO_CONFORME. Sem registros, o requisito fica NAO_AVALIADO. Risco = riscoMax × (100 − pct)/100; um requisito é crítico quando está NAO_CONFORME com risco ≥ 70.

## Configurações (`modules/configuracoes`, tabela `tenant_configuracao`, V99)

| Endpoint | Acesso |
|---|---|
| `GET /bff/admin/configuracoes` | RBAC admin |
| `PUT /bff/admin/configuracoes` (`{valores: {chave: valor}}`) | RBAC admin; 422 com `errors[{field,message}]` |
| `POST /bff/admin/configuracoes/{chave}/restaurar` | RBAC admin |
| `GET /bff/configuracoes/efetivas` | Qualquer usuário autenticado |

Catálogo fechado (`CatalogoConfiguracoes`). Cada item editável tem efeito real:

| Chave | Onde é aplicada |
|---|---|
| `geral.moeda_padrao` | Diálogo Nova Oportunidade |
| `seguranca.timeout_sessao_min` | Logout por inatividade (home-logged) |
| `notificacoes.email_habilitado` | Ação EMAIL do AutomacaoExecutor |
| `integracoes.webhook_timeout_seg` | WebhookSaidaHttpAdapter |
| `documentos.ocr_ativo` | OcrService e botão OCR do `app-preencher-com-ia` |
| `financeiro.meta_margem_pct` | Relatório de Rentabilidade |
| `logistica.antecedencia_documentos_dias` | CommandCenterService |
| `ia.assistente_ativo` | AiHubService (CHAT); quando desligado, as funções de IA usam a lógica local e o botão de texto some |

Os itens INFO (auditoria, Siscomex, fonte de câmbio, modelo de IA) só informam comportamentos fixos da plataforma. MFA, número de retries, versão do modelo e WhatsApp não foram incluídos porque não teriam efeito real.

## Trilha de Auditoria (`compliance`, RBAC `admin/auditoria`)

| Endpoint | Descrição |
|---|---|
| `GET /bff/admin/auditoria` | Eventos filtrados (q, acao, modulo, usuarioId, dataInicio, dataFim), limite de 5000 |
| `GET /bff/admin/auditoria/kpis` | Total, Hoje, Usuários Únicos, Críticas, Módulo Mais Ativo, Último Evento |
| `GET /bff/admin/auditoria/usuarios` | Usuários para o filtro |
| `GET /bff/admin/auditoria/relatorio.{csv\|xlsx\|pdf}` | Exportação |

Gravação: o `platform.web.AuditoriaInterceptor` registra todo POST/PUT/PATCH/DELETE em `/bff/**` e todo download (`.csv/.pdf/.xlsx`, `/exportar`). Ficam de fora notificacoes, auth, session, public, me e access. A escrita vai para `audit_event` via `RegistroAuditoria`, com `REQUIRES_NEW`, e guarda método, path, status, módulo, user agent e duração. A leitura une `audit_event` e `security_event`. Eventos antigos sem módulo recebem ação e módulo derivados do texto original. São críticos: EXCLUSAO, SEGURANCA, REJEICAO, status 401/403/5xx e alterações no módulo ADMIN.
