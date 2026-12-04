// Utilitários e estilos compartilhados pelas abas Documentação, IA & Automação e Auditoria.

/** Data/hora em pt-BR (dd/MM/aaaa HH:mm); vazio quando ausente ou inválida. */
export function formatarDataHora(iso: string | null | undefined): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (isNaN(d.getTime())) return iso;
  return d.toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' });
}

export function formatarMoeda(v: number | null | undefined): string {
  if (v == null) return '';
  return v.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' });
}

export function formatarTamanho(bytes: number): string {
  if (bytes >= 1024 * 1024) return (bytes / (1024 * 1024)).toFixed(1).replace('.', ',') + ' MB';
  if (bytes >= 1024) return Math.round(bytes / 1024) + ' KB';
  return bytes + ' B';
}

/** Estilos dos cards/grade das abas (cores do módulo de embarques). */
export const TAB_STYLES = `
  :host { display: block; }
  .tab-title { display: flex; align-items: center; gap: 8px; margin: 0 0 16px; font-size: 1.15rem;
    font-weight: 600; color: var(--primary-color, #1976d2); }
  .tab-title mat-icon { color: var(--primary-color, #1976d2); }
  .aviso-salvar { display: flex; align-items: center; gap: 8px; padding: 16px; border-radius: 8px;
    background: #fff8e1; color: #8a5a00; border: 1px solid #ffe082; }
  .cards-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 16px; }
  @media (max-width: 1100px) { .cards-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); } }
  @media (max-width: 700px) { .cards-grid { grid-template-columns: minmax(0, 1fr); } }
  .card { background: #fff; border: 1px solid var(--border-color, #e9ecef); border-radius: 8px;
    box-shadow: var(--shadow-sm, 0 2px 4px rgba(0,0,0,.1)); padding: 16px; min-width: 0; }
  .card.wide { grid-column: 1 / -1; }
  .card h4 { margin: 0 0 12px; font-size: 1rem; font-weight: 600; color: var(--text-color, #333); }
  .label { font-size: .75rem; text-transform: uppercase; letter-spacing: .5px; color: var(--text-muted, #666);
    font-weight: 500; margin-bottom: 4px; }
  .value { font-size: 1.1rem; font-weight: 600; color: var(--text-color, #333); word-break: break-word; }
  .muted { color: var(--text-muted, #666); font-size: .875rem; }
  .erro { color: var(--danger-color, #d32f2f); font-size: .875rem; }
  .warn { color: var(--warning-dark, #ef6c00); font-size: .875rem; }
  .ok { color: var(--success-color, #388e3c); }
  .actions { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-top: 8px; }
  .row { display: flex; gap: 8px; align-items: center; }
  .row > :first-child { flex: 1; min-width: 0; }
  table.tbl { width: 100%; border-collapse: collapse; font-size: .875rem; }
  table.tbl th, table.tbl td { text-align: left; padding: 6px 8px; border-bottom: 1px solid var(--border-color, #e9ecef); }
  table.tbl th { color: var(--text-muted, #666); font-weight: 500; }
  .badge { display: inline-block; padding: 2px 8px; border-radius: 12px; font-size: .75rem; font-weight: 500;
    background: #e3f2fd; color: var(--primary-dark, #1565c0); }
  .badge.warn-b { background: #fff3e0; color: var(--warning-dark, #ef6c00); }
  .badge.err-b { background: #ffebee; color: var(--danger-dark, #c62828); }
  .badge.ok-b { background: #e8f5e9; color: var(--success-dark, #2e7d32); }
  .badge.ai { background: #ede7f6; color: #5e35b1; }
`;
