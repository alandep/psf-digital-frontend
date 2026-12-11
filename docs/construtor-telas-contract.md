# Contrato — Construtor de Telas (`/bff/construtor`)

RBAC `construtor/nova-tela` (`create`) e `construtor/minhas-telas` (`view`, `edit`, `delete`, `export`). Telas e registros ficam em `tela_gerada` e `tela_gerada_registro` (V93) com `organization_id` e RLS FORCE: um tenant nunca lê, lista ou grava telas de outro.

| Método | Caminho | Descrição |
|---|---|---|
| GET | `/exemplos` | 5 modelos didáticos: Cadastro de Importador, Pedido de Exportação, Checklist de Documentos, Controle de Embarque, Registro de Ocorrência. |
| POST | `/ia/gerar` | `{prompt}` → rascunho `{nome, descricao, icone, definicao, origem: IA|MODELO, avisos}`. Não salva. |
| GET | `/referencias/{fonte}?q` | Combo de um cadastro do EIP: `PAIS`, `PORTO`, `CLIENTE`, `PRODUTO`, `EXPORTACAO`, `TRANSPORTADORA`, `INCOTERM`, `MOEDA`, `UNIDADE`. |
| GET/POST/PUT/DELETE | `/telas[/{id}]` | CRUD. Corpo `{nome, descricao, icone, status: RASCUNHO|PUBLICADA|ARQUIVADA, origem, campos[], colunas[], version}`. Nome único por tenant. |
| GET | `/telas/{id}/registros?q,page,size` | Registros (busca em todo o conteúdo). |
| POST/PUT/DELETE | `/telas/{id}/registros[/{registroId}]` | `{dados, version}`. Só em tela PUBLICADA. 422 com `errors[{field,message}]`. |
| GET | `/telas/{id}/registros.csv` | CSV no servidor (anti-injeção de fórmula). |

## Esquema fechado do campo

`{chave (camelCase, 2-40), rotulo, tipo, obrigatorio, largura 1|2, fonte (só REFERENCIA), opcoes (só SELECAO, 2-30), secao, ajuda}`, até 40 campos e 8 colunas na listagem.

Tipos: `TEXTO`, `TEXTO_LONGO`, `NUMERO`, `MOEDA`, `PERCENTUAL`, `DATA` (calendário + digitação), `BOOLEANO`, `SELECAO`, `EMAIL`, `TELEFONE`, `CPF`, `CNPJ`, `CPF_CNPJ`, `CEP`, `NCM` (máscaras e validação no front e no servidor), `REFERENCIA` (combo; o servidor confere que o item existe no cadastro do tenant).

## IA

O Vertex AI (`AnalyzeUseCase`, task `CHAT`) recebe o esquema e trata o pedido como dado. A resposta passa por `DefinicaoTela.normalizar`: tipo desconhecido vira Texto, cadastro desconhecido é descartado, chaves duplicadas são renumeradas, `<>` e caracteres de controle são removidos. Nada da IA vira código, SQL ou HTML. Sem IA ou com resposta inválida, o planejador local escolhe o modelo didático mais aderente.
