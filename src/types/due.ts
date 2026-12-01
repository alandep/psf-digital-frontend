// Tipos da tela DU-E. Contrato: docs/due-contract.md (BFF /bff/due).

// === STATUS ===
export type DueStatus =
  | 'RASCUNHO' | 'VALIDACAO' | 'PRONTO_ENVIO' | 'ENVIADO' | 'RECEBIDO'
  | 'EM_ANALISE' | 'LIBERADO' | 'AVERBADO' | 'CONCLUIDO' | 'REJEITADO';

export type ValidationSeverity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';

export type DueDocType =
  | 'COMMERCIAL_INVOICE' | 'PACKING_LIST' | 'CERTIFICADO_ORIGEM'
  | 'CERTIFICADO_FITOSSANITARIO' | 'BL_AWB' | 'CONTRATO' | 'OUTRO';

export type DueDocStatus = 'VALID' | 'EXPIRED' | 'PENDING' | 'MISSING';

export interface DueStatusOption {
  value: DueStatus;
  label: string;
}

// === DU-E (lista e detalhe) ===
export interface DUE {
  id: string;
  /** Referência interna (ex.: BR202600000017). */
  dueNumber: string;
  /** Número oficial do Portal Único (quando informado). */
  numeroOficial?: string | null;
  exportId?: string | null;
  status: DueStatus;
  statusLabel: string;
  exporterName: string;
  exporterCnpj: string;
  importerName: string;
  destinationCountry: string;
  productName?: string;
  ncm?: string;
  quantity?: number;
  unit?: string;
  totalValue: number;
  currency: string;
  incoterm: string;
  portOrigin: string;
  portDestination: string;
  transportMode: string;
  contractNumber: string;
  invoiceNumber: string;
  completionPercentage: number;
  aiComplianceScore: number;
  rejectionProbability: number;
  createdAt: string;
  updatedAt: string;
  lastSiscomexSync: string | null;
  createdBy: string;
  version: number;
}

/** Campos editáveis do PUT /{id}. */
export type DueUpdateRequest = Partial<Pick<DUE,
  'exporterName' | 'exporterCnpj' | 'importerName' | 'destinationCountry' |
  'portOrigin' | 'portDestination' | 'incoterm' | 'transportMode' |
  'contractNumber' | 'invoiceNumber' | 'currency' | 'totalValue'>> & { version: number };

export type DueCreateRequest = Partial<Omit<DueUpdateRequest, 'version'>>;

export interface DueProduct {
  id?: string;
  dueId?: string;
  productName: string;
  ncm: string;
  quantity: number;
  unit: string;
  unitPrice: number;
  totalValue: number;
  linkedLots: string[];
  /** kg, 3 casas. */
  netWeightKg: number;
  grossWeightKg: number;
}

export type DueAttributeSource = 'USUARIO' | 'IA' | 'OCR' | 'SISCOMEX';

export interface DueAttribute {
  id?: string;
  dueId?: string;
  ncm: string;
  attributeName: string;
  attributeValue: string;
  required: boolean;
  aiSuggested: boolean;
  aiConfidence: number | null;
  source: DueAttributeSource | string;
}

export interface DueDocument {
  id: string;
  dueId: string;
  documentId: string;
  documentType: DueDocType;
  documentNumber: string | null;
  status: DueDocStatus;
  issueDate: string | null;
  linkedAt: string;
  ocrScore?: number | null;
}

export interface DueValidation {
  id: string;
  checkName: string;
  status: 'pass' | 'fail' | 'warning';
  severity: ValidationSeverity;
  message: string;
  suggestion: string | null;
}

export interface DueTimelineEvent {
  id: string;
  status: DueStatus;
  statusLabel?: string;
  date: string;
  user: string;
  integration: string;
  observations: string;
}

export interface DueAuditEntry {
  id: string;
  action: string;
  status?: DueStatus | null;
  user: string;
  timestamp: string;
  details: string;
  integration: string;
  ip: string;
}

export interface AIRecommendation {
  field: string;
  suggestion: string;
  reason: string;
  source: string;
  confidence: number;
  impact: 'HIGH' | 'MEDIUM' | 'LOW';
}

export interface DueAIInsights {
  complianceScore: number;
  rejectionProbability: number;
  bottlenecks: string[];
  suggestions: AIRecommendation[];
  executiveSummary: string;
  model: string;
  generatedAt: string;
  cached: boolean;
}

// === OCR ===
export interface DueOcrSuggestion {
  campo: string;
  valorAtual: string | number | null;
  valorSugerido: string | number | null;
  confianca: number;
}

export interface DueOcrResult {
  score: number;
  needsReview: boolean;
  discrepancies: string[];
  sugestoes: DueOcrSuggestion[];
}

export interface DueUploadResponse {
  documento: DueDocument;
  ocr?: DueOcrResult | null;
}

// === Filtros, métricas e opções ===
export interface DueFilters {
  q?: string;
  status?: DueStatus | '';
  exportador?: string;
  pais?: string;
  produto?: string;
  porto?: string;
  inicio?: string | null;
  fim?: string | null;
}

export interface DueMetrics {
  total: number;
  rascunhos: number;
  enviadas: number;
  aprovadas: number;
  rejeitadas?: number;
  scoreMedio: number;
}

export interface DueOptions {
  exportadores: string[];
  paises: string[];
  produtos: string[];
  portos: string[];
  status: DueStatusOption[];
}

export interface DueStatusChangeRequest {
  status: DueStatus;
  numeroOficial?: string;
  observacao?: string;
}

export interface DueDownload {
  blob: Blob;
  filename: string;
}

/** Transições manuais permitidas (docs/due-contract.md §2). */
export const DUE_TRANSITIONS: Partial<Record<DueStatus, DueStatus[]>> = {
  RASCUNHO: ['VALIDACAO'],
  VALIDACAO: ['RASCUNHO', 'PRONTO_ENVIO'],
  PRONTO_ENVIO: ['ENVIADO'],
};
