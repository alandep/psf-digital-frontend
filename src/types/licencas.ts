// ---------------------------------------------------------------------------------------------------------
// Contrato_DTO de Compliance & Licencas (docs/licencas-contract.md). Nomes e chaves em camelCase, identicos
// aos records Java de `compliance.adapter.in.bff.dto.licenca`. Campos opcionais ausentes = Sem_Dados.
// Datas: `aaaa-MM-dd`; datas e horas: ISO-8601 com fuso.
// ---------------------------------------------------------------------------------------------------------

export type LicencaStatus = 'ATIVA' | 'PENDENTE' | 'EM_RENOVACAO' | 'SUSPENSA' | 'VENCIDA' | 'CANCELADA';
export type LicencaTipo =
  | 'EXPORTACAO'
  | 'REGISTRO_ESPECIAL'
  | 'SANITARIA'
  | 'FITOSSANITARIA'
  | 'AMBIENTAL'
  | 'PRODUTOS_CONTROLADOS'
  | 'OUTRAS';
export type Risco = 'MUITO_BAIXO' | 'BAIXO' | 'MEDIO' | 'ALTO' | 'CRITICO';
export type VerificacaoStatus = 'CONFORME' | 'NAO_CONFORME' | 'PENDENTE' | 'EM_ANALISE';
export type VerificacaoTipo =
  | 'DOCUMENTACAO'
  | 'VALIDADE'
  | 'DADOS_OBRIGATORIOS'
  | 'EXIGENCIAS_PAIS'
  | 'RESTRICOES'
  | 'STATUS_OFICIAL';
export type RestricaoSeveridade = 'BAIXA' | 'MEDIA' | 'ALTA' | 'CRITICA';
export type RestricaoTipo =
  | 'EMBARGO'
  | 'PROIBICAO'
  | 'RESTRICAO_SANITARIA'
  | 'RESTRICAO_FITOSSANITARIA'
  | 'SANCAO'
  | 'OUTRA';
export type PlanoAcaoPrioridade = 'BAIXA' | 'MEDIA' | 'ALTA' | 'CRITICA';
export type PlanoAcaoStatus = 'ABERTO' | 'EM_ANDAMENTO' | 'CONCLUIDO' | 'CANCELADO';

/** Ultimo status oficial lido no orgao (consulta somente leitura). */
export interface StatusOficial {
  status: string;
  source: string;
  environment: string;
  queriedAt: string;
}

/** Registro de origem de uma verificacao ou pendencia (a tela abre pelo par kind + id). */
/** Item de combo de /opcoes/* (OpcaoDTO). */
export interface Opcao {
  id: string;
  nome: string;
}

export interface Origem {
  kind: string;
  id: string;
}

export interface LicencaResumo {
  id: string;
  licenseNumber: string;
  officialNumber?: string;
  licenseType: LicencaTipo;
  companyId?: string;
  companyName?: string;
  productId?: string;
  productName?: string;
  destinationCountryCode?: string;
  destinationCountryName?: string;
  regulatoryBodyId?: string;
  regulatoryBodyAcronym?: string;
  effectiveStatus: LicencaStatus;
  expiryDate?: string;
  daysToExpiry?: number;
  complianceScore?: number;
  risk?: Risco;
  officialStatus?: StatusOficial;
  version: number;
}

export interface LicencaPagina {
  content: LicencaResumo[];
  page: number;
  size: number;
  totalElements: number;
}

export interface LicencaKpis {
  ativas: number;
  vencidas: number;
  vencendo30Dias: number;
  naoConformidades: number;
  exportacoesBloqueadas: number;
  scoreComplianceMedio?: number;
}

export interface Verificacao {
  type: VerificacaoTipo;
  status: VerificacaoStatus;
  applicable: boolean;
  riskPoints: number;
  sources: Origem[];
  checkedAt: string;
  checkedBy?: string;
  notes?: string;
}

export interface LicencaDetalhe extends LicencaResumo {
  issueDate?: string;
  responsibleId?: string;
  responsibleName?: string;
  exportId?: string;
  exportReference?: string;
  contractId?: string;
  productCode?: string;
  notes?: string;
  scoreCalculatedAt?: string;
  verificacoes: Verificacao[];
}

export interface ExigenciaPais {
  certificateType: string;
  level: string;
  issuingBody?: string;
  estimatedDays?: number;
  validityMonths?: number;
  currentCertificateId?: string;
  missing: boolean;
}

export interface Restricao {
  id: string;
  countryCode: string;
  countryName?: string;
  productId: string;
  productName?: string;
  type: RestricaoTipo;
  severity: RestricaoSeveridade;
  description: string;
  startDate: string;
  endDate?: string;
  source: string;
  sourceUrl?: string;
}

export interface PlanoAcao {
  id: string;
  title: string;
  description?: string;
  responsibleId: string;
  responsibleName?: string;
  dueDate: string;
  priority: PlanoAcaoPrioridade;
  status: PlanoAcaoStatus;
  version: number;
}

export interface TimelineEvento {
  event: string;
  occurredAt: string;
  userName?: string;
  origin: string;
  details?: string;
}

/** Pendencia da validacao de exportacao, com o registro de origem. */
export interface Issue {
  type: string;
  description: string;
  sourceKind: string;
  sourceId: string;
}

/** Motivo de bloqueio de exportacao (Formula F12). */
export interface MotivoBloqueio {
  rule: string;
  description: string;
  sourceKind: string;
  sourceId: string;
}

export interface ValidacaoExportacao {
  score?: number;
  canProceed: boolean;
  issues: Issue[];
}

export interface ExportacaoBloqueada {
  exportId: string;
  exportReference?: string;
  reasons: MotivoBloqueio[];
}

export interface SincronizacaoResumo {
  consulted: number;
  updated: number;
  withoutIntegration: number;
  failed: number;
  notConfigured: boolean;
}

export interface LicencaEntrada {
  officialNumber?: string;
  licenseType: LicencaTipo;
  companyId: string;
  productId: string;
  destinationCountryCode: string;
  regulatoryBodyId: string;
  issueDate: string;
  expiryDate: string;
  responsibleId?: string;
  exportId?: string;
  contractId?: string;
  notes?: string;
  version?: number;
}
