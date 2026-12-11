// Contrato da tela Regulamentações (docs/regulamentacoes-contract.md). Mesmas chaves dos DTOs do BFF.

export type RegulamentacaoCategoria =
  | 'ADUANEIRA' | 'FISCAL' | 'SANITARIA' | 'FITOSSANITARIA' | 'AMBIENTAL' | 'CAMBIAL'
  | 'SEGURANCA_ALIMENTAR' | 'QUALIDADE' | 'ESG' | 'CERTIFICACOES' | 'ROTULAGEM' | 'EMBALAGEM';
export type RegulamentacaoTipo =
  | 'LEI' | 'DECRETO' | 'RESOLUCAO' | 'PORTARIA' | 'INSTRUCAO_NORMATIVA' | 'NORMA_TECNICA'
  | 'ACORDO_COMERCIAL' | 'POLITICA_INTERNA' | 'EXIGENCIA_CLIENTE' | 'OUTRO';
export type RegulamentacaoStatus =
  | 'RASCUNHO' | 'EM_REVISAO' | 'ATIVA' | 'SUSPENSA' | 'REVOGADA' | 'EXPIRADA' | 'SUBSTITUIDA' | 'ARQUIVADA';
export type Criticidade = 'BAIXA' | 'MEDIA' | 'ALTA' | 'CRITICA';
export type Permitido = 'SIM' | 'CONDICIONAL' | 'NAO';
export type ComplianceMatriz = 'CONFORME' | 'PENDENTE' | 'NAO_CONFORME';
export type OcrStatus = 'NAO_EXECUTADO' | 'CONCLUIDO' | 'FALHA' | 'SEM_FRANQUIA';

export interface Regulamentacao {
  id: string;
  numeroOficial: string;
  titulo: string;
  descricao?: string | null;
  paisCodigo: string;
  paisNome?: string | null;
  orgaoReguladorId: string;
  orgaoSigla?: string | null;
  orgaoNome?: string | null;
  categoria: RegulamentacaoCategoria;
  tipo: RegulamentacaoTipo;
  status: RegulamentacaoStatus;
  statusEfetivo: RegulamentacaoStatus;
  criticidade: Criticidade;
  dataPublicacao?: string | null; // aaaa-MM-dd
  vigenciaInicio: string;
  vigenciaFim?: string | null;
  produtosAfetados: string[];
  ncmAfetados: string[];
  fonteOficial: string;
  urlOficial: string;
  scoreRisco: number;
  operacoesAfetadas: number;
  version: number;
}

export interface RegulamentacaoPagina {
  items: Regulamentacao[];
  total: number;
  page: number;
  size: number;
}

export interface RegulamentacaoKpis {
  regulamentacoesAtivas: number;
  alteracoesRecentes: number;
  operacoesImpactadas: number;
  naoConformidades: number;
  riscosCriticos: number;
  obrigacoesProxVencimento: number;
  paisesMonitorados: number;
  produtosComPendencias: number;
}

export interface RegistroAfetado { id: string; rotulo: string; }

export interface MotorImpactoResultado {
  exportacoesAfetadas: RegistroAfetado[];
  embarquesAfetados: RegistroAfetado[];
  licencasAfetadas: RegistroAfetado[];
  certificadosAfetados: RegistroAfetado[];
  exigenciasNaoCobertas: number;
  custoEstimado: number | null;
  prazoAdaptacao: string | null;
  semDados: Partial<Record<string, string>>;
  mensagem?: string | null;
}

export interface RegulamentacaoEvento {
  id: string;
  evento: string;
  campo?: string | null;
  valorAnterior?: string | null;
  valorNovo?: string | null;
  usuarioNome?: string | null;
  ocorridoEm: string;
}

export interface RegulamentacaoArquivo {
  id: string;
  nome: string;
  contentType: string;
  tamanhoBytes: number;
  ocrStatus: OcrStatus;
  enviadoEm: string;
}

export interface RegulamentacaoDetalhe {
  regulamentacao: Regulamentacao;
  historico: RegulamentacaoEvento[];
  arquivos: RegulamentacaoArquivo[];
  impacto: MotorImpactoResultado;
}

export interface MatrizReferencia { kind: string; id: string; rotulo: string; }

export interface MatrizPaisProdutoLinha {
  paisCodigo: string;
  pais: string | null;
  produtoId: string;
  produto: string | null;
  permitido: Permitido | null;
  certificados: number;
  licencas: number;
  risco: Criticidade | null;
  compliance: ComplianceMatriz | null;
  semDados?: string | null;
  referencias: MatrizReferencia[];
}

