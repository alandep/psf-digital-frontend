// Contratos de exportação (formato do BFF /bff/contratos)
export type ContractStatus = 'Draft' | 'Active' | 'Closed' | 'Cancelled';

export interface Contract {
  contract_id?: string;
  contract_number: string;
  exporter_id?: string;
  exporter_name?: string;
  /** Importador do cadastro de clientes (customer). */
  customer_id?: string | null;
  importer_name: string;
  importer_country?: string;
  country_destination: string;
  total_value: number;
  currency: string;
  status: ContractStatus;
  incoterm: string;
  port_origin?: string;
  port_destination?: string;
  contract_date?: Date | string;
  shipment_date?: Date | string | null;
  /** Custos informados (frete, seguro, manuseio) e totais calculados pelo backend. */
  calculated_costs?: ContractCosts;
  template_id?: string | null;
  has_text?: boolean;
  version?: number;
  created_at?: Date | string;
  updated_at?: Date | string;
  created_by?: string;
}

export interface ContractCosts {
  freight_cost?: number;
  insurance_cost?: number;
  handling_cost?: number;
  total_costs?: number;
  margin?: number;
  net_value?: number;
}

export interface ContractFilters {
  status?: ContractStatus[];
  currency?: string[];
  incoterm?: string[];
  countries?: string[];
  value_min?: number;
  value_max?: number;
  date_from?: Date | string;
  date_to?: Date | string;
  exporter_id?: string[];
}

export const CONTRACT_STATUS_LABELS: Record<ContractStatus, string> = {
  Draft: 'Rascunho',
  Active: 'Ativo',
  Closed: 'Fechado',
  Cancelled: 'Cancelado'
};

export const MIN_CONTRACT_VALUE = 0.01;
