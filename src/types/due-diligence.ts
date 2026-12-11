// Contrato da tela Due Diligence (docs/due-diligence-contract.md). Vocabulário único em português.

export type TipoScreening = 'PEP' | 'KYC' | 'AML' | 'SANCOES';
export type StatusEfetivoScreening = 'PENDENTE' | 'EM_ANALISE' | 'CONCLUIDO' | 'SINALIZADO' | 'EXPIRADO';
export type TipoEntidadePessoa = 'PESSOA' | 'EMPRESA';
export type NivelRisco = 'BAIXO' | 'MEDIO' | 'ALTO' | 'CRITICO';
export type Resolucao = 'APROVAR' | 'REJEITAR' | 'ESCALAR';
export type AbaScreening = 'PENDENTE' | 'CONCLUIDO' | 'SINALIZADO' | 'EXPIRADO';

export interface Screening {
  id: string;
  entityName: string;
  entityType: TipoEntidadePessoa | null;
  entityCountry: string | null;
  entityCountryName?: string | null;
  document: string | null;
  tipoScreening: TipoScreening | null;
  status: StatusEfetivoScreening;
  riskLevel: NivelRisco | null;
  analistaId?: string | null;
  analistaNome?: string | null;
  createdAt: string;
  prazoSla?: string | null;
  diasRestantesSla?: number | null;
  resolucao?: Resolucao | null;
  justificativa?: string | null;
  resolvidoEm?: string | null;
  resolvidoPorNome?: string | null;
  version: number;
}

export interface ScreeningPagina { items: Screening[]; total: number; page: number; size: number; }

export interface ScreeningKpis {
  totalScreenings: number;
  pendentes: number;
  sinalizados: number;
  concluidos: number;
  expirados: number;
  tempoMedioResolucaoDias: number | null;
  semDadosMotivo?: string | null;
}

export interface VerificacaoCadastral { tipo: TipoScreening; status: string; motivo?: string | null; verificadoEm: string; }
export interface SancaoResumo { id: string; listaNome?: string | null; entradaNome?: string | null; confiancaPercentual: number; status: string; }
export interface ScreeningEvento { id: string; evento: string; detalhes?: string | null; usuarioNome?: string | null; ocorridoEm: string; }
export interface ScreeningArquivo { id: string; nome: string; contentType: string; tamanhoBytes: number; enviadoEm: string; }

export interface ScreeningDetalhe {
  screening: Screening;
  verificacoes: VerificacaoCadastral[];
  sancoes: SancaoResumo[];
  historico: ScreeningEvento[];
  arquivos: ScreeningArquivo[];
}

/** Entidade cadastrada (cliente/importador, transportadora ou empresa). `id` = ORIGEM:uuid. */
export interface EntidadeCadastrada {
  id: string;
  origem: 'CLIENTE' | 'TRANSPORTADORA' | 'EMPRESA';
  nome: string;
  tipoPessoa?: TipoEntidadePessoa | null;
  pais?: string | null;
  documento?: string | null;
}

export interface NovaScreeningEntrada {
  entityName: string;
  entityRef?: string | null;
  entityType: TipoEntidadePessoa;
  country: string;
  taxId: string;
  screeningType: TipoScreening;
  analystId?: string | null;
}

export interface ResolucaoEntrada { resolution: Resolucao; justification: string; version: number; analystId?: string | null; }

export interface ScreeningFiltro { q?: string; tipoScreening?: TipoScreening | ''; risco?: NivelRisco | ''; aba?: AbaScreening | ''; }

export const TIPO_SCREENING_LABEL: Record<TipoScreening, string> = { PEP: 'PEP', KYC: 'KYC', AML: 'AML', SANCOES: 'Sanções' };
export const STATUS_SCREENING_LABEL: Record<StatusEfetivoScreening, string> = {
  PENDENTE: 'Pendente', EM_ANALISE: 'Em análise', CONCLUIDO: 'Concluído', SINALIZADO: 'Sinalizado', EXPIRADO: 'Expirado',
};
export const RISCO_LABEL: Record<NivelRisco, string> = { BAIXO: 'Baixo', MEDIO: 'Médio', ALTO: 'Alto', CRITICO: 'Crítico' };
export const RESOLUCAO_LABEL: Record<Resolucao, string> = { APROVAR: 'Aprovar', REJEITAR: 'Rejeitar', ESCALAR: 'Escalar' };
