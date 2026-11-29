import {
  IntegrationLayer,
  IntegrationStatusCode,
  IntegrationStatusItem,
  MapaModeloResult,
  MapaModelosResponse
} from './integracoes.types';

export type StatusTone = 'ok' | 'info' | 'warn' | 'idle' | 'error';

export interface StatusVisual {
  tone: StatusTone;
  icon: string;
}

const VISUALS: Record<IntegrationStatusCode, StatusVisual> = {
  CONNECTED: { tone: 'ok', icon: 'cloud_done' },
  PARTIAL_SUPPORT: { tone: 'info', icon: 'cloud_queue' },
  NOT_TESTED: { tone: 'info', icon: 'help_outline' },
  NOT_CONFIGURED: { tone: 'idle', icon: 'cloud_off' },
  INVALID_CREDENTIALS: { tone: 'error', icon: 'error' },
  UNAUTHORIZED: { tone: 'error', icon: 'block' },
  EXPIRED: { tone: 'error', icon: 'event_busy' },
  UNAVAILABLE: { tone: 'error', icon: 'cloud_off' },
  TIMEOUT: { tone: 'error', icon: 'timer_off' },
  RATE_LIMITED: { tone: 'warn', icon: 'speed' }
};

/** Cor/ícone por status. Status desconhecido nunca vira "verde". */
export function statusVisual(status: string | null | undefined): StatusVisual {
  return VISUALS[status as IntegrationStatusCode] ?? { tone: 'idle', icon: 'cloud' };
}

/** Só o backend pode dizer CONNECTED. */
export function isConnected(item: Pick<IntegrationStatusItem, 'status'>): boolean {
  return item.status === 'CONNECTED';
}

/** Itens com problema real (erro ou limite), usados no selo do cabeçalho. */
export function countIssues(items: IntegrationStatusItem[]): number {
  return items.filter((i) => {
    const t = statusVisual(i.status).tone;
    return t === 'error' || t === 'warn';
  }).length;
}

export const LAYER_LABELS: Record<string, string> = {
  CONNECTIVITY: 'Conectividade',
  AUTHENTICATION: 'Autenticação',
  AUTHORIZATION: 'Autorização',
  FUNCTIONAL: 'Disponibilidade funcional'
};

export const LAYER_ORDER = ['CONNECTIVITY', 'AUTHENTICATION', 'AUTHORIZATION', 'FUNCTIONAL'];

export interface LayerView {
  code: string;
  label: string;
  state: 'ok' | 'fail' | 'skipped';
  icon: string;
  message: string;
}

/** Sempre devolve as 4 camadas; as que o backend não enviou ficam "não executadas". */
export function buildLayerViews(layers: IntegrationLayer[] | null | undefined): LayerView[] {
  const byCode = new Map((layers ?? []).map((l) => [l.layer, l]));
  return LAYER_ORDER.map((code) => {
    const l = byCode.get(code);
    const state: LayerView['state'] = !l || l.ok === null || l.ok === undefined ? 'skipped' : l.ok ? 'ok' : 'fail';
    return {
      code,
      label: LAYER_LABELS[code],
      state,
      icon: state === 'ok' ? 'check_circle' : state === 'fail' ? 'cancel' : 'remove_circle_outline',
      message: l?.message || (state === 'skipped' ? 'Não executada' : '')
    };
  });
}

/** "há 5 min" etc. Retorna "Nunca testado" sem data. */
export function relativeTime(iso: string | null | undefined, now: Date = new Date()): string {
  if (!iso) {
    return 'Nunca testado';
  }
  const t = new Date(iso).getTime();
  if (isNaN(t)) {
    return 'Nunca testado';
  }
  const sec = Math.max(0, Math.round((now.getTime() - t) / 1000));
  if (sec < 60) return 'agora há pouco';
  const min = Math.floor(sec / 60);
  if (min < 60) return `há ${min} min`;
  const h = Math.floor(min / 60);
  if (h < 24) return `há ${h} h`;
  const d = Math.floor(h / 24);
  return `há ${d} ${d === 1 ? 'dia' : 'dias'}`;
}

export function environmentLabel(env: string | null | undefined): string {
  switch (env) {
    case 'PRODUCTION': return 'Produção';
    case 'VALIDATION': return 'Validação';
    case 'PUBLICO': return 'Público';
    default: return '—';
  }
}

export function authMethodLabel(item: Pick<IntegrationStatusItem, 'authMethod' | 'authMethodLabel'>): string {
  if (item.authMethodLabel) return item.authMethodLabel;
  switch (item.authMethod) {
    case 'CHAVE_ACESSO': return 'Chaves de acesso';
    case 'VIA_PORTAL_UNICO': return 'Via Portal Único';
    case 'PUBLICA': return 'API pública';
    default: return '—';
  }
}

export function normalizeModelos(res: MapaModelosResponse | null | undefined): MapaModeloResult[] {
  if (!res) return [];
  return Array.isArray(res) ? res : res.modelos ?? [];
}

export interface KeyValueRow {
  key: string;
  value: unknown;
  /** true quando o valor é objeto/array e pode ser expandido. */
  expandable: boolean;
  preview: string;
}

/** Linhas chave/valor do primeiro nível do JSON oficial (sem reestruturar o dado). */
export function toKeyValueRows(data: unknown): KeyValueRow[] {
  if (data === null || data === undefined) return [];
  if (typeof data !== 'object') {
    return [{ key: 'valor', value: data, expandable: false, preview: String(data) }];
  }
  const entries: [string, unknown][] = Array.isArray(data)
    ? data.map((v, i) => [String(i), v] as [string, unknown])
    : Object.entries(data as Record<string, unknown>);
  return entries.map(([key, value]) => {
    const expandable = value !== null && typeof value === 'object';
    const preview = !expandable
      ? String(value ?? '—')
      : Array.isArray(value)
        ? `${value.length} ${value.length === 1 ? 'item' : 'itens'}`
        : `${Object.keys(value as object).length} campos`;
    return { key, value, expandable, preview };
  });
}

export function prettyJson(data: unknown): string {
  return JSON.stringify(data, null, 2);
}

/** Data local como yyyy-MM-dd. */
export function todayIso(now: Date = new Date()): string {
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${now.getFullYear()}-${m}-${d}`;
}

export const PTAX_DISCLAIMER = 'PTAX é taxa de referência, não a taxa contratada.';

export const SISCOMEX_ROLE_DEFAULT = 'IMPEXP';
