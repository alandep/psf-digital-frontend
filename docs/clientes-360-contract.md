# Contrato: Clientes Visão 360 (`/bff/clientes-360`)
Tela `/home-logged/clientes/visao-360`. RBAC `clientes/visao-360` (`view`, `create`, `edit`, `export`). Usa a tabela canônica `customer` (estendida em V94), a mesma de Exportações, Due Diligence e Construtor de Telas.

## Endpoints
| Método | Caminho | Descrição |
|---|---|---|
| GET | `?q&pais&segmento&status` | Lista com receita, exportações ativas, score de risco, oportunidades e pipeline. |
| GET | `/kpis?q&pais&segmento&status` | Total de clientes, receita total, exportações ativas, score médio de risco, oportunidades abertas e pipeline total. |
| GET | `/segmentos` | `AGRO`, `TRADING`, `INDUSTRIA`, `VAREJO`, `SERVICOS`, `DISTRIBUIDOR`, `OUTRO`. |
| GET | `/{id}` | Detalhe com exportações recentes, recebíveis, oportunidades e interações. |
| POST / PUT | `/` , `/{id}` | Cadastro e edição (PUT com `version`, 409 se divergente). CNPJ/CPF validado por dígito verificador; Tax ID livre para estrangeiros. 422 `errors[{field,message}]`. |
| POST | `/{id}/interacoes` | Registra interação (ligação, e-mail, reunião, nota). |
| POST | `/ocr` (multipart `file`) | "Preencher com IA": OCR `CADASTRO_EMPRESA` via Gemini; devolve só sugestões, o usuário confirma. |
| GET | `/relatorio.csv`, `/relatorio.pdf` | Exportação gerada no servidor com os filtros atuais. |

## Regras de cálculo
- **Receita**: soma das exportações em USD não canceladas.
- **Exportações Ativas** (no lugar de "Contratos Ativos", pois não há tabela de contratos): exportações não concluídas nem canceladas.
- **Score de risco** (0-100): último screening do mesmo documento (BAIXO 10, MEDIO 40, ALTO 70, CRITICO 95) + 10 por recebível vencido (máx. 30). Sem screening e sem atraso: `null` ("Sem dados").
- **Oportunidades**: ligadas por `cliente_id` ou pelo CNPJ de `crm_cliente` igual ao documento do cliente.
