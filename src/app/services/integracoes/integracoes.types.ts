/** Tipos do contrato docs/integrations-government.md (BFF /bff/integracoes). */

export type IntegrationProvider = 'SISCOMEX' | 'MAPA' | 'BACEN';
export type ProviderPath = 'siscomex' | 'mapa' | 'bacen';

export type IntegrationStatusCode =
  | 'CONNECTED'
  | 'NOT_CONFIGURED'
  | 'NOT_TESTED'
  | 'INVALID_CREDENTIALS'
  | 'UNAUTHORIZED'
  | 'EXPIRED'
  | 'UNAVAILABLE'
  | 'TIMEOUT'
  | 'RATE_LIMITED'
  | 'PARTIAL_SUPPORT';

export type IntegrationLayerCode = 'CONNECTIVITY' | 'AUTHENTICATION' | 'AUTHORIZATION' | 'FUNCTIONAL';

/** `ok` null/ausente = camada não executada. */
export interface IntegrationLayer {
  layer: IntegrationLayerCode | string;
  ok: boolean | null;
  httpStatus?: number | null;
  message?: string | null;
}

export interface IntegrationCapability {
  name: string;
  available: boolean;
  note?: string | null;
}

export interface IntegrationStatusItem {
  provider: IntegrationProvider;
  name: string;
  description?: string | null;
  status: IntegrationStatusCode;
  statusLabel: string;
  environment?: 'PRODUCTION' | 'VALIDATION' | 'PUBLICO' | null;
  authMethod?: 'CHAVE_ACESSO' | 'VIA_PORTAL_UNICO' | 'PUBLICA' | null;
  authMethodLabel?: string | null;
  configured: boolean;
  lastTestAt?: string | null;
  latencyMs?: number | null;
  message?: string | null;
  dependsOn?: string | null;
  layers?: IntegrationLayer[] | null;
  capabilities?: IntegrationCapability[] | null;
}

export type SiscomexEnvironment = 'PRODUCTION' | 'VALIDATION';

export interface SiscomexCredentialView {
  configured: boolean;
  environment?: SiscomexEnvironment | null;
  roleType?: string | null;
  clientIdMasked?: string | null;
  hasSecret?: boolean;
  updatedAt?: string | null;
  updatedBy?: string | null;
}

export interface SiscomexCredentialRequest {
  environment: SiscomexEnvironment;
  roleType: string;
  clientId: string;
  clientSecret: string;
}

export interface SiscomexQueryResponse {
  source: string;
  environment?: string | null;
  consultedAt?: string | null;
  httpStatus?: number | null;
  /** JSON oficial, sem reestruturar. */
  data: unknown;
}

export interface MapaModeloResult {
  codigo: string;
  disponivel: boolean;
  httpStatus?: number | null;
  mensagem?: string | null;
  dados?: unknown;
}

/** Contrato não detalha o formato; aceita lista direta ou objeto com `modelos`. */
export type MapaModelosResponse = MapaModeloResult[] | { modelos: MapaModeloResult[] };

export interface PtaxMoeda {
  [key: string]: unknown;
}

export interface PtaxCotacao {
  moeda?: string;
  dataSolicitada?: string | null;
  dataCotacao?: string | null;
  cotacaoCompra?: number | null;
  cotacaoVenda?: number | null;
  [key: string]: unknown;
}
