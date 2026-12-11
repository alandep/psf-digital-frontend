// Contrato da tela Sanções (docs/sancoes-contract.md).

export type TipoEntidadeSancao = 'PESSOA_JURIDICA' | 'PESSOA_FISICA' | 'EMBARCACAO' | 'AERONAVE';
export type StatusVerificacaoSancao = 'MATCH_CONFIRMADO' | 'MATCH_POTENCIAL' | 'EM_ANALISE' | 'FALSO_POSITIVO' | 'SEM_MATCH';
export type OrigemLista = 'IMPORTADA' | 'CADASTRADA' | 'FONTE_OFICIAL';
export type CodigoLista = 'OFAC_SDN' | 'UE' | 'ONU' | 'UK' | 'OUTRA';

export interface ListaSancoes {
  id: string;
  codigo: CodigoLista;
  nome: string;
  origem: OrigemLista;
  fonteUrl?: string | null;
  ultimaAtualizacao?: string | null;
  ativa: boolean;
  totalEntradas: number;
  version: number;
}

export interface VerificacaoSancao {
  id: string;
  entidadeNome: string;
  entidadeDocumento?: string | null;
  entidadeTipo: TipoEntidadeSancao;
  entidadePais?: string | null;
  listaId?: string | null;
  listaNome?: string | null;
  entradaListaId?: string | null;
  entradaNome?: string | null;
  entradaMotivo?: string | null;
  confiancaPercentual: number;
  status: StatusVerificacaoSancao;
  ultimaVerificacao: string;
  decididoPorNome?: string | null;
  decididoEm?: string | null;
  justificativa?: string | null;
  screeningId?: string | null;
  version: number;
}

export interface VerificacaoPagina { items: VerificacaoSancao[]; total: number; page: number; size: number; naoConfigurado?: string | null; }

export interface SancoesKpis {
  entidadesMonitoradas: number;
  matchesEncontrados: number;
  listasAtivas: number;
  ultimaVerificacao: string | null;
  semDadosMotivo?: string | null;
}

export interface SancoesEvento { id: string; evento: string; origem?: string | null; numeroEntradas?: number | null; hashArquivo?: string | null; usuarioNome?: string | null; ocorridoEm: string; }
export interface VerificacaoDetalhe { verificacao: VerificacaoSancao; historico: SancoesEvento[]; }
export interface Importacao { importadas: number; rejeitadas: number; linhasRejeitadas: { linha: number; motivo: string }[]; duplicadasFundidas: number; aplicada: boolean; }
export interface LayoutImportacao { colunas: string[]; separador: string; separadorMultiplos: string; tamanhoMaximoBytes: number; }

export interface NovaVerificacaoEntrada { entityName: string; taxId?: string | null; country?: string | null; entityType: TipoEntidadeSancao; }
export interface ListaEntrada { codigo?: CodigoLista; nome?: string; origem?: OrigemLista; fonteUrl?: string | null; ativa?: boolean; version?: number; }
export interface SancoesFiltro { q?: string; listaId?: string; status?: StatusVerificacaoSancao | ''; tipoEntidade?: TipoEntidadeSancao | ''; }

export const TIPO_ENTIDADE_LABEL: Record<TipoEntidadeSancao, string> = {
  PESSOA_JURIDICA: 'Pessoa jurídica', PESSOA_FISICA: 'Pessoa física', EMBARCACAO: 'Embarcação', AERONAVE: 'Aeronave',
};
export const STATUS_SANCAO_LABEL: Record<StatusVerificacaoSancao, string> = {
  MATCH_CONFIRMADO: 'Match confirmado', MATCH_POTENCIAL: 'Match potencial', EM_ANALISE: 'Em análise',
  FALSO_POSITIVO: 'Falso positivo', SEM_MATCH: 'Sem match',
};
export const CODIGO_LISTA_LABEL: Record<CodigoLista, string> = {
  OFAC_SDN: 'OFAC SDN (EUA)', UE: 'União Europeia', ONU: 'Conselho de Segurança da ONU', UK: 'Reino Unido (OFSI)', OUTRA: 'Outra',
};
export const ORIGEM_LISTA_LABEL: Record<OrigemLista, string> = { IMPORTADA: 'Importada (CSV)', CADASTRADA: 'Cadastrada', FONTE_OFICIAL: 'Fonte oficial (URL)' };
