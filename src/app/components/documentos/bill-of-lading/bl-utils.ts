import { BLStatus, BLType } from '../../../../types/bill-of-lading';

export {
  fmtDate, fmtDateTime, isoDate, parseIso, saveBlob, scoreColor, severityColor
} from '../certificados/certificados-utils';

export const STATUS_FALLBACK_LABEL: Record<BLStatus, string> = {
  DRAFT: 'Rascunho',
  ISSUED: 'Emitido',
  SURRENDERED: 'Surrendered',
  RELEASED: 'Liberado'
};

export const TYPE_FALLBACK_LABEL: Record<BLType, string> = {
  OBL: 'Original Bill of Lading',
  SWB: 'Sea Waybill',
  TBL: 'Telex Release BL'
};

/** SURRENDERED e RELEASED não editam (422 no backend). */
export function podeEditar(s: BLStatus): boolean {
  return s === 'DRAFT' || s === 'ISSUED';
}

/** Próximos status permitidos (SWB nunca vai a SURRENDERED). */
export function statusPermitidos(s: BLStatus, type: BLType): BLStatus[] {
  switch (s) {
    case 'DRAFT': return ['ISSUED'];
    case 'ISSUED': return type === 'SWB' ? ['RELEASED'] : ['SURRENDERED', 'RELEASED'];
    case 'SURRENDERED': return ['RELEASED'];
    default: return [];
  }
}

/** Próximo passo principal do fluxo. */
export function proximoStatus(s: BLStatus, type: BLType): BLStatus | null {
  return statusPermitidos(s, type)[0] ?? null;
}

export const PROXIMO_LABEL: Record<BLStatus, string> = {
  DRAFT: 'Emitir',
  ISSUED: 'Surrender',
  SURRENDERED: 'Liberar',
  RELEASED: ''
};

/** Rótulo do botão de avanço considerando o tipo (SWB de ISSUED vai direto a Liberado). */
export function proximoLabel(s: BLStatus, type: BLType): string {
  if (s === 'ISSUED' && type === 'SWB') return 'Liberar';
  return PROXIMO_LABEL[s];
}

/** Dígito verificador ISO 6346 (4 letras + 6 dígitos + 1 dígito de controle). */
export function isoContainerValido(code: string): boolean {
  if (!/^[A-Z]{4}\d{7}$/.test(code)) return false;
  const letterValues: Record<string, number> = {};
  let v = 10;
  for (const ch of 'ABCDEFGHIJKLMNOPQRSTUVWXYZ') {
    if (v % 11 === 0) v++;
    letterValues[ch] = v++;
  }
  let sum = 0;
  for (let i = 0; i < 10; i++) {
    const ch = code[i];
    const val = i < 4 ? letterValues[ch] : Number(ch);
    sum += val * Math.pow(2, i);
  }
  const check = (sum % 11) % 10;
  return check === Number(code[10]);
}

export function fmtNum(value: number | null | undefined, digits = 2): string {
  return new Intl.NumberFormat('pt-BR', { minimumFractionDigits: digits, maximumFractionDigits: digits }).format(value ?? 0);
}
