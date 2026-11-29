# Integrações governamentais (Siscomex, MAPA, Banco Central) — contrato

Fonte única de verdade para backend e frontend. Tudo abaixo foi **verificado contra os Swaggers oficiais e contra produção (sem credenciais)** em 24/11/2026. Nada de mock: sem credencial o status é `NOT_CONFIGURED`.
## 1. Contratos oficiais (verificados)

Hosts: produção `https://portalunico.siscomex.gov.br`, validação `https://val.portalunico.siscomex.gov.br`.

| Uso | Método e caminho | Observação |
|---|---|---|
| Autenticar com chave de acesso | `POST {host}/portal/api/autenticar/chave-acesso` | Headers `Client-Id`, `Client-Secret`, `Role-Type`. 200 devolve `Set-Token` (JWT) e `X-CSRF-Token`. 422 = erro de negócio (credencial/perfil). Sem headers retorna 422 (usado só como prova de alcance). |
| Autenticar com certificado (mTLS) | `POST {host}/portal/api/autenticar` + `Role-Type` | **Fora desta entrega** (A1 por tenant). Documentado como pendente. |
| LPCO por número | `GET {host}/talpco/api/ext/lpco/{numero}` | |
| Modelo de LPCO | `GET {host}/talpco/api/ext/lpco/modelo/{codigoModelo}` | `E00120`, `E00104`, `E00105` (MAPA). |
| DU-E por número | `GET {host}/due/api/ext/due/numero-da-due/{numero}` | |
| Chamadas autenticadas | `Authorization: <JWT cru>` (sem `Bearer`), `X-CSRF-Token: <csrf>`, `Accept: application/json` | Cada resposta devolve novo `X-CSRF-Token` (renovar o cache). CSRF vale 60 min. |
## 3. Endpoints BFF (`/bff/integracoes`)

Erros seguem o envelope padrão `{code,message,correlationId,errors}`. Nenhuma resposta contém segredo, JWT ou CSRF.

| Método e caminho | RBAC (screen, ação) | Descrição |
|---|---|---|
| `GET /status` | autenticado | Lista os 3 provedores com o **último resultado salvo**, sem chamada externa. Usado pelo cabeçalho. |
| `POST /status/atualizar` | autenticado | Testa o Banco Central ao vivo (barato). Siscomex/MAPA só retestam se o último teste tem mais de 5 min; senão devolve o salvo. Retorna a mesma lista de `GET /status`. |
| `POST /{provider}/testar` | `integracoes/status` edit | Teste ao vivo. `provider` ∈ `siscomex`, `mapa`, `bacen`. Retorna 1 item de status. |
| `GET /siscomex/credenciais` | `integracoes/siscomex` view | Configuração mascarada. |
| `PUT /siscomex/credenciais` | `integracoes/siscomex` edit | Body `{environment, roleType, clientId, clientSecret}`. Ao salvar, invalida a sessão em cache e zera o status para `NOT_TESTED`. |
| `DELETE /siscomex/credenciais` | `integracoes/siscomex` edit | Remove credencial e sessão. |
| `GET /siscomex/due/{numero}` | `integracoes/siscomex` view | Consulta DU-E por número. |
| `GET /siscomex/lpco/{numero}` | `integracoes/siscomex` view | Consulta LPCO por número. |
| `GET /siscomex/lpco/modelo/{codigo}` | `integracoes/siscomex` view | Consulta modelo de LPCO. |
| `GET /mapa/lpco/modelos` | `integracoes/mapa` view | Consulta `E00120`, `E00104`, `E00105`; por modelo `{codigo, disponivel, httpStatus, mensagem, dados?}`. |
| `GET /mapa/lpco/{numero}` | `integracoes/mapa` view | Mesmo serviço de LPCO do Siscomex. |
| `GET /bacen/ptax/moedas` | `integracoes/status` view | Moedas PTAX. |
| `GET /bacen/ptax/cotacao?moeda=USD&data=yyyy-MM-dd` | `integracoes/status` view | Cotação do dia; recua até 7 dias se vazio e informa `dataSolicitada` e `dataCotacao`. |
| `GET /bacen/ptax/historico?moeda=USD&inicio=yyyy-MM-dd&fim=yyyy-MM-dd` | `integracoes/status` view | Máx. 31 dias. |

