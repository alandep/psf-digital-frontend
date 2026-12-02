// Tipos da tela Commercial Invoice. Contrato: docs/invoice-contract.md (BFF /bff/invoices).

export type InvoiceStatus = 'RASCUNHO' | 'GERADA' | 'EDITADA' | 'VALIDADA' | 'APROVADA' | 'ENVIADA' | 'UTILIZADA' | 'ARQUIVADA';
export type Severity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';

/** Datas sempre como string ISO (yyyy-MM-dd ou timestamp). */
export interface Invoice {
  id: string;
  invoiceNumber: string;
  status: InvoiceStatus;
  statusLabel?: string;
  exporterName: string | null;
  exporterCnpj: string | null;
  buyerId?: string | null;
  buyerName: string | null;
  buyerAddress: string | null;
  buyerCountry: string | null;
  portOrigin: string | null;
  portDestination: string | null;
  incoterm: string | null;
  paymentMethod: string | null;
  paymentMethodLabel?: string | null;
  saleCondition: string | null;
  saleConditionLabel?: string | null;
  currency: string | null;
  exchangeRate: number | null;
  exchangeRateDate?: string | null;
  exchangeRateSource?: 'BCB_PTAX' | 'MANUAL' | null;
  issueDate: string | null;
  subtotal: number;
  freight: number;
  insurance: number;
  discount: number;
  otherExpenses: number;
  totalValue: number;
  totalNetWeight?: number;
  totalGrossWeight?: number;
  totalQuantity: number;
  contractNumber?: string | null;
  exportId?: string | null;
  dueId?: string | null;
  linkedExportNumber?: string | null;
  linkedDueNumber?: string | null;
  packingListNumber?: string | null;
  completionPercentage: number;
  docScore: number | null;
  rejectionProbability: number | null;
  createdBy?: string | null;
  createdAt: string;
  updatedAt: string;
  version: number;
}

/** Corpo de PUT do cabeçalho. O backend resolve nomes/endereço a partir dos ids. */
export interface InvoiceWriteRequest {
  invoiceNumber?: string | null;
  exporterName?: string | null;
  exporterCnpj?: string | null;
  buyerId?: string | null;
  buyerAddress?: string | null;
  buyerCountry?: string | null;
  portOrigin?: string | null;
  portDestination?: string | null;
  incoterm?: string | null;
  paymentMethod?: string | null;
  saleCondition?: string | null;
  currency?: string | null;
  exchangeRate?: number | null;
  exchangeRateDate?: string | null;
  exchangeRateSource?: 'BCB_PTAX' | 'MANUAL' | null;
  issueDate?: string | null;
  freight?: number | null;
  insurance?: number | null;
  discount?: number | null;
  otherExpenses?: number | null;
  contractNumber?: string | null;
  exportId?: string | null;
  dueId?: string | null;
  packingListNumber?: string | null;
  version?: number;
}

export interface InvoiceProduct {
  id?: string;
  invoiceId?: string;
  productId: string | null;
  productName: string | null;
  commercialDescription: string | null;
  technicalDescription?: string | null;
  ncm: string | null;
  quantity: number;
  unit: string | null;
  netWeightKg: number;
  grossWeightKg: number;
  unitPrice: number;
  totalValue?: number;
  countryOrigin: string | null;
  lot?: string | null;
}

export interface InvoiceRelatedDoc {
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
  ocrSummary?: InvoiceOcr | null;
}

export interface InvoiceRelatedDocRequest {
  documentType: string;
  documentNumber: string;
  status?: string | null;
}

export interface InvoiceValidation {
  id?: string;
  checkName: string;
  status: 'pass' | 'fail' | 'warning';
  severity: Severity;
  message: string;
  suggestion?: string | null;
}

export interface InvoiceTimelineEvent {
  id: string;
  event: string;
  date: string;
  user: string | null;
  origin?: string | null;
  observations?: string | null;
}

export interface InvoiceOcrSugestao {
  campo: string;
  valorAtual: string | null;
  valorSugerido: string | null;
  confianca: number;
}

export interface InvoiceOcr {
  score: number;
  needsReview: boolean;
  discrepancies: string[];
  sugestoes: InvoiceOcrSugestao[];
}

export interface InvoiceUploadResponse {
  documento: InvoiceRelatedDoc;
  ocr: InvoiceOcr;
}

export interface InvoiceAlert {
  severity: Severity;
  message: string;
}

export interface InvoiceSuggestion {
  field: string;
  suggestion: string;
  reason: string;
  source: string;
  confidence: number;
  impact: string;
}

export interface InvoiceAIInsights {
  docScore: number;
  rejectionProbability: number;
  alerts: InvoiceAlert[];
  suggestions: InvoiceSuggestion[];
  executiveSummary: string;
  model?: string | null;
  generatedAt?: string | null;
  cached?: boolean;
}

export interface InvoiceFilters {
  status?: string;
  comprador?: string;
  pais?: string;
  moeda?: string;
  porto?: string;
  inicio?: string;
  fim?: string;
  q?: string;
}

export interface InvoiceMetrics {
  totalInvoices: number;
  draftCount: number;
  approvedCount: number;
  sentCount: number;
  totalValueUSD: number;
  avgDocScore: number;
}

export interface InvoiceOption {
  value: string;
  label: string;
}

export interface InvoiceOptions {
  status: InvoiceOption[];
  formasPagamento: InvoiceOption[];
  condicoesVenda: InvoiceOption[];
  compradores: string[];
  paises: string[];
  moedas: string[];
  portos: string[];
}

export interface InvoiceStatusChangeRequest {
  status: InvoiceStatus;
  observacao?: string;
}

export interface InvoiceDownload {
  blob: Blob;
  filename: string;
}
