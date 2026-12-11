// Contrato do construtor de telas (docs/construtor-telas-contract.md).

export type TipoCampo =
  | 'TEXTO' | 'TEXTO_LONGO' | 'NUMERO' | 'MOEDA' | 'PERCENTUAL' | 'DATA' | 'BOOLEANO' | 'SELECAO' | 'EMAIL'
  | 'TELEFONE' | 'CPF' | 'CNPJ' | 'CPF_CNPJ' | 'CEP' | 'NCM' | 'REFERENCIA';
export type FonteReferencia = 'PAIS' | 'PORTO' | 'CLIENTE' | 'PRODUTO' | 'EXPORTACAO' | 'TRANSPORTADORA' | 'INCOTERM' | 'MOEDA' | 'UNIDADE';
export type StatusTela = 'RASCUNHO' | 'PUBLICADA' | 'ARQUIVADA';

export interface CampoTela {
  chave: string;
  rotulo: string;
  tipo: TipoCampo;
  obrigatorio: boolean;
  largura: 1 | 2;
  fonte?: FonteReferencia | null;
  opcoes: string[];
  secao?: string | null;
  ajuda?: string | null;
}

export interface DefinicaoTela { campos: CampoTela[]; colunas: string[]; }

export interface TelaGerada {
  id: string;
  nome: string;
  descricao?: string | null;
  icone: string;
  status: StatusTela;
  origem: 'MANUAL' | 'IA' | 'MODELO';
  definicao: DefinicaoTela;
  version: number;
  criadoPorNome?: string | null;
  createdAt: string;
  updatedAt: string;
  totalRegistros: number;
}

export interface TelaEntrada {
  nome: string;
  descricao?: string | null;
  icone: string;
  status: StatusTela;
  origem: 'MANUAL' | 'IA' | 'MODELO';
  campos: CampoTela[];
  colunas: string[];
  version?: number;
}

export interface RascunhoTela { nome: string; descricao: string; icone: string; definicao: DefinicaoTela; origem: 'IA' | 'MODELO'; avisos: string[]; }
export interface ExemploTela { id: string; nome: string; descricao: string; icone: string; prompt: string; rascunho: RascunhoTela; }

export interface RegistroTela { id: string; dados: Record<string, unknown>; version: number; criadoPorNome?: string | null; createdAt: string; updatedAt: string; }
export interface PaginaRegistros { items: RegistroTela[]; total: number; page: number; size: number; }
export interface OpcaoReferencia { value: string; nome: string; codigo?: string | null; }

export const TIPO_CAMPO_LABEL: Record<TipoCampo, string> = {
  TEXTO: 'Texto', TEXTO_LONGO: 'Texto longo', NUMERO: 'Número', MOEDA: 'Valor (moeda)', PERCENTUAL: 'Percentual',
  DATA: 'Data (calendário)', BOOLEANO: 'Sim/Não', SELECAO: 'Lista de opções', EMAIL: 'E-mail', TELEFONE: 'Telefone',
  CPF: 'CPF', CNPJ: 'CNPJ', CPF_CNPJ: 'CPF ou CNPJ', CEP: 'CEP', NCM: 'NCM', REFERENCIA: 'Cadastro do EIP (combo)',
};
export const FONTE_LABEL: Record<FonteReferencia, string> = {
  PAIS: 'Países', PORTO: 'Portos', CLIENTE: 'Clientes / Importadores', PRODUTO: 'Produtos', EXPORTACAO: 'Exportações',
  TRANSPORTADORA: 'Transportadoras', INCOTERM: 'Incoterms', MOEDA: 'Moedas', UNIDADE: 'Unidades',
};
export const STATUS_TELA_LABEL: Record<StatusTela, string> = { RASCUNHO: 'Rascunho', PUBLICADA: 'Publicada', ARQUIVADA: 'Arquivada' };
