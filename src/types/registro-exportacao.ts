// Tipos da tela RE (Registro de Exportação legado). Contrato: docs/re-contract.md (BFF /bff/re).

export type REStatus = 'IMPORTADO' | 'VALIDADO' | 'CONVERTIDO' | 'PENDENTE' | 'DIVERGENTE' | 'ARQUIVADO';

export type REOriginalSource = 'ARQUIVO_ERP' | 'DOCUMENTO_OCR' | 'MANUAL';

export type REDocStatus = 'VALID' | 'EXPIRED' | 'PENDING' | 'CONVERTED';

export interface REStatusOption {
  value: REStatus;
  label: string;
}

export interface RegistroExportacao {
  id: string;
  reNumber: string;
  status: REStatus;
  statusLabel: string;
  exporterName: string;
  exporterCnpj: string;
  clientName: string;
  destinationCountry: string;
  productName?: string | null;
  incoterm: string;
  portOrigin: string;
  transportMode: string;
  operationNature: string;
  currency: string;
  totalValue: number;
  originalSource: REOriginalSource;
  originalDate: string | null;
  migrationScore: number | null;
  consistencyScore: number | null;
  linkedDueId: string | null;
  linkedDueNumber?: string | null;
  linkedExportId: string | null;
  createdBy?: string | null;
  createdAt: string;
  importedAt: string | null;
  updatedAt: string;
  version: number;
}

/** Campos do cadastro manual (POST /) e da edição (PUT /{id}, com version). */
export interface REWriteRequest {
  reNumber?: string;
  exporterName: string;
  exporterCnpj: string;
  clientName: string;
  destinationCountry: string;
  incoterm: string;
  portOrigin: string;
  transportMode: string;
  operationNature?: string;
  currency: string;
  totalValue: number;
  originalDate?: string | null;
  itens?: REProduct[];
  version?: number;
}

export interface REProduct {
  id?: string;
  reId?: string;
  productName: string;
  ncm: string;
  quantity: number;
  unit: string;
  value: number;
  netWeightKg: number;
  grossWeightKg: number;
  lot?: string | null;
}

export interface REDocument {
  id: string;
  reId?: string;
  documentType: string;
  documentNumber: string | null;
  status: REDocStatus;
  issueDate: string | null;
}

export interface REDivergence {
  id?: string;
  field: string;
  reValue: string | null;
  currentValue: string | null;
  severity: 'HIGH' | 'MEDIUM' | 'LOW';
  suggestion: string | null;
  /** 0..100 (100 nas regras determinísticas). */
  aiConfidence: number;
}

export interface RETimelineEvent {
  id: string;
  event: string;
  date: string;
  user: string;
  details: string;
}

export interface AISuggestion {
  field: string;
  suggestion: string;
  reason: string;
  source: string;
  confidence: number;
}

export type REReadiness = 'READY' | 'NEEDS_REVIEW' | 'NOT_READY';

export interface REAIInsights {
  migrationScore: number;
  consistencyScore: number;
  conversionReadiness: REReadiness;
  suggestions: AISuggestion[];
  executiveSummary: string;
  model: string;
  generatedAt: string;
  cached: boolean;
}

export interface REFilters {
  q?: string;
  status?: REStatus | '';
  exportador?: string;
  pais?: string;
  produto?: string;
  inicio?: string | null;
  fim?: string | null;
  vinculoDue?: 'COM' | 'SEM' | '';
}

export interface REMetrics {
  total: number;
  importados: number;
  convertidos: number;
  pendentes: number;
  divergentes?: number;
  scoreMigracaoMedio: number;
}

export interface REOptions {
  exportadores: string[];
  paises: string[];
  produtos: string[];
  status: REStatusOption[];
}

export interface REImportError {
  linha: number | null;
  mensagem: string;
}

export interface REImportResult {
  importados: RegistroExportacao[];
  erros: REImportError[];
}

export interface REConvertResult {
  re: RegistroExportacao;
  dueId: string;
  dueNumber: string;
}

export interface REDownload {
  blob: Blob;
  filename: string;
}
