import type { Indicador } from './indicador';

export type ModalType = 'RODOVIÁRIO' | 'FERROVIÁRIO' | 'MARÍTIMO' | 'FLUVIAL' | 'AÉREO' | 'MULTIMODAL';
export type CarrierStatus = 'ATIVA' | 'INATIVA' | 'SUSPENSA' | 'HOMOLOGAÇÃO';

export interface Transportadora {
  id: string;
  razaoSocial: string;
  nomeFantasia: string;
  cnpj: string;
  modalPrincipal: ModalType;
  country: string;
  state: string;
  city: string;
  address: string;
  commercialContact: string;
  phone: string;
  email: string;
  website: string;
  status: CarrierStatus;
  aiScore: number;
  avgSLA: number;
  totalDeliveries: number;
  onTimeRate: number;
  costPerTon: number;
  createdAt: Date;
  updatedAt: Date;
}

export interface CarrierService {
  id: string;
  carrierId: string;
  serviceName: string;
  capacity: string;
  coverage: string;
  restrictions: string;
  certifications: string[];
}

export interface CarrierCoverage {
  carrierId: string;
  states: string[];
  countries: string[];
  ports: string[];
  airports: string[];
  railTerminals: string[];
  frequentRoutes: FrequentRoute[];
}

export interface FrequentRoute {
  origin: string;
  destination: string;
  avgTime: number;
  avgCost: number;
  frequency: string;
}

export interface CarrierFleet {
  carrierId: string;
  vehicleCount: number;
  vehicleTypes: string[];
  totalCapacity: number;
  avgFleetAge: number;
  currentAvailability: number;
  specialEquipment: string[];
  technologies: string[];
}

export interface TrackingEvent {
  id: string;
  carrierId: string;
  shipmentId: string;
  timestamp: Date;
  status: string;
  event: string;
  details: string;
}

export interface PerformanceIndicator {
  carrierId: string;
  punctuality: number;
  sla: number;
  avgDeliveryTime: number;
  costPerTon: number;
}

export interface CarrierAIInsights {
  carrierId: string;
  score: number;
  bestCarrier: string;
  recommendedModal: ModalType;
  alerts: CarrierAlert[];
  suggestions: CarrierSuggestion[];
  ranking: CarrierRankItem[];
  executiveSummary: string;
}

export interface CarrierAlert {
  severity: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
  message: string;
  detectedAt: Date;
}

export interface CarrierSuggestion {
  action: string;
  reason: string;
  criteria: string[];
  confidence: number;
  financialImpact: string;
  operationalImpact: string;
}

export interface CarrierRankItem {
  carrierName: string;
  score: number;
  cost: number;
  sla: number;
  availability: string;
}

export interface TransportSimulationRequest {
  origin: string;
  destination: string;
  product: string;
  quantity: number;
  modal: ModalType | '';
  incoterm: string;
  desiredDate: Date;
}

export interface TransportSimulationResult {
  bestCarrier: string;
  estimatedCost: number;
  estimatedTime: number;
  eta: Date;
  availability: string;
  ranking: CarrierRankItem[];
}

export interface TransportadoraFilters {
  searchText: string;
  modalPrincipal: ModalType | '';
  status: CarrierStatus | '';
  state: string;
  minScore: number | null;
  maxCostPerTon: number | null;
}

export interface TransportadoraMetrics {
  totalCarriers: number;
  activeCount: number;
  avgScore: number;
  avgSLA: number;
  avgCostPerTon: number;
  totalDeliveriesMonth: number;
}

// ============================================================================
// Contrato do backend: docs/transportadoras-contract.md
// Os nomes de campo abaixo são idênticos aos dos records Java em
// com.eip.modules.logistics.adapter.in.bff.dto.transportadora (camelCase).
// `Indicador<T>` com `semDados` verdadeiro representa Sem_Dados: nunca há valor estimado.
// Datas: `aaaa-MM-dd`; instantes: ISO-8601. CNPJ e telefone trafegam só com dígitos.
// ============================================================================

/** KPIs da tela (GET /bff/logistica/transportadoras/kpis). */
export interface TransportadoraKpis {
  totalTransportadoras: number;
  ativas: number;
  transportadorasComEntregas: number;
  scoreMedio: Indicador<number>;
  slaMedio: Indicador<number>;
  custoMedioPorTonelada: Indicador<number>;
}

/** Linha da lista (GET /bff/logistica/transportadoras). */
export interface TransportadoraListaItem {
  id: string;
  razaoSocial: string;
  nomeFantasia: string;
  cnpj: string;
  modalPrincipal: ModalType;
  country: string;
  state: string;
  city: string;
  status: CarrierStatus;
  score: Indicador<number>;
  sla: Indicador<number>;
  custoPorTonelada: Indicador<number>;
  totalEntregas: number;
}

export interface TransportadoraLista {
  items: TransportadoraListaItem[];
  page: number;
  size: number;
  totalElements: number;
}

