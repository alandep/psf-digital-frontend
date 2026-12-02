import { REStatus } from '../../../../types/registro-exportacao';

export function reStatusColor(status: REStatus): string {
  switch (status) {
    case 'CONVERTIDO': return 'green';
    case 'VALIDADO': return 'blue';
    case 'IMPORTADO': return 'purple';
    case 'PENDENTE': return 'orange';
    case 'DIVERGENTE': return 'red';
    default: return 'grey';
  }
}

export function reStatusIcon(status: REStatus): string {
  switch (status) {
    case 'CONVERTIDO': return 'check_circle';
    case 'VALIDADO': return 'verified';
    case 'IMPORTADO': return 'download_done';
    case 'PENDENTE': return 'hourglass_top';
    case 'DIVERGENTE': return 'warning';
    case 'ARQUIVADO': return 'archive';
    default: return 'circle';
  }
}

export function reScoreColor(score: number | null | undefined): string {
  const s = score ?? 0;
  if (s >= 80) return 'green';
  if (s >= 60) return 'yellow';
  return 'red';
}
