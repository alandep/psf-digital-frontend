// === STATUS TYPES (valores do backend, sem acento; rótulos em LOTE_STATUS_LABELS) ===
export type LoteStatus = 'DISPONIVEL' | 'BLOQUEADO' | 'QUARENTENA' | 'EM_TRANSITO' | 'RESERVADO' | 'ESGOTADO';

export const LOTE_STATUS_LABELS: Record<LoteStatus, string> = {
  DISPONIVEL: 'Disponível',
  BLOQUEADO: 'Bloqueado',
  QUARENTENA: 'Quarentena',
  EM_TRANSITO: 'Em trânsito',
  RESERVADO: 'Reservado',
  ESGOTADO: 'Esgotado'
};

export type MovementType = 'ENTRY' | 'BLOCK' | 'UNBLOCK' | 'RESERVE' | 'EXPORT' | 'TRANSFER' | 'STATUS_CHANGE';

// === MAIN LOT INTERFACE (GET /bff/lotes) ===
export interface Lote {
  id: string;
  loteNumber: string;
  productName: string;
  productId: string;
  harvest: string;
  status: LoteStatus;
  warehouseId: string;
  warehouseName: string;
  quantity: number;
  reservedQuantity: number;
  exportedQuantity: number;
  availableQuantity: number;
  unit: string;
  expiryDate: string | null;
  physicalLocation: PhysicalLocation | null;
  aiScore: number;
  createdAt: string;
  updatedAt: string;
  destinationCountry: string | null;
  farmName: string | null;
  farmPlot: string | null;
  producerName: string | null;
  productionDate: string | null;
  clientName: string | null;
  exportId: string | null;
  exportReference: string | null;
  version: number;
}

export interface PhysicalLocation {
  warehouseId: string | null;
  section: string;
  row: string;
  position: string;
}

export interface QualityInspection {
  id: string;
  loteId: string;
  humidity: number | null;
  impurity: number | null;
  protein: number | null;
  pH: number | null;
  weight: number | null;
  temperature: number | null;
  color: string | null;
  odor: string | null;
  pestPresence: boolean;
  labResults: string | null;
  inspectedBy: string | null;
  inspectedAt: string;
}

export interface QualityInspectionInput {
  humidity: number | null;
  impurity: number | null;
  protein: number | null;
  pH: number | null;
  weight: number | null;
  temperature: number | null;
  color: string | null;
  odor: string | null;
  pestPresence: boolean;
  labResults: string | null;
  inspectedBy: string | null;
  inspectedAt: string | null;
}

export interface StockMovement {
  id: string;
  loteId: string;
  movementType: MovementType;
  fromStatus: LoteStatus | null;
  toStatus: LoteStatus;
  quantity: number;
  userId: string | null;
  userName: string | null;
  timestamp: string;
  notes: string | null;
}

export interface AILotScore {
  loteId: string;
  score: number;
  exportSuggestions: ExportSuggestion[];
  anomalyAlerts: AnomalyAlert[];
  expiryPrediction: ExpiryPrediction | null;
  calculatedAt: string;
}

export interface ExportSuggestion {
  destination: string;
  confidence: number;
  reason: string;
}

export interface AnomalyAlert {
  severity: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
  description: string;
  detectedAt: string;
}

export interface ExpiryPrediction {
  daysToExpiry: number;
  riskLevel: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
}

export interface LoteFilters {
  searchText: string;
  product: string;
  harvest: string;
  status: LoteStatus | '';
  warehouseId: string;
  destinationCountry: string;
  expiryDateStart: Date | null;
  expiryDateEnd: Date | null;
  aiScoreMin: number | null;
  aiScoreMax: number | null;
}

export interface KPIMetrics {
  totalAvailableQty: number;
  blockedCount: number;
  expiringSoonCount: number;
  avgAIScore: number;
}

/** Corpo de POST/PUT /bff/lotes (LotesService.Entrada). */
export interface LoteEntrada {
  productId: string;
  harvest: string;
  warehouseId: string;
  quantity: number;
  unit: string;
  expiryDate: string | null;
  physicalLocation: PhysicalLocation | null;
  destinationCountry: string | null;
  farmName: string | null;
  farmPlot: string | null;
  producerName: string | null;
  productionDate: string | null;
}

export interface Armazem {
  id: string;
  nome: string;
  cidade: string | null;
  uf: string | null;
  capacidadeT: number | null;
  ativo: boolean;
}

/** GET /bff/lotes/referencias */
export interface LotesReferencias {
  produtos: { id: string; nome: string }[];
  armazens: Armazem[];
  safras: string[];
}
