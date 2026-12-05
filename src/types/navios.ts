/**
 * Tipos da tela Navios. Espelham 1:1 os DTOs Java de `adapter.in.bff.dto.navio` (camelCase) e o contrato em
 * `docs/navios-contract.md`. O teste `navios-keys.contract.spec.ts` compara estas chaves com o snapshot do backend.
 * Datas viajam como `aaaa-MM-dd`; campo ausente (nulo) é Sem_Dados, com o motivo em `NavioDetalhe.semDados`.
 */
export type NavioTipo = 'BULK_CARRIER' | 'CONTAINER_SHIP' | 'TANKER' | 'REEFER' | 'RORO' | 'GENERAL_CARGO';
export type NavioStatus = 'EM_TRANSITO' | 'NO_PORTO' | 'SEM_VIAGEM';
export type UnidadeCapacidade = 'DWT' | 'TEU' | 'MT';
export type NavioEscalaPapel = 'ORIGEM' | 'TRANSBORDO' | 'DESTINO';

export const NAVIO_TIPOS: readonly NavioTipo[] = ['BULK_CARRIER', 'CONTAINER_SHIP', 'TANKER', 'REEFER', 'RORO', 'GENERAL_CARGO'];
export const NAVIO_STATUS: readonly NavioStatus[] = ['EM_TRANSITO', 'NO_PORTO', 'SEM_VIAGEM'];
export const UNIDADES_CAPACIDADE: readonly UnidadeCapacidade[] = ['DWT', 'TEU', 'MT'];

export const NAVIO_TIPO_LABEL: Record<NavioTipo, string> = {
  BULK_CARRIER: 'Graneleiro',
  CONTAINER_SHIP: 'Porta-contêineres',
  TANKER: 'Petroleiro/Tanque',
  REEFER: 'Frigorífico',
  RORO: 'Ro-Ro',
  GENERAL_CARGO: 'Carga geral',
};

export const NAVIO_STATUS_LABEL: Record<NavioStatus, string> = {
  EM_TRANSITO: 'Em trânsito',
  NO_PORTO: 'No porto',
  SEM_VIAGEM: 'Sem viagem',
};

/** Linha da lista (`GET /bff/logistica/navios`). `location` é o "Último porto registrado". */
export interface NavioResumo {
  id: string;
  name: string;
  imoNumber: string;
  flagCode?: string | null;
  flagName?: string | null;
  vesselType?: NavioTipo | null;
  capacity?: number | null;
  capacityUnit?: UnidadeCapacidade | null;
  operatorId?: string | null;
  operatorName?: string | null;
  location?: string | null;
  eta?: string | null;
  status: NavioStatus;
  delayed: boolean;
  delayDays: number;
  linkedShipmentsCount: number;
  version: number;
}

export interface NavioKpis {
  totalRastreados: number;
  emTransito: number;
  noPorto: number;
  semViagem: number;
  comAlertaAtraso: number;
}

export interface NavioPagina {
  content: NavioResumo[];
  page: number;
  size: number;
  totalElements: number;
}

export interface NavioEspecificacoes {
  owner?: string | null;
  operatorName?: string | null;
  yearBuilt?: number | null;
  length?: number | null;
  beam?: number | null;
  draft?: number | null;
  grossTonnage?: number | null;
  deadweight?: number | null;
  capacity?: number | null;
  capacityUnit?: UnidadeCapacidade | null;
}

export interface NavioViagemAtual {
  voyageNumber?: string | null;
  originPortName?: string | null;
  destinationPortName?: string | null;
  eta?: string | null;
  etaOriginal?: string | null;
  etd?: string | null;
  shipmentId: string;
  shipmentNumber: string;
}

/** Resumo de IA: somente texto sobre indicadores calculados; sem IA, `text` é nulo e `aiNotice` diz o motivo. */
export interface NavioIa {
  text?: string | null;
  model?: string | null;
  generatedAt?: string | null;
  cached?: boolean | null;
  aiNotice?: string | null;
}

export interface NavioDetalhe extends NavioResumo {
  especificacoes: NavioEspecificacoes;
  viagemAtual?: NavioViagemAtual | null;
  /** campo => motivo do Sem_Dados (por exemplo `speed` => "Sem fonte AIS"). */
  semDados: Record<string, string>;
  ia?: NavioIa | null;
}

export interface NavioEscala {
  shipmentId: string;
  shipmentNumber: string;
  portName?: string | null;
  countryName?: string | null;
  role: NavioEscalaPapel;
  arrivalDate?: string | null;
  arrivalKind?: 'ATA' | 'ETA' | null;
  departureDate?: string | null;
}

export interface NavioContainerVinculado {
  id: string;
  containerNumber: string;
  size?: string | null;
  status: string;
}

export interface NavioEmbarqueVinculado {
  shipmentId: string;
  shipmentNumber: string;
  shipmentStatus: string;
  exporterName?: string | null;
  importerName?: string | null;
  portOriginName?: string | null;
  portDestinationName?: string | null;
  etd?: string | null;
  eta?: string | null;
  delayDays: number;
  containerCount: number;
  containers: NavioContainerVinculado[];
}

/** Corpo de POST/PUT. Em PUT, `version` é obrigatório; campos de especificação nulos preservam o valor atual. */
export interface NavioEntrada {
  name: string;
  imoNumber: string;
  flagCode: string;
  vesselType: NavioTipo;
  capacity: number;
  capacityUnit: UnidadeCapacidade;
  operatorId: string;
  voyageNumber?: string | null;
  version?: number | null;
  owner?: string | null;
  yearBuilt?: number | null;
  length?: number | null;
  beam?: number | null;
  draft?: number | null;
  grossTonnage?: number | null;
  deadweight?: number | null;
}

/** Filtros da lista; vazio significa "sem filtro". `bandeira` é o código ISO alpha-2. */
export interface NavioFiltro {
  q?: string;
  tipo?: NavioTipo | '';
  status?: NavioStatus | '';
  bandeira?: string;
}
