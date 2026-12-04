// Contrato do módulo de embarques (camelCase). Nomes de campo idênticos aos
// records Java em backend/.../adapter/in/bff/dto/embarque/. Datas são strings ISO
// (aaaa-MM-dd; auditoria em Instant ISO-8601).

import type { Indicador } from './indicador';

export type ShipmentStatus = 'PLANEJADO' | 'EM_TRANSITO' | 'ENTREGUE' | 'CANCELADO';
export type TrackingStatus = 'On Time' | 'Risk' | 'Delayed';
export type ContainerType = '20GP' | '40HC' | '40HQ' | 'BULK';

export interface Container {
  id?: string;
  containerNumber: string;
  containerType: ContainerType;
  sealNumber?: string;
  tareWeight?: number;
  grossWeight?: number;
  netWeight?: number;
  stuffingDate?: string;
}

export interface EmbarqueDocumentacao {
  dueId?: string;
  reId?: string;
  invoiceId?: string;
  packingListId?: string;
  certificateId?: string;
  billOfLadingId?: string;
  documentosObrigatorios?: number;
  documentosPresentes?: number;
}

export interface EmbarqueIaAutomacao {
  sugestaoRota?: string;
  portoSugeridoId?: string;
  portoSugerido?: string;
  etaPredito?: string;
  delayRiskScore?: number;
  economiaEstimada?: number;
  melhorTransportadoraId?: string;
  melhorTransportadora?: string;
  tamanhoAmostra?: number;
  semDados: boolean;
  motivo?: string;
}

export interface EmbarqueFinanceiro {
  freightCost?: number;
  insuranceCost?: number;
  portCharges?: number;
  totalCost?: number;
  currency?: string;
}

/**
 * GET|PUT /bff/logistica/embarques/{id}/financeiro (FinanceiroConvertidoDTO): custos de
 * `EmbarqueFinanceiro` mais o total em BRL. `totalCostBrl` em Sem_Dados quando a PTAX está
 * indisponível; `totalCost` mantém o valor na moeda original.
 */
export interface EmbarqueFinanceiroConvertido extends EmbarqueFinanceiro {
  totalCostBrl: Indicador<number>;
  ptaxRate: number | null;
  /** aaaa-MM-dd, dia da cotação PTAX usada */
  ptaxDate: string | null;
  /** aaaa-MM-dd, data pedida em `?data=` (padrão: hoje) */
  requestedDate: string;
  version: number;
}

/** Corpo do PUT /{id}/financeiro (FinanceiroAtualizacaoInput). */
export interface EmbarqueFinanceiroAtualizacao {
  freightCost?: number | null;
  insuranceCost?: number | null;
  portCharges?: number | null;
  currency?: string | null;
  version: number;
}

export interface EmbarqueAuditoria {
  createdBy?: string;
  createdByName?: string;
  createdAt?: string;
  updatedBy?: string;
  updatedByName?: string;
  updatedAt?: string;
}

export interface Embarque {
  id: string;
  shipmentNumber: string;
  contractId?: string;
  exporterId: string;
  exporterName: string;
  importerId: string;
  importerName: string;
  commodityId: string;
  commodity: string;
  quantity: number;
  unit: 'MT' | 'KG' | 'TON';
  incoterm?: string;
  transportMode?: 'MARITIMO' | 'RODOVIARIO' | 'FERROVIARIO';
  vesselId?: string;
  vesselName?: string;
  vesselImo?: string;
  shippingCompanyId?: string;
  shippingCompany?: string;
  bookingNumber?: string;
  billOfLadingId?: string;
  freightType?: 'FCL' | 'LCL' | 'BULK';
  containers: Container[];
  containerCount: number;
  portOriginId: string;
  portOriginName: string;
  portDestinationId: string;
  portDestinationName: string;
  transshipmentPortId?: string;
  routeDescription?: string;
  etd?: string;
  eta?: string;
  ata?: string;
  delayDays: number;
  trackingUrl?: string;
  shipmentStatus: ShipmentStatus;
  trackingStatus: TrackingStatus;
  delayRiskScore?: number;
  documentacao?: EmbarqueDocumentacao;
  iaAutomacao?: EmbarqueIaAutomacao;
  financeiro?: EmbarqueFinanceiro;
  auditoria?: EmbarqueAuditoria;
  version: number;
}