export interface MatrizPagina {
  items: MatrizPaisProdutoLinha[];
  total: number;
  page: number;
  size: number;
}

export interface Opcao<T extends string = string> { value: T; label: string; }

export interface RegulamentacaoOpcoes {
  categorias: Opcao<RegulamentacaoCategoria>[];
  tipos: Opcao<RegulamentacaoTipo>[];
  status: Opcao<RegulamentacaoStatus>[];
  criticidades: Opcao<Criticidade>[];
}

/** Arquivo enviado em "Preencher com IA"; vinculado ao cadastro no POST. */
export interface ArquivoRascunho { id: string; nome: string; contentType: string; tamanhoBytes: number; }

/** Corpo de POST/PUT. Os nomes são os mesmos dos campos de erro do envelope 422. */
export interface RegulamentacaoEntrada {
  officialNumber: string;
  title: string;
  description?: string;
  country: string;
  regulatoryBodyId: string;
  category: RegulamentacaoCategoria;
  regulationType: RegulamentacaoTipo;
  status: RegulamentacaoStatus;
  criticality: Criticidade;
  publicationDate?: string | null;
  effectiveStartDate: string;
  effectiveEndDate?: string | null;
  officialSource: string;
  officialUrl: string;
  affectedProducts: string[];
  affectedNcms: string[];
  attachment?: ArquivoRascunho | null;
  version?: number;
}

/** Sugestão de OCR: `value` já é o valor do controle (id do combo, código ou data ISO). */
export interface SugestaoOcr { field: string; readText: string; value: string | null; warning?: string | null; }

export interface OcrResultado {
  ocrStatus: OcrStatus;
  score: number;
  needsReview: boolean;
  messages: string[];
  suggestions: SugestaoOcr[];
  attachment?: ArquivoRascunho | null;
}

export interface IaResumo {
  summary: string;
  suggestions: string[];
  model?: string | null;
  generatedAt?: string | null;
  cached: boolean;
}

export interface RegulamentacaoFiltro {
  q?: string;
  categoria?: RegulamentacaoCategoria | '';
  tipo?: RegulamentacaoTipo | '';
  status?: RegulamentacaoStatus | '';
  pais?: string;
  produtoId?: string;
  criticidade?: Criticidade | '';
}

export const CATEGORIA_LABEL: Record<RegulamentacaoCategoria, string> = {
  ADUANEIRA: 'Aduaneira', FISCAL: 'Fiscal', SANITARIA: 'Sanitária', FITOSSANITARIA: 'Fitossanitária',
  AMBIENTAL: 'Ambiental', CAMBIAL: 'Cambial', SEGURANCA_ALIMENTAR: 'Segurança alimentar', QUALIDADE: 'Qualidade',
  ESG: 'ESG', CERTIFICACOES: 'Certificações', ROTULAGEM: 'Rotulagem', EMBALAGEM: 'Embalagem',
};
export const TIPO_LABEL: Record<RegulamentacaoTipo, string> = {
  LEI: 'Lei', DECRETO: 'Decreto', RESOLUCAO: 'Resolução', PORTARIA: 'Portaria',
  INSTRUCAO_NORMATIVA: 'Instrução normativa', NORMA_TECNICA: 'Norma técnica', ACORDO_COMERCIAL: 'Acordo comercial',
  POLITICA_INTERNA: 'Política interna', EXIGENCIA_CLIENTE: 'Exigência de cliente', OUTRO: 'Outro',
};
export const STATUS_LABEL: Record<RegulamentacaoStatus, string> = {
  RASCUNHO: 'Rascunho', EM_REVISAO: 'Em revisão', ATIVA: 'Ativa', SUSPENSA: 'Suspensa', REVOGADA: 'Revogada',
  EXPIRADA: 'Expirada', SUBSTITUIDA: 'Substituída', ARQUIVADA: 'Arquivada',
};
export const CRITICIDADE_LABEL: Record<Criticidade, string> = {
  BAIXA: 'Baixa', MEDIA: 'Média', ALTA: 'Alta', CRITICA: 'Crítica',
};
export const PERMITIDO_LABEL: Record<Permitido, string> = { SIM: 'SIM', CONDICIONAL: 'CONDICIONAL', NAO: 'NÃO' };
export const COMPLIANCE_LABEL: Record<ComplianceMatriz, string> = {
  CONFORME: 'Conforme', PENDENTE: 'Pendente', NAO_CONFORME: 'Não conforme',
};
