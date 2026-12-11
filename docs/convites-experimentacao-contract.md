# Convites de Experimentação

Acesso de teste criado pelo Super Admin para empresas brasileiras ou estrangeiras, sem CPF prévio, sem senha definida
pelo administrador e sem cobrança automática. O cadastro público de 14 dias (`/signup`) continua igual.

## Fluxo

1. Super Admin cria o convite em **Super Admin → Convites de Experimentação** (`/super-admin/convites`).
   "Salvar sem enviar" grava `RASCUNHO`; "Enviar convite" grava e envia o e-mail (Brevo em produção, Mailpit local).
2. O e-mail traz `{EIP_APP_BASE_URL}/ativar-convite?token=...`. O token é aleatório (256 bits), guardado só como
   SHA-256, vale 7 dias (`eip.convites.validade-link-dias`) e é de uso único. Reenviar gera um link novo e invalida o anterior.
3. O convidado informa: nome, telefone (com DDI), **CPF** (brasileiro) **ou** documento estrangeiro (tipo, número, país);
   empresa: **CNPJ obrigatório se a empresa for brasileira**, documento fiscal opcional (VAT/NIF/EIN/OUTRO) se estrangeira;
   senha própria; aceite dos Termos e da Política de Privacidade.
4. A ativação cria usuário (ADMINISTRADOR), organização e assinatura `TRIALING` sem gateway. O trial começa na ativação.
   Os módulos e limites do convite são gravados em `organization_entitlement` com `applied_plan = 'CONVITE'`;
   `AccessPolicyService` restringe o trial a esses módulos.
5. Com "dados demonstrativos", são criados registros fictícios marcados `[DEMO]` (3 clientes, 4 produtos com NCM real,
   3 exportações, 1 embarque), removíveis no detalhe do convite. Falha na geração registra `DEMO_FALHOU` e não desfaz a ativação.

## Regras

- Um convite em aberto (`RASCUNHO`/`PENDENTE`) por e-mail. E-mail que já tem conta não recebe convite.
- CNPJ/documento fiscal já usado por outra organização bloqueia a ativação (sem associação automática).
- Status: `RASCUNHO`, `PENDENTE`, `ATIVADO`, `EXPIRADO` (link ou trial vencido), `REVOGADO`, `CONVERTIDO` (assinatura paga).
- Revogar antes da ativação invalida o link; depois, suspende a assinatura da organização.
- Prorrogar: 1–90 dias, só para `ATIVADO` (assinatura `TRIALING`).
- O convite cria/atualiza o lead em Leads (CRM): canal `DEMO`, campanha `convite-experimentacao`.
- Nenhuma senha é enviada por e-mail. Observações internas não aparecem para o convidado.

## API

Super Admin (`@rbac.can('super-admin/convites', ...)`):

| Método | Caminho | Uso |
|---|---|---|
| GET | `/bff/super-admin/convites/opcoes` | períodos, módulos, status |
| GET | `/bff/super-admin/convites?q=&status=` | lista |
| GET | `/bff/super-admin/convites/kpis` | indicadores |
| GET | `/bff/super-admin/convites/{id}` | detalhe, histórico, uso |
| POST | `/bff/super-admin/convites` `{dados, enviar}` | criar |
| PUT | `/bff/super-admin/convites/{id}` `{dados, version}` | editar (rascunho/pendente/expirado) |
| POST | `/bff/super-admin/convites/{id}/enviar` | enviar/reenviar |
| POST | `/bff/super-admin/convites/{id}/revogar` `{motivo}` | revogar |
| POST | `/bff/super-admin/convites/{id}/prorrogar` `{dias}` | prorrogar trial |
| POST/DELETE | `/bff/super-admin/convites/{id}/dados-demo` | gerar/remover dados demo |

Público (sem sessão, isento de CSRF; protegido pelo token):

| Método | Caminho |
|---|---|
| GET | `/bff/public/convites?token=` |
| POST | `/bff/public/convites/ativar` `{token, dados}` |

## Banco

`V108__convites_experimentacao.sql`: `trial_invitation`, `trial_invitation_event`, `trial_invitation_demo`;
`legal_entity.cnpj` passa a aceitar nulo e ganha `tax_id_type`/`tax_id`; `app_user` ganha `doc_tipo`, `doc_numero`, `doc_pais`.
Em produção a migração é aplicada manualmente (Flyway desabilitado no perfil `cloud`), seguida dos grants do bootstrap (PARTE 2).
