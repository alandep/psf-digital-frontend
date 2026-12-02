import { PackingListStatus } from '../../../../types/packing-list';

export {
  fmtDate, fmtDateTime, isoDate, parseIso, saveBlob, scoreColor, severityColor
} from '../certificados/certificados-utils';

export const STATUS_FALLBACK_LABEL: Record<PackingListStatus, string> = {
  RASCUNHO: 'Rascunho',
  PENDENTE_VALIDACAO: 'Pendente Validação',
  VALIDADO: 'Validado',
  APROVADO: 'Aprovado',
  VINCULADO_EMBARQUE: 'Vinculado Embarque',
  FINALIZADO: 'Finalizado'
};

export function statusClass(s: PackingListStatus): string {
  const map: Record<PackingListStatus, string> = {
    RASCUNHO: 'status-draft',
    PENDENTE_VALIDACAO: 'status-pending',
    VALIDADO: 'status-validated',
    APROVADO: 'status-approved',
    VINCULADO_EMBARQUE: 'status-linked',
    FINALIZADO: 'status-finished'
  };
  return map[s] ?? '';
}

/** VINCULADO_EMBARQUE e FINALIZADO não editam (422 no backend). */
export function podeEditar(s: PackingListStatus): boolean {
  return s !== 'VINCULADO_EMBARQUE' && s !== 'FINALIZADO';
}

/** Próximo passo manual do fluxo (VALIDADO vem de "Validar"). */
export const PROXIMO_STATUS: Record<PackingListStatus, PackingListStatus | null> = {
  RASCUNHO: 'PENDENTE_VALIDACAO',
  PENDENTE_VALIDACAO: null,
  VALIDADO: 'APROVADO',
  APROVADO: 'VINCULADO_EMBARQUE',
  VINCULADO_EMBARQUE: 'FINALIZADO',
  FINALIZADO: null
};

export function fmtWeight(value: number | null | undefined): string {
  return new Intl.NumberFormat('pt-BR', { minimumFractionDigits: 2, maximumFractionDigits: 2 }).format(value ?? 0) + ' kg';
}
