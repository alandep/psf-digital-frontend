/**
 * Utilitários de data para a UI (pt-BR, semana iniciando no domingo).
 * O datepicker usa PT_BR_DATE_PROVIDERS (pt-br-date-adapter.ts) com MAT_DATE_LOCALE 'pt-BR';
 * NativeDateAdapter já usa domingo como primeiro dia da semana.
 * Todas as funções trabalham com data local (sem horário), evitando deslocamento de fuso.
 */

export const DATE_LOCALE = 'pt-BR';
export const FIRST_DAY_OF_WEEK = 0; // domingo

const pad = (n: number, len = 2): string => String(n).padStart(len, '0');

/** Formata Date como dd/MM/aaaa. Retorna '' se nulo/inválido. */
export function formatDateBr(d: Date | null | undefined): string {
  if (!d || isNaN(d.getTime())) return '';
  return `${pad(d.getDate())}/${pad(d.getMonth() + 1)}/${pad(d.getFullYear(), 4)}`;
}

/** Interpreta dd/MM/aaaa (também dd/MM/aa, separadores / . -). Retorna null se inválido. */
export function parseDateBr(text: string | null | undefined): Date | null {
  const m = /^(\d{1,2})[/.-](\d{1,2})[/.-](\d{2}|\d{4})$/.exec((text ?? '').trim());
  if (!m) return null;
  const day = Number(m[1]);
  const month = Number(m[2]);
  const year = m[3].length === 2 ? 2000 + Number(m[3]) : Number(m[3]);
  return buildLocalDate(year, month, day);
}

/** Converte Date para ISO aaaa-MM-dd usando componentes locais (sem toISOString). */
export function toIsoDate(d: Date | null | undefined): string | null {
  if (!d || isNaN(d.getTime())) return null;
  return `${pad(d.getFullYear(), 4)}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
}

/** Interpreta aaaa-MM-dd (ou prefixo de ISO datetime) como data local, sem deslocamento de fuso. */
export function parseIsoDate(iso: string | null | undefined): Date | null {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec((iso ?? '').trim());
  return m ? buildLocalDate(Number(m[1]), Number(m[2]), Number(m[3])) : null;
}

/** Converte texto dd/MM/aaaa direto para aaaa-MM-dd (null se inválido). */
export function brTextToIso(text: string | null | undefined): string | null {
  return toIsoDate(parseDateBr(text));
}

/** Converte aaaa-MM-dd para dd/MM/aaaa ('' se inválido). */
export function isoToBrText(iso: string | null | undefined): string {
  return formatDateBr(parseIsoDate(iso));
}

function buildLocalDate(year: number, month: number, day: number): Date | null {
  const d = new Date(year, month - 1, day);
  d.setFullYear(year); // anos < 100 não são remapeados para 19xx
  const ok = d.getFullYear() === year && d.getMonth() === month - 1 && d.getDate() === day;
  return ok ? d : null;
}
