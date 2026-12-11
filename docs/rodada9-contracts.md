# Rodada 9: Exportações, Contratos, Templates, Catálogo de Produtos e Lotes

Migração `V102__catalogo_contratos_lotes.sql`:
- `product` ganha `code` (único por Tenant), `commodity_type`, `hs_code`, `scientific_name`, `status`, `ai_generated`, `ai_confidence`, `dados` jsonb, `version`, `updated_at`, `created_by`, `deleted_at`; histórico em `product_version`;
- `contrato`, `contrato_template`, `contrato_template_versao`;
- `armazem`, `lote`, `lote_movimento`, `lote_inspecao`, `lote_evento` (etapas de campo);
- `export_detalhe` (campos do stepper Nova Exportação e origem MANUAL/IA/OCR).

Todas as tabelas novas têm RLS FORCE por `organization_id` e GRANT para `eip_app`.

## Exportações (`/bff/exportacoes`, RBAC `exportacoes/gerenciar`)
| Endpoint | Descrição |
|---|---|
| `GET /painel/lista` | Lista consolidada: importador, produtos, quantidade, embarque (ETD/ETA, portos, navio), DU-E, completude documental e risco calculados |
| `GET /painel` | Rascunhos, confirmadas, embarcadas, entregues e canceladas; % criadas com IA/OCR; conformidade documental; % com DU-E; último teste Siscomex; top países e produtos; alertas |
| `GET /{id}/completa` | Detalhe com itens, campos de tela, documentos exigidos e pendências |
| `GET /{id}/validacao` | `{valid, errors, warnings, completude, risco, pendencias}` |
| `POST /completa`, `PUT /{id}/completa` | Agregado + `detalhes` (campos de tela) na mesma transação; importador e produtos validados no cadastro |
| `POST /assistente` | `{pergunta, exportId?}`: Gemini com os dados reais; sem IA, resposta por regras (`origem` IA/LOCAL) |
| `POST /ia/texto`, `POST /ia/documento` | Preencher com IA por texto ou OCR (pedido, proforma, invoice, RE) |

Pendências calculadas: importador, destino e itens; produto do catálogo com NCM de 8 dígitos; Commercial Invoice, Packing List e DU-E após a confirmação; BL após o embarque; DU-E rejeitada; certificados obrigatórios de `certificate_requirement` (destino + prefixo NCM); certificado vencido; ETD vencido sem embarque; atraso de ETA; custo ausente; rascunho parado há mais de 15 dias.

O status Siscomex é somente leitura: vem da DU-E registrada no módulo DU-E e do último teste de conexão em `integration_check_result`. As ações falsas "Enviar para Siscomex" e "Gerar documentos" saíram; a lista agora leva aos módulos de Commercial Invoice e DU-E.

## Catálogo de Produtos (`/bff/produtos/catalogo`, RBAC `produtos/catalogo`)
`POST /consulta`, `GET/PUT/DELETE /{id}` (DELETE devolve `INATIVADO` quando o produto já tem uso), `GET /{id}/versoes`, `POST /importacao` (até 1.000 itens, erros por linha), `POST /validacao`, `POST /duplicados`, `GET /busca`, `GET /estatisticas`, `GET /opcoes`, `POST /ia/criar` (rascunho para revisão), `POST /{id}/ia/enriquecer`, `GET /ncm/{codigo}` e `GET /ncm?q=`.

A NCM é validada na nomenclatura oficial do Portal Único Siscomex (cache de 24 h; nova tentativa em 10 min após falha). HS = 6 primeiros dígitos. As abas INTEGRAÇÕES e "Simulação de Preços" mostram apenas dados reais: situação da NCM e câmbio de `/bff/mercado/cotacoes` (USD, EUR, CNY). Os blocos falsos de CBOT/B3/LME/ICE e SISCOMEX/Receita/MAPA/SAP foram removidos.

## Contratos (`/bff/contratos`, RBAC `contratos/novo`, `contratos/ativos`)
`POST /consulta`, `GET /opcoes`, `GET/POST/PUT/DELETE /{id}` e `GET /{id}/contrato.pdf`.

O importador é escolhido no cadastro de clientes (`customer_id`); o exportador vem das empresas do Tenant. Frete, seguro e manuseio são informados pelo usuário; o backend calcula total, valor líquido e margem.

Status: DRAFT→ACTIVE/CANCELLED e ACTIVE→CLOSED/CANCELLED. Para ativar, são obrigatórios a data de embarque e o porto de origem. Só rascunhos podem ser excluídos.

"Enviar p/ Receita" foi substituído por "Baixar contrato (PDF)".

## Templates (`/bff/contratos/templates`, RBAC `contratos/templates`)
`POST /consulta`, `GET/POST/PUT/DELETE /{id}`, `GET /{id}/historico`, `POST /{id}/duplicar`, `POST /{id}/versao`, `POST /validacao`, `POST /ia/risco` (regras + Gemini; `source` IA+REGRAS ou REGRAS) e `POST /ia/texto` (cláusulas com variáveis `{{...}}`). O código do template é obrigatório e único. A versão é controlada pelo servidor.

## Lotes (`/bff/lotes`, RBAC `lotes/controle`)
`GET`, `GET /referencias`, `GET/POST/PUT /{id}`, `POST /{id}/bloquear` `{notes, quarentena}`, `POST /{id}/desbloquear`, `POST /{id}/reservar` `{quantity, destination}`, `POST /{id}/exportacao` `{exportId}`, `GET /{id}/movimentos`, `GET/POST /{id}/inspecoes`, `GET /{id}/insights`, `POST /armazens` e `POST /armazens/{id}/ativo`.

O score do lote é determinístico: última inspeção comparada às especificações de qualidade do produto, validade e bloqueio. Os destinos sugeridos vêm do histórico real de exportações do produto. Status no banco sem acento (`DISPONIVEL`, `EM_TRANSITO`); rótulos acentuados só na tela.

## Rastreabilidade (`/bff/rastreabilidade`, RBAC `lotes/rastreabilidade`)
`GET`, `GET /metricas`, `POST /busca` `{pergunta}`, `GET /{id}`, `GET /{id}/timeline`, `POST /{id}/eventos`, `GET /{id}/cadeia`, `GET /{id}/documentos`, `GET /{id}/insights` e `GET /relatorio.{pdf|xlsx}?q=`.

As etapas de campo (safra, manejo, colheita, recebimento e entrega ao cliente) são registradas à mão em "Registrar etapa". As demais são derivadas do lote, das inspeções, do embarque, do container, do navio, da DU-E e dos documentos. As verificações regulatórias são documentais (EUDR, fitossanitário China, certificado de origem e laudo de qualidade).
