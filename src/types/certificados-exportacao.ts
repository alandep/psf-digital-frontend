// Tipos da tela Certificados de Exportação. Contrato: docs/certificados-contract.md (BFF /bff/certificados).

export type CertificadoStatus =
  | 'SOLICITADO' | 'PENDENTE' | 'EMITIDO' | 'VALIDO' | 'VINCULADO' | 'VENCIDO' | 'ARQUIVADO';

export type CertificadoTipo =
  | 'FITOSSANITARIO' | 'ORIGEM' | 'QUALIDADE' | 'ANALISE_LABORATORIAL' | 'HALAL'
  | 'KOSHER' | 'ORGANICO' | 'SANITARIO' | 'FUMIGACAO';

export type RequirementLevel = 'OBRIGATORIO' | 'RECOMENDADO' | 'OPCIONAL';

export type RejectionRisk = 'LOW' | 'MEDIUM' | 'HIGH';
export type Severity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';

/** Datas sempre como string ISO (yyyy-MM-dd ou timestamp). */
export interface CertificadoExportacao {
  id: string;
  certificateNumber: string;
  tipo: CertificadoTipo;
  tipoLabel?: string;
  status: CertificadoStatus;
  statusLabel?: string;
  productId?: string | null;
  productName: string | null;
  ncm: string | null;
  destinationCountry: string | null;
  exporterName: string | null;
  importerId?: string | null;
  importerName: string | null;
  issuingAuthority: string | null;
  issueDate: string | null;
  expiryDate: string | null;
  exportId?: string | null;
  dueId?: string | null;
  linkedExportNumber?: string | null;
  linkedDueNumber?: string | null;
  lotNumber?: string | null;
  complianceScore: number | null;
  rejectionRisk: RejectionRisk | null;
  notes?: string | null;
  renewedFrom?: string | null;
  createdAt: string;
  updatedAt: string;
  version: number;
}

/** Corpo de POST/PUT. O backend preenche nomes e NCM a partir dos ids. */
export interface CertificadoWriteRequest {
  certificateNumber?: string | null;
  tipo: CertificadoTipo;
  status?: CertificadoStatus;
  productId?: string | null;
  importerId?: string | null;
  destinationCountry?: string | null;
  exportId?: string | null;
  dueId?: string | null;
  issuingAuthority?: string | null;
  issueDate?: string | null;
  expiryDate?: string | null;
  lotNumber?: string | null;
  notes?: string | null;
  version?: number;
}

export interface CertificadoRequirement {
  id: string;
  country: string;
  ncmPrefix: string;
  certificateType: CertificadoTipo;
  level: RequirementLevel;
  issuingAuthority: string | null;
  estimatedProcessingDays: number | null;
  validityMonths: number | null;
  notes: string | null;
  source?: string | null;
  /** Há certificado do tipo vinculado à mesma exportação/DU-E. */
  atendida?: boolean;
}

export interface CertificadoValidation {
  id?: string;
  checkName: string;
  status: 'pass' | 'fail' | 'warning';
  message: string;
  severity: Severity;
}

export interface CertificadoTimelineEvent {
  id: string;
  event: string;
  date: string;
  user: string | null;
  origin: string | null;
  observations: string | null;
}

/** Documento do certificado (arquivo) ou documento relacionado. */
export interface CertificadoDocumento {
  id: string;
  /** ARQUIVO_CERTIFICADO para o arquivo; demais para relacionados. */
  kind?: string;
  documentType: string | null;
  documentNumber: string | null;
  entity: string | null;
  mime?: string | null;
  sizeBytes?: number | null;
  fileName?: string | null;
  createdAt?: string | null;
  ocrSummary?: CertificadoOcr | null;
}

export interface CertificadoRelatedDocRequest {
  documentType: string;
  documentNumber: string;
  entity?: string | null;
}

export interface CertificadoOcrSugestao {
  campo: string;
  valorAtual: string | null;
  valorSugerido: string | null;
  confianca: number;
}

export interface CertificadoOcr {
  score: number;
  needsReview: boolean;
  discrepancies: string[];
  sugestoes: CertificadoOcrSugestao[];
}

export interface CertificadoUploadResponse {
  documento: CertificadoDocumento;
  ocr: CertificadoOcr;
}

export interface CertificadoAlert {
  severity: Severity;
  message: string;
  detectedAt: string;
}

export interface CertificadoSuggestion {
  action: string;
  reason: string;
  norm: string;
  confidence: number;
  impact: string;
}

export interface CertificadoAIInsights {
  complianceScore: number;
  rejectionRisk: RejectionRisk;
  alerts: CertificadoAlert[];
  suggestions: CertificadoSuggestion[];
  countryRequirements: CertificadoRequirement[];
  executiveSummary: string;
  model?: string | null;
  generatedAt?: string | null;
  cached?: boolean;
}

export interface CertificadoFilters {
  tipo?: string;
  status?: string;
  pais?: string;
  produto?: string;
  orgao?: string;
  validadeInicio?: string;
  validadeFim?: string;
  q?: string;
}

export interface CertificadoMetrics {
  total: number;
  validos: number;
  vencidos: number;
  pendentes: number;
  vencendo30: number;
  scoreMedio: number;
}

export interface CertificadoOption {
  value: string;
  label: string;
}

export interface CertificadoOptions {
  tipos: CertificadoOption[];
  status: CertificadoOption[];
  orgaos: CertificadoOption[];
  paises: string[];
  produtos: string[];
}

export interface CertificadoStatusChangeRequest {
  status: CertificadoStatus;
  observacao?: string;
}

export interface CertificadoDownload {
  blob: Blob;
  filename: string;
}

/** Vence em até 30 dias (e ainda não venceu). */
export function venceEm30Dias(expiry: string | null | undefined): boolean {
  if (!expiry) return false;
  const [y, m, d] = expiry.substring(0, 10).split('-').map(Number);
  const dt = new Date(y, m - 1, d);
  const hoje = new Date();
  hoje.setHours(0, 0, 0, 0);
  const dias = Math.round((dt.getTime() - hoje.getTime()) / 86400000);
  return dias >= 0 && dias <= 30;
}

export function podeRenovar(c: Pick<CertificadoExportacao, 'status' | 'expiryDate'>): boolean {
  return c.status === 'VENCIDO' || venceEm30Dias(c.expiryDate);
}