/** Parâmetros de consulta da lista e do PDF (não é DTO). */
export interface TransportadoraListaParams {
  q?: string;
  modalPrincipal?: ModalType;
  status?: CarrierStatus;
  state?: string;
  minScore?: number;
  maxCostPerTon?: number;
  page?: number;
  size?: number;
}

/** Corpo de POST e PUT /bff/logistica/transportadoras. `version` é obrigatório no PUT. */
export interface TransportadoraCadastroRequest {
  razaoSocial: string;
  nomeFantasia?: string;
  cnpj: string;
  modalPrincipal: ModalType;
  country: string;
  state?: string;
  city?: string;
  address?: string;
  commercialContact?: string;
  phone?: string;
  email?: string;
  website?: string;
  status: CarrierStatus;
  version?: number;
}

/** Cadastro devolvido pelo detalhe, POST e PUT. */
export interface TransportadoraCadastrais {
  id: string;
  razaoSocial: string;
  nomeFantasia: string | null;
  cnpj: string;
  modalPrincipal: ModalType;
  country: string;
  state: string | null;
  city: string | null;
  address: string | null;
  commercialContact: string | null;
  phone: string | null;
  email: string | null;
  website: string | null;
  status: CarrierStatus;
  createdAt: string | null;
  updatedAt: string | null;
  version: number;
}

export interface RotaFrequente {
  origin: string;
  destination: string;
  shipmentCount: number;
  avgTimeDays: Indicador<number>;
  avgFreightCost: Indicador<number>;
}

export interface TransportadoraServicosCobertura {
  modalPrincipal: ModalType | null;
  modaisOperados: string[];
  portos: string[];
  paises: string[];
  rotasFrequentes: RotaFrequente[];
  amostraEmbarques: number;
}

export interface TransportadoraDesempenho {
  score: Indicador<number>;
  punctuality: Indicador<number>;
  sla: Indicador<number>;
  avgDeliveryTimeDays: Indicador<number>;
  costPerTon: Indicador<number>;
  totalDeliveries: number;
}

export interface TransportadoraEmbarqueLigado {
  id: string;
  shipmentNumber: string;
  portOriginName: string | null;
  portDestinationName: string | null;
  transportMode: string | null;
  quantity: number | null;
  unit: string | null;
  etd: string | null;
  eta: string | null;
  ata: string | null;
  delayDays: number;
  shipmentStatus: 'PLANEJADO' | 'EM_TRANSITO' | 'ENTREGUE' | 'CANCELADO';
  trackingStatus: 'On Time' | 'Risk' | 'Delayed';
}

export interface TransportadoraAlerta {
  severity: 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';
  code: string;
  message: string;
}

export interface TransportadoraSugestao {
  action: string;
  reason: string;
}

/** Bloco "Gerado por IA", separado dos indicadores calculados. */
export interface TransportadoraTextoIa {
  executiveSummary: string | null;
  suggestions: TransportadoraSugestao[];
  model: string | null;
  generatedAt: string | null;
  cached: boolean;
  unavailableReason: string | null;
}

/** GET|POST /bff/logistica/transportadoras/{id}/ia/insights. */
export interface TransportadoraInsights {
  score: Indicador<number>;
  alerts: TransportadoraAlerta[];
  ia: TransportadoraTextoIa | null;
}

/** GET /bff/logistica/transportadoras/{id}. */
export interface TransportadoraDetalhe {
  cadastrais: TransportadoraCadastrais;
  servicosCobertura: TransportadoraServicosCobertura;
  desempenho: TransportadoraDesempenho;
  embarquesLigados: TransportadoraEmbarqueLigado[];
  totalEmbarquesLigados: number;
  iaInsights: TransportadoraInsights;
}

/** GET /bff/logistica/transportadoras/opcoes (combos de outras telas). */
export interface TransportadoraOpcao {
  id: string;
  nome: string;
  cnpj: string | null;
  status: CarrierStatus;
}

/** POST /bff/logistica/transportadoras/simulacao. */
export interface TransportadoraSimulacaoRequest {
  origin: string;
  destination: string;
  product: string;
  quantity: number;
  modal: ModalType;
  incoterm?: string;
  desiredDate: string;
}

export interface TransportadoraRankingItem {
  position: number;
  carrierId: string;
  carrierName: string;
  sla: number;
  costPerTon: Indicador<number>;
  availability: boolean | null;
  sampleSize: number;
}

export interface TransportadoraSimulacaoResultado {
  semDados: boolean;
  motivo: string | null;
  bestCarrierId: string | null;
  bestCarrier: string | null;
  estimatedCost: Indicador<number>;
  estimatedTime: Indicador<number>;
  eta: string | null;
  availability: boolean | null;
  sampleSize: number;
  ranking: TransportadoraRankingItem[];
  aiExplanation: string | null;
  aiUnavailableReason: string | null;
}
