import { DueStatus } from '../../../../types/due';

export function dueStatusColor(status: DueStatus): string {
  switch (status) {
    case 'CONCLUIDO': case 'AVERBADO': case 'LIBERADO': return 'green';
    case 'REJEITADO': return 'red';
    case 'ENVIADO': case 'RECEBIDO': case 'EM_ANALISE': return 'blue';
    case 'PRONTO_ENVIO': case 'VALIDACAO': return 'orange';
    default: return 'grey';
  }
}

export function dueStatusIcon(status: DueStatus): string {
  switch (status) {
    case 'CONCLUIDO': return 'check_circle';
    case 'AVERBADO': return 'verified';
    case 'LIBERADO': return 'task_alt';
    case 'REJEITADO': return 'cancel';
    case 'ENVIADO': return 'send';
    case 'RECEBIDO': return 'inbox';
    case 'EM_ANALISE': return 'hourglass_top';
    case 'PRONTO_ENVIO': return 'rocket_launch';
    case 'VALIDACAO': return 'fact_check';
    case 'RASCUNHO': return 'draft';
    default: return 'circle';
  }
}

export function dueScoreColor(score: number | null | undefined): string {
  const s = score ?? 0;
  if (s >= 80) return 'green';
  if (s >= 60) return 'yellow';
  return 'red';
}

/** Dispara o download de um Blob no navegador. */
export function saveBlob(blob: Blob, filename: string): void {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

export function isoDate(d: Date | string | null | undefined): string | null {
  if (!d) return null;
  const date = d instanceof Date ? d : new Date(d);
  if (isNaN(date.getTime())) return null;
  const p = (n: number) => String(n).padStart(2, '0');
  return `${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())}`;
}
