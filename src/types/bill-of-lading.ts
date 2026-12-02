// Tipos da tela Bill of Lading. Contrato: docs/bill-of-lading-contract.md (BFF /bff/bills-of-lading).

export type BLType = 'OBL' | 'SWB' | 'TBL';
export type BLStatus = 'DRAFT' | 'ISSUED' | 'SURRENDERED' | 'RELEASED';
export type BLSeverity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';

/** Datas sempre como string ISO (yyyy-MM-dd ou timestamp). */
export interface BillOfLading {
  id: string;
  blNumber: string;
  type: BLType;
  typeLabel?: string;
  shipper: string;
  consigneeId?: string | null;
  consignee: string;
  notifyPartyId?: string | null;
  notifyParty: string;
  vesselId?: string | null;
  vessel: string;
  voyage: string;
  carrierId?: string | null;
  portLoading: string;
  portDischarge: string;
  placeDelivery: string;
  containers: string[];
  description: string;
  grossWeight: number;
  measurement: number;
  freightTerms: string;
  status: BLStatus;
  statusLabel?: string;
  issueDate: string | null;
  shippedOnBoard: string | null;
  linkedExportId: string | null;
  linkedExportNumber?: string | null;
  linkedInvoiceId: string | null;
  linkedInvoiceNumber?: string | null;
  linkedDueId?: string | null;
  linkedDueNumber?: string | null;
  linkedEmbarqueId?: string | null;
  complianceScore: number;
  createdAt: string;
  updatedAt: string;
  createdBy: string;
  observations: string;
  version: number;
}

/** Corpo do PUT. O backend resolve nomes a partir dos ids. */
export interface BLWriteRequest {
  blNumber?: string | null;
  type: BLType;
  shipper?: string | null;
  consigneeId?: string | null;
  notifyPartyId?: string | null;
  vesselId?: string | null;
  voyage?: string | null;
  carrierId?: string | null;
  portLoading?: string | null;
  portDischarge?: string | null;
  placeDelivery?: string | null;
  containers: string[];
  description?: string | null;
  grossWeight: number;
  measurement: number;
  freightTerms?: string | null;
  issueDate?: string | null;
  shippedOnBoard?: string | null;
  linkedExportId?: string | null;
  linkedInvoiceId?: string | null;
  linkedDueId?: string | null;
  linkedEmbarqueId?: string | null;
  observations?: string | null;
  version?: number;
}

export interface BLMetrics {
  totalBLs: number;
  emitidos: number;
  pendentes: number;
  surrendered: number;
}

/** Filtros enviados como query params do BFF. */
export interface BLFilters {
  q?: string;
  tipo?: string;
  status?: string;
  inicio?: string;
  fim?: string;
}

export interface BLOption {
  value: string;
  label: string;
}

export interface BLOptions {
  tipos: BLOption[];
  status: BLOption[];
  termosFrete: BLOption[];
}

export interface BLStatusChangeRequest {
  status: BLStatus;
}

export interface BLValidation {
  id?: string;
  checkName: string;
  status: 'pass' | 'fail' | 'warning';
  severity: BLSeverity;
  message: string;
  suggestion?: string | null;
  /** true para a conferência cruzada com invoice/packing list/DU-E. */
  crossCheck?: boolean;
}

export interface BLTimelineEvent {
  id: string;
  event: string;
  date: string;
  user: string | null;
  origin?: string | null;
  observations?: string | null;
}

export interface BLOcrSugestao {
  campo: string;
  valorAtual: string | null;
  valorSugerido: string | null;
  confianca: number;
}

export interface BLOcr {
  score: number;
  needsReview: boolean;
  discrepancies: string[];
  sugestoes: BLOcrSugestao[];
}

export interface BLDocument {
  id: string;
  kind?: string;
  documentType: string | null;
  documentNumber: string | null;
  status?: string | null;
  mime?: string | null;
  sizeBytes?: number | null;
  fileName?: string | null;
  createdAt?: string | null;
  ocrSummary?: BLOcr | null;
}

export interface BLUploadResponse {
  documento: BLDocument;
  ocr: BLOcr;
}

export interface BLAlert {
  severity: BLSeverity;
  message: string;
}

export interface BLSuggestion {
  field: string;
  suggestion: string;
  reason: string;
  source: string;
  confidence: number;
  impact: string;
}

export interface BLAIInsights {
  complianceScore: number;
  alerts: BLAlert[];
  suggestions: BLSuggestion[];
  executiveSummary: string;
  model?: string | null;
  generatedAt?: string | null;
  cached?: boolean;
}

export interface BLDownload {
  blob: Blob;
  filename: string;
}
