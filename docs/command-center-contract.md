# Contrato: Command Center (`/bff/command-center`)
Tela `/home-logged/command-center`. RBAC `command-center` (`view`, `export`). Módulo `commandcenter`, somente leitura. (O cockpit SaaS do super-admin continua em `/bff/super-admin/saas`.)

| Método | Caminho | Descrição |
|---|---|---|
| GET | `/painel?q&situacao` | Métricas e operações ativas: exportações `CONFIRMADA` cujo último embarque está `PLANEJADO`, `EM_TRANSITO` ou ainda não existe. |
| GET | `/operacoes/{exportId}/timeline` | Marcos com datas reais. |
| GET | `/relatorio.csv`, `/relatorio.pdf` | Exportação. |

## Métricas
- **Operações ativas**: contagem acima.
- **OTIF**: entregas (`ENTREGUE`) dos últimos 12 meses com `ata` ≤ ETA original (ou ETA). Sem entregas: sem dados.
- **Revenue em trânsito**: soma de `total_amount` em USD das operações com embarque `EM_TRANSITO` (`semUsd` conta as de outra moeda).
- **Docs pendentes**: operações sem invoice, packing list, BL ou certificado de exportação.
- **Alertas compliance**: `ComplianceAlertCountPort` (mesma contagem do dashboard principal).
- **Ciclo médio**: dias entre a criação da exportação e a chegada, entregas de 12 meses.

## Situação por operação
- `ATRASADO`: ETA vencido sem chegada, ou ETD vencido com embarque ainda planejado.
- `EM_RISCO`: bloqueio de compliance (`ExportacaoBloqueadaPort`), ETA adiado em relação ao original, `delay_risk_score` ≥ 50, ou documentos incompletos a 7 dias ou menos do ETD.
- `NO_PRAZO`: demais. Risco: ALTO (atrasada ou bloqueada), MEDIO (em risco), BAIXO.

## Timeline
Pedido confirmado (criação), Documentação (invoice + packing list), Embarque (`shipped_at` ou ETD), Trânsito, Chegada (ATA ou ETA prevista), Liquidação financeira (todos os recebimentos `PAGO`). O primeiro marco não concluído é o atual.
A tela atualiza a cada 60 s. "Digital Twin" agrupa as operações por situação.