export interface EmbarqueResumo {
  total: number;
  porStatusEmbarque: Record<string, number>;
  porStatusTracking: Record<string, number>;
  embarquesAtivos: number;
  somaQuantidadePorUnidade: Record<string, number>;
}
export interface Rota {
  id: string;
  nome: string;
  porto_origem: string;
  porto_destino: string;
  tempo_estimado_dias: number;
  custo_estimado: number;
  risco_atraso: number;
}

export interface PortoInfo {
  codigo: string;
  nome: string;
  pais: string;
  congestionamento_atual: number;
  tempo_medio_operacao: number;
}

export interface EmbarqueFilters {
  shipment_status?: string;
  tracking_status?: string;
  exporter_name?: string;
  commodity?: string;
  port_origin?: string;
  port_destination?: string;
  date_range_start?: Date;
  date_range_end?: Date;
}

// Aggregate counters for the logistics (shipments) dashboard. Mirrors the
// backend GET /bff/logistica/embarques/dashboard response, plus a status map
// convenient for the UI.
export interface LogisticsDashboard {
  total: number;
  porStatus: { status: string; quantidade: number }[];
}

// ---------------------------------------------------------------------------
// DTOs de /bff/logistica/embarques (nomes idênticos aos records Java em
// adapter/in/bff/dto/embarque, sem o sufixo DTO). Datas: aaaa-MM-dd (LocalDate)
// ou ISO-8601 (Instant/OffsetDateTime).
// ---------------------------------------------------------------------------

export type EmbarqueAlertaTipo = 'ETA_VENCIDA' | 'ATRASO' | 'DOCUMENTOS_PENDENTES' | 'CERTIFICADO_VENCIDO';

export interface EmbarqueAlerta {
  embarqueId: string;
  shipmentNumber: string;
  tipo: EmbarqueAlertaTipo;
  mensagem: string;
}

