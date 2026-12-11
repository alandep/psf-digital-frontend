# Rodada 8: Publicidade, Leads (CRM), Conversão por Canal, Conteúdo Institucional e Meu Perfil

Migração `V101__leads_saas_publicidade_perfil.sql`:
- tabela global `saas_lead` (e-mail único);
- `demo_request.utm_source/utm_campaign`;
- `ad_campaign`: `pricing_model`, `unit_price`, `headline`, `description`, `cta_label`, `updated_at`;
- contatos do `advertiser`;
- `app_user.job_title`, `avatar_key` e `theme`.

## Publicidade & Monetização (`/bff/cms/publicidade/gestao`, Super Admin)

| Endpoint | Descrição |
|---|---|
| `GET /` | Métricas, anunciantes e campanhas (receita e CTR calculados) |
| `POST/PUT /anunciantes[/{id}]` | CNPJ obrigatório, válido e único; site, e-mail e telefone validados |
| `POST /anunciantes/{id}/status` | `{ativo}`; ao inativar, as campanhas em veiculação são pausadas |
| `POST /anunciantes/ia/documento` | OCR Gemini (cartão CNPJ) para o "Preencher com IA" |
| `POST/PUT /campanhas[/{id}]` | Anunciante, posicionamento, período, URL https, criativo e cobrança |
| `POST /campanhas/{id}/{enviar\|ativar\|pausar\|encerrar}` | Transições com pré-condições |
| `POST /campanhas/ia/criativo` | Título/descrição/CTA sugeridos pelo Gemini a partir do briefing (fallback local) |

Regras:
- **Posicionamentos permitidos**: `HOME_INTELLIGENCE`, `INTELLIGENCE_FEED` e `NEWSLETTER`, todos dentro do EIP Intelligence.
- **Receita**: CPM = impressões ÷ 1000 × valor; CPC = cliques × valor; FIXO = valor depois de ativada. CTR = cliques ÷ impressões.
- **Ativar** exige período vigente, anunciante ativo, título e URL. Um job de hora em hora encerra campanhas vencidas.
- **Entrega pública**: `GET /bff/public/anuncios?posicionamento=` devolve a campanha ativa com menos impressões (selo
  PATROCINADO) e registra a impressão. `GET /bff/public/anuncios/{id}/clique` registra o clique e redireciona (302) ao destino.
  Repetições do mesmo visitante (IP + user agent) não contam: janela de 5 min para impressões e 30 min para cliques. O card
  PATROCINADO da home pública já usa essa entrega.

## Leads (CRM) e Conversão por Canal (`/bff/super-admin`, Super Admin)

| Endpoint | Descrição |
|---|---|
| `GET /leads?q&status&canal&origem` | Lista |
| `GET /leads/kpis` | Total, novos, contatados, qualificados, em trial, clientes e perdidos |
| `POST /leads`, `PUT /leads/{id}` | Inclusão/edição (e-mail único, CNPJ validado, notas) |
| `PATCH /leads/{id}/status` | `{status, motivo}`; motivo obrigatório para Perdido |
| `POST /leads/ia/texto`, `/leads/ia/documento` | Console de IA e OCR (cartão de visita ou cartão CNPJ) |
| `GET /leads/relatorio.{csv\|xlsx}` | Exportação |
| `POST /leads/sincronizar` | Sincronização imediata |
| `GET /conversao?dias=30\|90\|365\|0&agrupamento=origem\|canal` | Conversão por canal com análise Gemini (fallback local) |

**Fontes reais** (sincronização no máximo 1 vez por minuto, ou pelo botão Sincronizar):
- solicitações de demonstração do site, com UTM capturada da URL de entrada ou do referer (Google, LinkedIn, Facebook,
  Instagram, YouTube);
- cadastros de Tenant (dono da organização);
- inclusão manual.

O lead é vinculado ao Tenant pelo e-mail. As datas de trial (primeira assinatura) e de cliente (primeira fatura paga) são
gravadas. O status só sobe (Novo/Contatado/Qualificado → Em trial → Cliente). A única exceção é o cancelamento de quem já
pagou, que vira Perdido. Conversão = clientes ÷ leads do período; o tooltip mostra a conversão trial → cliente.

## Conteúdo Institucional (`/bff/cms/institucional`, Super Admin)

| Endpoint | Descrição |
|---|---|
| `GET /` | Dados e links |
| `PUT /dados` | Razão social, CNPJ (validado e formatado), endereço, Missão/Visão/Valores, e-mails e telefone; gravados em `public_setting` |
| `POST /textos/ia` | Revisão de Missão/Visão/Valores pelo Gemini; só é publicada ao Salvar |
| `POST/PUT /links[/{id}]` | Categoria (combo), país (combo do cadastro de países + Internacional), URL https obrigatória |
| `POST /links/{id}/alternar` | Ativa ou desativa o link |
| `POST /links/{id}/subir\|descer` | Reordena |
| `DELETE /links/{id}` | Exclui |

O site público continua lendo `/bff/public/settings` e `/bff/public/official-links`.

## Meu Perfil (`/bff/conta`, qualquer usuário autenticado)

| Endpoint | Descrição |
|---|---|
| `GET/PUT /perfil` | Nome, telefone, cargo, departamento (vínculo na empresa atual) e tema; e-mail, empresa e perfil de acesso são somente leitura |
| `POST /foto` | PNG/JPEG/WEBP até 2 MB, tipo verificado pelos bytes, gravado no Cloud Storage |
| `GET /foto` | 302 para URL assinada e temporária |
| `DELETE /foto` | Remove a foto |
| `POST /senha` | `{atual, nova, confirmacao}`; confere a senha atual, mesma regra do login (8+ caracteres com letra e número); registra `PASSWORD_CHANGED` / `PASSWORD_CHANGE_FAILED` em `security_event` |

A foto e o tema também são aplicados no cabeçalho. MFA, último login e data de criação vêm dos registros reais. Idioma e
fuso horário ficaram apenas informativos: o EIP só tem pt-BR, e as datas usam o fuso do navegador. Não foi criada
preferência sem efeito.
