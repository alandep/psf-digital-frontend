import {
  CertificadoDownload, CertificadoStatus, CertificadoTipo, RejectionRisk, RequirementLevel, Severity
} from '../../../../types/certificados-exportacao';

export function saveBlob(d: CertificadoDownload): void {
  const url = URL.createObjectURL(d.blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = d.filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/** Formata data ISO (yyyy-MM-dd ou timestamp) em dd/mm/aaaa sem deslocar o dia por fuso. */
export function fmtDate(v: string | null | undefined): string {
  if (!v) return '-';
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(v);
  if (m) return `${m[3]}/${m[2]}/${m[1]}`;
  const d = new Date(v);
  return isNaN(d.getTime()) ? '-' : d.toLocaleDateString('pt-BR');
}

export function fmtDateTime(v: string | null | undefined): string {
  if (!v) return '-';
  const d = new Date(v);
  return isNaN(d.getTime()) ? '-' : d.toLocaleString('pt-BR');
}

export function statusColor(s: CertificadoStatus): string {
  switch (s) {
    case 'VALIDO': case 'VINCULADO': return 'green';
    case 'VENCIDO': return 'red';
    case 'PENDENTE': case 'SOLICITADO': return 'orange';
    case 'EMITIDO': return 'blue';
    default: return 'grey';
  }
}

export function statusIcon(s: CertificadoStatus): string {
  switch (s) {
    case 'VALIDO': return 'check_circle';
    case 'VENCIDO': return 'cancel';
    case 'PENDENTE': return 'hourglass_top';
    case 'SOLICITADO': return 'send';
    case 'EMITIDO': return 'task_alt';
    case 'VINCULADO': return 'link';
    case 'ARQUIVADO': return 'archive';
    default: return 'circle';
  }
}

export function tipoColor(t: CertificadoTipo): string {
  switch (t) {
    case 'FITOSSANITARIO': return 'green';
    case 'ORIGEM': return 'blue';
    case 'QUALIDADE': return 'purple';
    case 'ANALISE_LABORATORIAL': return 'orange';
    case 'HALAL': return 'teal';
    case 'KOSHER': return 'indigo';
    case 'ORGANICO': return 'lime';
    case 'SANITARIO': return 'red';
    case 'FUMIGACAO': return 'brown';
    default: return 'grey';
  }
}

export function scoreColor(score: number | null | undefined): string {
  const s = score ?? 0;
  if (s >= 80) return 'green';
  if (s >= 60) return 'yellow';
  return 'red';
}

export function riskColor(r: RejectionRisk | null | undefined): string {
  return r === 'HIGH' ? 'red' : r === 'MEDIUM' ? 'orange' : 'green';
}

export function riskLabel(r: RejectionRisk | null | undefined): string {
  return r === 'HIGH' ? 'Alto' : r === 'MEDIUM' ? 'Médio' : r === 'LOW' ? 'Baixo' : '-';
}

export function severityColor(s: Severity): string {
  return s === 'CRITICAL' ? 'red' : s === 'HIGH' ? 'orange' : s === 'MEDIUM' ? 'yellow' : 'blue';
}

export function levelLabel(l: RequirementLevel): string {
  return l === 'OBRIGATORIO' ? 'Obrigatório' : l === 'RECOMENDADO' ? 'Recomendado' : 'Opcional';
}

export function levelColor(l: RequirementLevel): string {
  return l === 'OBRIGATORIO' ? 'red' : l === 'RECOMENDADO' ? 'orange' : 'grey';
}

/** Date local -> yyyy-MM-dd. */
export function isoDate(d: Date | null | undefined): string | undefined {
  if (!d) return undefined;
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

export function parseIso(v: string | null | undefined): Date | null {
  const m = v ? /^(\d{4})-(\d{2})-(\d{2})/.exec(v) : null;
  return m ? new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])) : null;
}
