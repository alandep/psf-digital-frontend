// Tipos da tela Packing List. Contrato: docs/packing-list-contract.md (BFF /bff/packing-lists).

export type PackingListStatus = 'RASCUNHO' | 'PENDENTE_VALIDACAO' | 'VALIDADO' | 'APROVADO' | 'VINCULADO_EMBARQUE' | 'FINALIZADO';
export type PackingListSeverity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';

export interface PackingListItem {
  id?: string;
  packingListId?: string;
  productId?: string | null;
  productName: string;
  description: string;
  ncm: string;
  quantity: number;
  unit: string;
  netWeight: number;
  grossWeight: number;
  /** Código do tipo de embalagem (SACARIA, BIG_BAG, ...). */
  packageType: string;
  packageTypeLabel?: string | null;
  packageCount: number;
  dimensions: string;
  marks: string;
}

/** Datas sempre como string ISO (yyyy-MM-dd ou timestamp). */
export interface PackingList {
  id: string;
  packingListNumber: string;
  linkedInvoice: string;
  linkedInvoiceId: string;
  exporter: string;
  exporterCnpj: string;
  buyerId?: string | null;
  buyer: string;
  buyerCountry: string;
  portOrigin: string;
  portDestination: string;
  totalPackages: number;
  totalGrossWeight: number;
  totalNetWeight: number;
  totalVolume: number;
  status: PackingListStatus;
  statusLabel?: string;
  completenessScore: number;
  linkedEmbarqueId: string;
  linkedEmbarqueNumber: string;
  invoiceGrossWeight: number;
  invoiceNetWeight: number;
  weightDiscrepancyPercent: number;
  issueDate: string | null;
  createdAt: string;
  updatedAt: string;
  createdBy: string;
  observations: string;
  version: number;
}

/** Corpo do PUT do cabeçalho. O backend resolve nomes a partir dos ids. */
export interface PackingListWriteRequest {
  linkedInvoiceId?: string | null;
  buyerId?: string | null;
  buyerCountry?: string | null;
  portOrigin?: string | null;
  portDestination?: string | null;
  issueDate?: string | null;
  observations?: string | null;
  version?: number;
}

export interface PackingListMetrics {
  totalPackingLists: number;
  pendentesValidacao: number;
  scoreCompletudeMedia: number;
  vinculadosEmbarques: number;
}

/** Filtros enviados como query params do BFF. */
export interface PackingListFilters {
  q?: string;
  status?: string;
  comprador?: string;
  inicio?: string;
  fim?: string;
}

export interface PackingListOption {
  value: string;
  label: string;
}

export interface PackingListOptions {
  status: PackingListOption[];
  tiposEmbalagem: PackingListOption[];
  /** Nomes (string) ou pares valor/rótulo. */
  compradores: (string | PackingListOption)[];
}

export interface PackingListStatusChangeRequest {
  status: PackingListStatus;
  embarqueId?: string;
}

export interface PackingListValidation {
  id?: string;
  checkName: string;
  status: 'pass' | 'fail' | 'warning';
  severity: PackingListSeverity;
  message: string;
  suggestion?: string | null;
}

export interface PackingListTimelineEvent {
  id: string;
  event: string;
  date: string;
  user: string | null;
  origin?: string | null;
  observations?: string | null;
}

export interface PackingListOcrSugestao {
  campo: string;
  valorAtual: string | null;
  valorSugerido: string | null;
  confianca: number;
}

export interface PackingListOcr {
  score: number;
  needsReview: boolean;
  discrepancies: string[];
  sugestoes: PackingListOcrSugestao[];
}

export interface PackingListDocument {
  id: string;
  /** ARQUIVO para o arquivo; RELACIONADO para os demais. */
  kind?: string;
  documentType: string | null;
  documentNumber: string | null;
  status?: string | null;
  mime?: string | null;
  sizeBytes?: number | null;
  fileName?: string | null;
  createdAt?: string | null;
  ocrSummary?: PackingListOcr | null;
}

export interface PackingListUploadResponse {
  documento: PackingListDocument;
  ocr: PackingListOcr;
}

export interface PackingListAlert {
  severity: PackingListSeverity;
  message: string;
}

export interface PackingListSuggestion {
  field: string;
  suggestion: string;
  reason: string;
  source: string;
  confidence: number;
  impact: string;
}

export interface PackingListAIInsights {
  completenessScore: number;
  weightDiscrepancyPercent: number;
  alerts: PackingListAlert[];
  suggestions: PackingListSuggestion[];
  executiveSummary: string;
  model?: string | null;
  generatedAt?: string | null;
  cached?: boolean;
}

export interface PackingListDownload {
  blob: Blob;
  filename: string;
}
