/**
 * Tipos da tela Containers (docs/containers-contract.md). Os nomes de campo são exatamente os das chaves JSON dos
 * DTOs do backend (`adapter.in.bff.dto.container`), conferidos por `containers-keys.contract.spec.ts`.
 * Datas viajam como `aaaa-MM-dd`; datas e horas como ISO-8601. Campo ausente = Sem_Dados.
 */
export type ContainerStatus =
  | 'RESERVADO'
  | 'GATE_IN'
  | 'CARREGADO'
  | 'EM_TRANSITO'
  | 'CHEGOU'
  | 'GATE_OUT'
  | 'DEVOLVIDO'
  | 'RETIDO';
export type ContainerSize = '20FT' | '40FT' | '40HC' | '45HC';
export type EquipmentType = 'DRY' | 'REEFER' | 'OPEN_TOP' | 'FLAT_RACK' | 'TANK';

export const CONTAINER_STATUS_VALUES: readonly ContainerStatus[] = [
  'RESERVADO',
  'GATE_IN',
  'CARREGADO',
  'EM_TRANSITO',
  'CHEGOU',
  'GATE_OUT',
  'DEVOLVIDO',
  'RETIDO',
];
export const CONTAINER_SIZE_VALUES: readonly ContainerSize[] = ['20FT', '40FT', '40HC', '45HC'];
export const EQUIPMENT_TYPE_VALUES: readonly EquipmentType[] = ['DRY', 'REEFER', 'OPEN_TOP', 'FLAT_RACK', 'TANK'];

/** Rótulos pt-BR dos chips, do filtro e da tabela. */
export const CONTAINER_STATUS_LABELS: Record<ContainerStatus, string> = {
  RESERVADO: 'Reservado',
  GATE_IN: 'Gate-In',
  CARREGADO: 'Carregado',
  EM_TRANSITO: 'Em Trânsito',
  CHEGOU: 'Chegou',
  GATE_OUT: 'Gate-Out',
  DEVOLVIDO: 'Devolvido',
  RETIDO: 'Retido',
};

export const CONTAINER_NUMBER_REGEX = /^[A-Z]{4}\d{7}$/;

export interface ContainerResumo {
  id: string;
  containerNumber: string;
  size?: ContainerSize;
  equipmentType?: EquipmentType;
  status: ContainerStatus;
  location?: string;
  vesselId?: string;
  vesselName?: string;
  bookingNumber?: string;
  shipmentId?: string;
  shipmentNumber?: string;
  freeDays: number;
  freeDaysRemaining: number;
  demurrageRisk: boolean;
  updatedAt: string;
  version: number;
}

export interface ContainerKpis {
  totalAtivos: number;
  riscoDemurrage: number;
  custoDemurrageTotal: number;
  custoMoeda: 'USD';
  /** Ausente => Sem_Dados. */
  dwellTimeMedio?: number;
}

export interface ContainerChips {
  todos: number;
  porStatus: Record<ContainerStatus, number>;
}

export interface ContainerResumoLista {
  kpis: ContainerKpis;
  chips: ContainerChips;
}

export interface ContainerPagina {
  content: ContainerResumo[];
  page: number;
  size: number;
  totalElements: number;
}

export interface ContainerInformacoes {
  shipperId?: string;
  shipperName?: string;
  consigneeId?: string;
  consigneeName?: string;
  commodityId?: string;
  commodityName?: string;
  grossWeight?: number;
  sealNumber?: string;
  billOfLadingId?: string;
  billOfLadingNumber?: string;
  originPortId?: string;
  originPortName?: string;
  destinationPortId?: string;
  destinationPortName?: string;
  exportId?: string;
  exportReference?: string;
}

export interface ContainerDatas {
  gateInDate?: string;
  loadDate?: string;
  dischargeDate?: string;
  gateOutDate?: string;
  returnDate?: string;
  updatedAt: string;
}

export interface ContainerDemurrage {
  freeDays: number;
  daysUsed: number;
  freeDaysRemaining: number;
  excessDays: number;
  demurrageDailyRate: number;
  demurrageCost: number;
  detentionDays: number;
  detentionCost: number;
  accumulatedCost: number;
  /** Ausente => Sem_Dados (sem data de descarga). */
  projectedCost?: number;
  currency: 'USD';
  /** Campo => motivo (ex.: "Sem fonte do armador ou terminal"). */
  semDados: Record<string, string>;
}

export interface ContainerIa {
  text?: string;
  model?: string;
  generatedAt?: string;
  cached?: boolean;
  aiNotice?: string;
}

export interface ContainerDetalhe extends ContainerResumo {
  informacoes: ContainerInformacoes;
  datas: ContainerDatas;
  demurrage: ContainerDemurrage;
  ia?: ContainerIa;
}

export interface ContainerEntrada {
  containerNumber: string;
  size: ContainerSize;
  equipmentType: EquipmentType;
  shipmentId?: string;
  vesselId: string;
  bookingNumber: string;
  billOfLadingId?: string;
  commodityId: string;
  shipperId: string;
  consigneeId: string;
  grossWeight?: number;
  sealNumber?: string;
  originPortId?: string;
  destinationPortId?: string;
  freeDays: number;
  demurrageDailyRate: number;
  detentionDailyRate?: number;
  detentionFreeDays?: number;
  version?: number;
}

/** Corpo de `POST /{id}/status`; `date` é exigida para GATE_IN, CARREGADO, CHEGOU, GATE_OUT e DEVOLVIDO. */
export interface ContainerStatusEntrada {
  status: ContainerStatus;
  date?: string;
  version: number;
}

export interface ContainerArquivo {
  id: string;
  containerId: string;
  docKind: string;
  fileName: string;
  mime: string;
  sizeBytes: number;
  uploadedBy?: string;
  uploadedAt?: string;
  ocrExecutado: boolean;
}

export interface ContainerArquivoDownload {
  url: string;
  expiresAt?: string;
}

export interface ContainerOcrSugestao {
  campo: string;
  valorAtual?: string;
  valorSugerido?: string;
  confianca: number;
}

export interface ContainerOcrResultado {
  arquivoId: string;
  docKind: string;
  ocrDisponivel: boolean;
  score: number;
  needsReview: boolean;
  discrepancias: string[];
  sugestoes: ContainerOcrSugestao[];
}

export interface ContainerOcrAplicar {
  campos: string[];
  version?: number;
}

/** Filtros da lista; tudo opcional, combinados com E lógico no servidor. */
export interface ContainerFiltros {
  q?: string;
  tamanho?: ContainerSize;
  tipo?: EquipmentType;
  navioId?: string;
  status?: ContainerStatus;
  sort?: string;
  page?: number;
  size?: number;
}
