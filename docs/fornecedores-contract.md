# Contrato: Gestão de Fornecedores (`/bff/supply-chain/fornecedores`)
Tela `/home-logged/supply-chain/fornecedores`. RBAC `supply-chain/fornecedores` (`view`, `create`, `edit`, `delete`, `export`). Tabelas `fornecedor` e `fornecedor_avaliacao` (V97, RLS).

| Método | Caminho | Descrição |
|---|---|---|
| GET | `?q&categoria&status&pais` | Lista com score de risco, entregas no prazo, última auditoria e risco de screening. |
| GET | `/kpis` | Total, qualificados, pendentes, alto risco (score ≥ 60), score médio, performance de entrega. |
| GET | `/{id}` | Detalhe com histórico de avaliações. |
| POST / PUT / DELETE | `/`, `/{id}` | CRUD com `version`. Documento único por tenant; CNPJ/CPF com dígito verificador no Brasil, Tax ID nos demais países. País pelo cadastro `country`. |
| POST | `/{id}/avaliacoes` | Auditoria: `dataAuditoria` (não futura), `nota` 0-100, `entregasTotal`, `entregasNoPrazo` (≤ total), `observacoes`. |
| POST | `/ia/documento`, `/ia/texto` | Preencher com IA (OCR `CADASTRO_EMPRESA` ou texto). |
| GET | `/relatorio.csv`, `/relatorio.pdf` | Exportação. |

Categorias: `MATERIA_PRIMA`, `EMBALAGEM`, `LOGISTICA`, `EQUIPAMENTOS`, `SERVICOS`, `INSUMOS_AGRICOLAS`, `OUTRO`. Status: `PENDENTE`, `QUALIFICADO`, `CONDICIONAL`, `REPROVADO`, `BLOQUEADO`.

## Score de risco (0-100, calculado)
- Auditoria: sem auditoria 25; senão 40% de (100 − última nota); última auditoria com mais de 12 meses +10.
- Entregas (12 meses): sem registro 10; senão 30% do percentual atrasado.
- Compliance: último screening do mesmo documento (MEDIO +10, ALTO +25, CRITICO +40).
- REPROVADO ou BLOQUEADO: mínimo 80. Limite 100.
"Contratos" é a quantidade informada no cadastro: o EIP ainda não tem tabela de contratos de compra.
