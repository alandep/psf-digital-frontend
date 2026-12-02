import { InvoiceStatus } from '../../../../types/invoice';

export {
  fmtDate, fmtDateTime, isoDate, parseIso, saveBlob, scoreColor, severityColor
} from '../certificados/certificados-utils';

export function statusColor(s: InvoiceStatus): string {
  switch (s) {
    case 'RASCUNHO': return 'grey';
    case 'GERADA': return 'blue';
    case 'EDITADA': return 'orange';
    case 'VALIDADA': return 'purple';
    case 'APROVADA': return 'green';
    case 'ENVIADA': return 'teal';
    case 'UTILIZADA': return 'indigo';
    case 'ARQUIVADA': return 'brown';
    default: return 'grey';
  }
}

export function statusIcon(s: InvoiceStatus): string {
  switch (s) {
    case 'RASCUNHO': return 'edit_note';
    case 'GERADA': return 'description';
    case 'EDITADA': return 'edit';
    case 'VALIDADA': return 'fact_check';
    case 'APROVADA': return 'check_circle';
    case 'ENVIADA': return 'send';
    case 'UTILIZADA': return 'task_alt';
    case 'ARQUIVADA': return 'archive';
    default: return 'circle';
  }
}

export function fmtMoney(value: number | null | undefined, currency: string | null | undefined): string {
  const v = (value ?? 0).toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return currency ? `${currency} ${v}` : v;
}

/** Só edita enquanto não ENVIADA/UTILIZADA/ARQUIVADA. */
export function podeEditar(s: InvoiceStatus): boolean {
  return s !== 'ENVIADA' && s !== 'UTILIZADA' && s !== 'ARQUIVADA';
}

/** Próximos status manuais (VALIDADA vem de "Validar"). */
export const PROXIMOS_STATUS: Record<InvoiceStatus, InvoiceStatus[]> = {
  RASCUNHO: [], GERADA: [], EDITADA: [], VALIDADA: ['APROVADA'], APROVADA: ['ENVIADA'],
  ENVIADA: ['UTILIZADA'], UTILIZADA: [], ARQUIVADA: []
};
