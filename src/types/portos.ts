import { Indicador } from './indicador';

export type PortType = 'MARÍTIMO' | 'FLUVIAL' | 'AÉREO' | 'FERROVIÁRIO' | 'MULTIMODAL';
export type OperationalStatus = 'OPERACIONAL' | 'PARCIAL' | 'CONGESTIONADO' | 'INOPERANTE' | 'MANUTENÇÃO';
export type CongestionLevel = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';

export interface Porto {
  id: string;
  name: string;
  unLocode: string;
  country: string;
  city: string;
  latitude: number;
  longitude: number;
  portType: PortType;
  operator: string;
  annualCapacity: number;
  operationalStatus: OperationalStatus;
  operatingHours: string;
  aiLogisticsScore: number;
  congestionLevel: CongestionLevel;
  lastUpdated: Date;
}

export interface PortInfrastructure {
  portId: string;
  berthCount: number;
  maxDraft: number;
  storageCapacity: number;
  siloCount: number;
  warehouseCount: number;
  containerYardCapacity: number;
  equipment: string[];
  dailyMovementCapacity: number;
  supportedModals: PortType[];
  customsServices: string[];
}

export interface OperationalIndicator {
  portId: string;
  congestionLevel: CongestionLevel;
  avgWaitTime: number;
  avgBerthingTime: number;
  avgClearanceTime: number;
  availableCapacity: number;
  dailyMovement: number;
  currentOccupancy: number;
  lastUpdated: Date;
}

export interface LogisticsRoute {
  id: string;
  portId: string;
  origin: string;
  destination: string;
  segments: RouteSegment[];
  estimatedTime: number;
  estimatedCost: number;
  risks: string[];
}

export interface RouteSegment {
  mode: string;
  from: string;
  to: string;
  time: number;
  cost: number;
}

export interface PortShipment {
  id: string;
  portId: string;
  bookingNumber: string;
  exportNumber: string;
  containerNumber: string;
  vesselName: string;
  eta: Date;
  etd: Date;
  status: 'Programado' | 'Em Trânsito' | 'Atracado' | 'Descarregado' | 'Liberado';
}

export interface PortAIInsights {
  portId: string;
  logisticsScore: number;
  recommendedPort: string;
  recommendedModal: string;
  alerts: PortAlert[];
  suggestions: PortSuggestion[];
  portRanking: PortRankItem[];
  executiveSummary: string;
}

export interface PortAlert {
  severity: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
  message: string;
  detectedAt: Date;
}

export interface PortSuggestion {
  action: string;
  reason: string;
  criteria: string[];
  confidence: number;
  estimatedImpact: string;
}

export interface PortRankItem {
  portName: string;
  score: number;
  cost: number;
  time: number;
  congestion: CongestionLevel;
}

export interface SimulationRequest {
  product: string;
  quantity: number;
  origin: string;
  destination: string;
  incoterm: string;
  date: Date;
}

export interface SimulationResult {
  bestPort: string;
  bestRoute: string;
  estimatedCost: number;
  estimatedTime: number;
  eta: Date;
  riskLevel: string;
  alternatives: SimulationAlternative[];
}

export interface SimulationAlternative {
  port: string;
  route: string;
  cost: number;
  time: number;
  risk: string;
}

export interface PortFilters {
  searchText: string;
  country: string;
  portType: PortType | '';
  operationalStatus: OperationalStatus | '';
  congestionLevel: CongestionLevel | '';
}

export interface PortMetrics {
  totalPorts: number;
  operationalCount: number;
  congestedCount: number;
  avgLogisticsScore: number;
  activeShipments: number;
}

// ---------------------------------------------------------------------------
// Contrato docs/portos-contract.md (DTOs de adapter.in.bff.dto.porto, mesmos nomes de campo).
// Os tipos acima são o legado do mock e serão removidos junto com PortosMockService.
// ---------------------------------------------------------------------------

export type ShipmentStatusValue = 'PLANEJADO' | 'EM_TRANSITO' | 'ENTREGUE' | 'CANCELADO';
export type TrackingStatusValue = 'On Time' | 'Risk' | 'Delayed';

export interface PortoKpis {
  totalPortos: number;
  portosOperacionais: number;
  portosCongestionados: number;
  scoreLogisticoMedio: Indicador<number>;
  embarquesAtivos: number;
}

export interface PortoFiltros {
  q?: string;
  country?: string;
  portType?: PortType;
  operationalStatus?: OperationalStatus;
  congestionLevel?: CongestionLevel;
  page?: number;
  size?: number;
}

export interface PortoListaItem {
  id: string;
  name: string;
  unLocode: string;
  country: string;
  city: string | null;
  portType: PortType;
  operator: string | null;
  annualCapacity: number | null;
  operationalStatus: OperationalStatus;
  logisticsScore: Indicador<number>;
  congestionLevel: Indicador<CongestionLevel>;
  lastUpdated: string;
}