Consultas de DU-E/LPCO/modelo retornam `{source:"SISCOMEX", environment, consultedAt, httpStatus, data}`, onde `data` é o JSON oficial **sem reestruturar**. Falha externa vira erro do envelope com `code` = status acima (ex.: `UNAUTHORIZED`, `RATE_LIMITED`, `UNAVAILABLE`) e HTTP 502/503/429/403 conforme o caso; nunca 200 enganoso.

### Item de status
```json
{
  "provider": "SISCOMEX",
  "name": "Portal Único Siscomex",
  "description": "DU-E, LPCO e tratamento administrativo",
  "status": "CONNECTED",
  "statusLabel": "Conectado",
  "environment": "VALIDATION",
  "authMethod": "CHAVE_ACESSO",
  "authMethodLabel": "Chaves de acesso",
  "configured": true,
  "lastTestAt": "2026-11-24T03:10:00Z",
  "latencyMs": 640,
  "message": "Consulta autorizada realizada com sucesso.",
  "dependsOn": null,
  "layers": [{"layer":"CONNECTIVITY","ok":true,"httpStatus":422,"message":"Portal acessível"}],
  "capabilities": [{"name":"Consulta de LPCO","available":true,"note":null}]
}
```

`statusLabel` (pt-BR) vem do backend: Conectado, Não configurado, Não testado, Credenciais inválidas, Sem permissão, Certificado expirado, Indisponível, Tempo esgotado, Limite atingido, Suporte parcial. `authMethod`: Banco Central = `PUBLICA`; MAPA = `VIA_PORTAL_UNICO`; Siscomex = `CHAVE_ACESSO`. `environment`: `PRODUCTION` ou `VALIDATION` (Banco Central = `PUBLICO`).

### Credencial mascarada

`{configured, environment, roleType, clientIdMasked:"ab••••yz", hasSecret:true, updatedAt, updatedBy}`. O `clientSecret` nunca sai do backend.

## 4. Segurança e dados

- Credenciais por organização em tabela com RLS forçado (padrão das demais). `clientId` e `clientSecret` cifrados com AES-GCM (chave `EIP_INTEGRATION_ENCRYPTION_KEY`, vinda do Secret Manager `eip-integration-encryption-key`; em dev há chave de desenvolvimento com WARN; em cloud falha ao subir se ausente). Nunca em log, erro, resposta ou Terraform.
- Cache de sessão Siscomex em memória, chave = (organização, versão da credencial, perfil, ambiente). Um lock por chave evita autenticações simultâneas; respeita 60 s entre autenticações da mesma credencial; renova o CSRF com o header de cada resposta; reautentica em 401.
- Cada resultado de teste é gravado (histórico por organização) sem dado sensível. Auditoria de salvar/remover credencial e de testes (security_event, sem segredo).
- Timeouts: conexão 3 s, leitura 8 s. Retry com backoff só em GET idempotente (máx. 2 tentativas) e nunca na autenticação.
- Operações de escrita nos órgãos (registrar, retificar, cancelar) estão **fora do escopo e proibidas** nesta entrega.
- GCP: segredo `eip-integration-encryption-key` com `secretAccessor` para `eip-run@eip-ai-prod.iam.gserviceaccount.com`; variável nova no Cloud Run; saída HTTPS pública (sem VPC).

## 5. Variáveis

| Variável | Onde | Observação |
|---|---|---|
| `EIP_INTEGRATION_ENCRYPTION_KEY` | Secret Manager `eip-integration-encryption-key` | 32 bytes em Base64. |
| `eip.integration.siscomex.*` | `application.yml` | URLs de produção/validação e timeouts, com padrão seguro. |

## 6. Pendente (depende de autorização governamental)

Autenticação por certificado A1/mTLS por tenant, SHIVA/ePhyto e SIGVIG (sem contrato público de API genérica), registro/retificação de DU-E e LPCO, notificações de eventos.