/** EmbarqueListaDTO: página + resumo e alertas do conjunto filtrado inteiro. */
export interface EmbarqueLista {
  items: Embarque[];
  resumo: EmbarqueResumo;
  alertas: EmbarqueAlerta[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/** Filtros de GET /embarques (e dos relatórios, sem page/size). Datas aaaa-MM-dd. */
export interface EmbarqueListaFiltros {
  shipmentStatus?: ShipmentStatus;
  trackingStatus?: TrackingStatus;
  /** UUID do cliente exportador */
  exportador?: string;
  /** UUID do produto */
  commodity?: string;
  portoOrigem?: string;
  portoDestino?: string;
  dataInicio?: string;
  dataFim?: string;
  page?: number;
  size?: number;
}

/** OpcaoReferenciaDTO: item de combo de /opcoes/*. */
export interface OpcaoReferencia {
  id: string;
  nome: string;
}

export interface ContainerInput {
  id?: string;
  containerNumber: string;
  containerType: ContainerType;
  sealNumber?: string;
  tareWeight?: number;
  grossWeight?: number;
  netWeight?: number;
  stuffingDate?: string;
}

export interface FinanceiroInput {
  freightCost?: number | null;
  insuranceCost?: number | null;
  portCharges?: number | null;
  currency?: string | null;
}

/** EmbarqueInput: corpo de POST e PUT /embarques (version obrigatório no PUT). */
export interface EmbarqueInput {
  shipmentNumber?: string;
  contractId?: string;
  exporterId: string;
  importerId: string;
  commodityId: string;
  quantity: number;
  unit: 'MT' | 'KG' | 'TON';
  incoterm?: string;
  transportMode?: 'MARITIMO' | 'RODOVIARIO' | 'FERROVIARIO';
  vesselId?: string;
  shippingCompanyId?: string;
  bookingNumber?: string;
  billOfLadingId?: string;
  freightType?: 'FCL' | 'LCL' | 'BULK';
  containers?: ContainerInput[];
  portOriginId: string;
  portDestinationId: string;
  transshipmentPortId?: string;
  routeDescription?: string;
  etd?: string;
  eta?: string;
  ata?: string;
  trackingUrl?: string;
  shipmentStatus?: ShipmentStatus;
  financeiro?: FinanceiroInput;
  version?: number;
}

export interface DocumentoVinculado {
  tipo: string;
  id: string | null;
  numero: string | null;
  status: string | null;
  /** aaaa-MM-dd */
  vigencia: string | null;
}

/** DocumentacaoDetalheDTO */
export interface DocumentacaoDetalhe {
  dueId?: string;
  reId?: string;
  invoiceId?: string;
  packingListId?: string;
  certificateId?: string;
  billOfLadingId?: string;
  documentosObrigatorios?: number;
  documentosPresentes?: number;
  documentos: DocumentoVinculado[];
}

/** DocumentacaoInput: PUT /{id}/documentacao. */
export interface DocumentacaoInput {
  dueId?: string | null;
  reId?: string | null;
  invoiceId?: string | null;
  packingListId?: string | null;
  certificateId?: string | null;
  billOfLadingId?: string | null;
}

export interface DocumentoGerado {
  documento: string;
  id: string;
  numero: string | null;
  status: string | null;
}

export interface Omitido {
  documento: string;
  camposFaltantes: string[];
}

/** GerarDocumentosResultadoDTO */
export interface GerarDocumentosResultado {
  criados: DocumentoGerado[];
  reutilizados: DocumentoGerado[];
  omitidos: Omitido[];
}

export type StatusOficialKind = 'DUE' | 'LPCO' | 'PTAX';

export interface StatusOficialItem {
  kind: StatusOficialKind;
  status: string | null;
  source: string | null;
  queriedAt: string | null;
  ambiente: string | null;
  cached: boolean;
  estado: string | null;
  codigoErro: string | null;
}

/** StatusOficialDTO (GET /{id}/status-oficial), somente leitura. */
export interface StatusOficial {
  itens: StatusOficialItem[];
  statusVigiagro: string | null;
  liberacaoMapa: string | null;
}

/** ArquivoDTO */
export interface Arquivo {
  id: string;
  embarqueId: string;
  docKind: string;
  fileName: string;
  mime: string;
  sizeBytes: number;
  uploadedBy: string | null;
  uploadedAt: string;
  ocrExecutado: boolean;
}

/** ArquivoDownloadDTO: URL assinada de curta duração. */
export interface ArquivoDownload {
  url: string;
  expiresAt: string;
}

export interface OcrSugestao {
  campo: string;
  valorAtual: string | null;
  valorSugerido: string | null;
  confianca: number;
}

/** OcrResultadoDTO */
export interface OcrResultado {
  arquivoId: string;
  docKind: string;
  ocrDisponivel: boolean;
  score: number;
  needsReview: boolean;
  discrepancias: string[];
  sugestoes: OcrSugestao[];
}

/** OcrAplicarInput: nomes dos campos aceitos pelo usuário. */
export interface OcrAplicarInput {
  campos: string[];
}

/** IaResumoDTO (POST /{id}/ia/resumo). */
export interface IaResumo {
  summary: string | null;
  suggestions: string[];
  model: string | null;
  generatedAt: string | null;
  cached: boolean | null;
  aiNotice: string | null;
  delayRiskScore: number | null;
  delayDays: number | null;
  trackingStatus: string | null;
  alertas: EmbarqueAlerta[];
  iaAutomacao: EmbarqueIaAutomacao | null;
}

/** EmbarqueAuditoriaBffController.ItemDTO */
export interface AuditoriaItem {
  id: string;
  userId: string | null;
  userName: string | null;
  action: string;
  changedFields: Record<string, unknown>;
  createdAt: string;
}

/** EmbarqueAuditoriaBffController.PaginaDTO */
export interface AuditoriaPagina {
  items: AuditoriaItem[];
  total: number;
  page: number;
  size: number;
}