export interface PortoLista {
  items: PortoListaItem[];
  total: number;
  page: number;
  size: number;
}

export interface PortoDadosGerais {
  id: string;
  portoReferenciaId: string | null;
  name: string;
  unLocode: string;
  country: string;
  city: string | null;
  latitude: number | null;
  longitude: number | null;
  portType: PortType;
  operator: string | null;
  annualCapacity: number | null;
  operationalStatus: OperationalStatus;
  operatingHours: string | null;
  lastUpdated: string;
  version: number;
}

export interface PortoInfraestrutura {
  berthCount: number | null;
  maxDraft: number | null;
  storageCapacity: number | null;
  siloCount: number | null;
  warehouseCount: number | null;
  containerYardCapacity: number | null;
  equipment: string[];
  dailyMovementCapacity: number | null;
  supportedModals: string[];
  customsServices: string[];
}

export interface PortoDetalhe {
  dadosGerais: PortoDadosGerais;
  infraestrutura: PortoInfraestrutura;
}

export interface PortoIndicadoresOperacionais {
  portId: string;
  /** dias */
  avgWaitTime: Indicador<number>;
  /** dias */
  avgBerthingTime: Indicador<number>;
  /** dias */
  avgClearanceTime: Indicador<number>;
  /** razão 0..1 (1 = 100%) */
  currentOccupancy: Indicador<number>;
  congestionLevel: Indicador<CongestionLevel>;
  /** embarques/dia */
  dailyMovement: Indicador<number>;
  sampleSize: number;
  lastUpdated: string;
}

export interface PortoRotaLogistica {
  id: string;
  portId: string;
  origin: string;
  destination: string;
  shipmentCount: number;
  /** dias */
  avgTime: Indicador<number>;
  /** BRL */
  avgCost: Indicador<number>;
}

export interface PortoDocumento {
  kind: 'DUE' | 'RE' | 'INVOICE' | 'PACKING_LIST' | 'BL' | 'CERTIFICADO';
  number: string | null;
  status: string | null;
}

export interface PortoEmbarque {
  id: string;
  portId: string;
  shipmentNumber: string;
  bookingNumber: string | null;
  containerNumbers: string[];
  vesselName: string | null;
  etd: string | null;
  eta: string | null;
  ata: string | null;
  shipmentStatus: ShipmentStatusValue;
  trackingStatus: TrackingStatusValue;
  documentos: PortoDocumento[];
}

export interface PortoEmbarques {
  ativos: PortoEmbarque[];
  entreguesRecentes: PortoEmbarque[];
}

export interface PortoAlerta {
  severity: CongestionLevel;
  message: string;
  detectedAt: string;
}

export interface PortoRankingItem {
  position: number;
  portId: string;
  portName: string;
  logisticsScore: Indicador<number>;
  congestionLevel: Indicador<CongestionLevel>;
}

export interface PortoInsights {
  portId: string;
  logisticsScore: Indicador<number>;
  alerts: PortoAlerta[];
  portRanking: PortoRankingItem[];
  executiveSummary: string | null;
  aiNotice: string | null;
  model: string | null;
  generatedAt: string | null;
  cached: boolean;
}

export interface PortoCadastroRequest {
  portoReferenciaId: string;
  country?: string;
  city?: string;
  latitude?: number | null;
  longitude?: number | null;
  portType: PortType;
  operator?: string;
  annualCapacity?: number | null;
  operationalStatus: OperationalStatus;
  operatingHours?: string;
  infraestrutura?: PortoInfraestrutura;
  /** Obrigatório no PUT (409 se divergir). */
  version?: number | null;
}

export interface PortoSimulacaoRequest {
  /** id do cadastro de produtos */
  product: string;
  quantity: number;
  /** código de referência (porto/localidade) */
  origin: string;
  /** código de referência (porto/localidade) */
  destination: string;
  incoterm: string;
  /** aaaa-MM-dd, não pode estar no passado */
  date: string;
}

export interface PortoSimulacaoAlternativa {
  position: number;
  portId: string | null;
  port: string;
  routeId: string | null;
  route: string | null;
  /** BRL, média por embarque */
  cost: number | null;
  /** dias */
  time: number | null;
  /** taxa de atraso 0..1 */
  delayRate: number;
  sampleSize: number;
}

export interface PortoSimulacaoResultado {
  bestPort: string;
  bestRoute: string | null;
  estimatedCost: number | null;
  estimatedTime: number | null;
  eta: string | null;
  delayRate: number;
  sampleSize: number;
  alternatives: PortoSimulacaoAlternativa[];
}

export interface PortoSimulacaoResposta {
  resultado: Indicador<PortoSimulacaoResultado>;
  explanation: string | null;
  aiNotice: string | null;
}
