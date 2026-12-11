# Contrato — Due Diligence (`/bff/compliance/due-diligence`)

RBAC `compliance/due-diligence` (`view`, `create`, `edit`, `export`). Envelope de erro do módulo compliance. O endpoint legado `/bff/compliance/screening` (RBAC `compliance/painel`) não mudou e `ComplianceAlertCountPort` mantém a mesma contagem.

| Método | Caminho | Permissão | Descrição |
|---|---|---|---|
| GET | `/` `?q,tipoScreening,risco,aba,page,size` | view | Lista por status efetivo (aba `PENDENTE` inclui `EM_ANALISE`), criação desc., página 20 (máx. 100). |
| GET | `/kpis` `?q,tipoScreening,risco` | view | 6 KPIs; `pendentes+sinalizados+concluidos+expirados = totalScreenings`. Tempo médio em dias (1 casa) ou `null` + `semDadosMotivo`. |
| GET | `/entidades` | view | Combo: clientes/importadores, transportadoras e empresas (`id = ORIGEM:uuid`, tipo, país, documento). |
| GET | `/analistas` | view | Usuários do Tenant. |
| GET | `/{id}` | view | Screening, verificações (mais recente por tipo), matches de sanções, histórico, evidências. |
| POST | `/` | create | Nova Screening `{entityName, entityRef, entityType: PESSOA|EMPRESA, country, taxId, screeningType: PEP|KYC|AML|SANCOES, analystId}`. |
| POST | `/{id}/resolucao` | edit | `{resolution: APROVAR|REJEITAR|ESCALAR, justification (≥ 20), version, analystId}`. |
| POST | `/{id}/reverificar` | edit | Executa de novo as verificações do tipo. |
| POST | `/{id}/evidencias` (multipart) | edit | PDF/PNG/JPEG até 15 MB no Cloud Storage. |
| GET | `/{id}/evidencias/{arquivoId}/download` | view | URL assinada. |
| GET | `/relatorio.csv` | export | CSV (`;`, UTF-8 BOM, anti-injeção de fórmula) com filtros e aba. |

## Regras

- **Documento**: Brasil + Pessoa → CPF com DV; Brasil + Empresa → CNPJ com DV (422 `taxId` "CPF inválido"/"CNPJ inválido"); demais países → Tax ID alfanumérico de 3 a 30.
- **Duplicidade**: mesmo tipo e documento com status efetivo PENDENTE/EM_ANALISE/SINALIZADO → 409 "Já existe screening em aberto para esta entidade".
- **SLA padrão (dias)**: PEP 5, KYC 10, AML 10, SANCOES 3 (`MotorScreening.SLA_PADRAO_DIAS`).
- **Verificações**: SANCOES → Motor_Correspondencia nas listas ativas (sem lista: `NAO_CONFIGURADO`, status permanece PENDENTE); KYC → documento válido + vínculo com cadastro (CONFORME/PENDENTE); situação cadastral em órgão público = "Sem fonte configurada"; PEP/AML → `NAO_CONFIGURADO` "Lista não configurada".
- **Risco**: MATCH_CONFIRMADO → CRITICO; MATCH_POTENCIAL/EM_ANALISE → ALTO; cadastral NAO_CONFORME → ALTO, PENDENTE → MEDIO; senão BAIXO.
- **Status efetivo**: CONCLUIDO (resolução) > EXPIRADO (prazo < hoje) > SINALIZADO (match ou risco ALTO/CRITICO) > EM_ANALISE > PENDENTE.
- **Resolução**: APROVAR/REJEITAR → CONCLUIDO; ESCALAR mantém aberto (EM_ANALISE) e pode trocar o analista. 409 "Screening já resolvido" e "Registro alterado por outro usuário".
