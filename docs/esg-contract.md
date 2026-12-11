# Contrato: ESG & Sustentabilidade (`/bff/esg/sustentabilidade`)
Tela `/home-logged/esg/sustentabilidade`. RBAC `esg/sustentabilidade`. Módulo `esg` (somente leitura de exportações, embarques, packing list, BL e certificados; grava só `esg_certificacao`, V97).

| Método | Caminho | Descrição |
|---|---|---|
| GET | `/painel?q&rating&rastreabilidade&certificacao` | Pegada total (kg CO₂e), % rastreabilidade completa, certificações ativas, score e rating médios, operações, operações sem peso, operações com fator genérico, breakdown Produção/Transporte. |
| GET | `/operacoes` (mesmos filtros) | Uma linha por exportação não cancelada. `certificacao=NENHUMA` filtra sem certificação. |
| GET/POST/PUT/DELETE | `/certificacoes[/{id}]` | Certificações (`tipo`, `emissor`, `numero`, `validoDe`, `validoAte`, `exportId` e/ou `produtoId`). Número único por tipo; validade ≤ 10 anos. |
| GET | `/opcoes` | Tipos, exportações e produtos para os combos. |
| POST | `/certificacoes/ia/documento`, `/certificacoes/ia/texto` | OCR do certificado (`CERTIFICADO_EXPORTACAO`, tipo mapeado por palavra-chave) ou texto. |
| GET | `/relatorio.csv`, `/relatorio.pdf` | Exportação. |

Tipos: `ORGANICO`, `FAIR_TRADE`, `RAINFOREST`, `CARBON_NEUTRAL`, `ISO_14001`, `BONSUCRO`, `RTRS`, `UTZ`, `GLOBALGAP`, `OUTRA`. Uma certificação vinculada a um produto vale para todas as exportações com esse produto enquanto vigente.

## Metodologia (`esg.domain.CalculoEsg`)
- **Massa**: peso líquido do packing list; senão peso bruto do BL; senão quantidade do embarque ou dos itens em t, kg ou saca de 60 kg. Sem massa, a operação fica fora da pegada ("Sem peso").
- **Produção**: massa × fator kg CO₂e/kg pelo prefixo NCM (medianas de Poore & Nemecek, Science 2018: soja 0,9; café 16,5; carne bovina 60; açúcar 1,8; milho 1,7; minério 0,03 etc.). NCM sem fator usa 1,0 e é sinalizado.
- **Transporte**: toneladas × distância típica Brasil–destino por região (Ásia Leste 20.000 km, Europa 10.000, América do Norte 9.500...) × fator do modal (GLEC v3: marítimo 0,016; aéreo 0,602; rodoviário 0,062; ferroviário 0,022 kg CO₂e/t·km).
- **Rastreabilidade**: invoice, packing list, BL e certificado de exportação vinculados (4/4 completa, 0 não rastreada).
- **Score**: rastreabilidade 10 por item (40) + certificações vigentes (1 = 20, 2+ = 30) + intensidade de carbono (≤0,5 kg/kg 30; ≤1,5 22; ≤3 15; ≤10 8). Rating A ≥ 80, B ≥ 65, C ≥ 50, D ≥ 35, E.
Processamento e embalagem não aparecem no breakdown porque o EIP não registra dados para estimá-los.
