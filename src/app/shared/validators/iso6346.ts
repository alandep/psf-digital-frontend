import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** Normaliza o número do container: maiúsculas, sem espaços ou hífens. */
export function normalizeContainerNumber(raw: string | null | undefined): string {
  return (raw ?? '').toUpperCase().replace(/[\s-]/g, '');
}

/** Valor da letra na ISO 6346: A=10, B=12, ... (múltiplos de 11 são pulados). */
function letterValue(ch: string): number {
  let v = 10;
  for (let c = 65; c < ch.charCodeAt(0); c++) {
    v++;
    if (v % 11 === 0) v++;
  }
  return v;
}

/** Dígito verificador esperado para os 10 primeiros caracteres (4 letras + 6 dígitos). */
export function iso6346CheckDigit(first10: string): number {
  let sum = 0;
  for (let i = 0; i < 10; i++) {
    const ch = first10[i];
    const v = /[A-Z]/.test(ch) ? letterValue(ch) : Number(ch);
    sum += v * Math.pow(2, i);
  }
  return (sum % 11) % 10;
}

/** ISO 6346: 4 letras, 6 dígitos de série e 1 dígito verificador válido. */
export function isValidIso6346(raw: string | null | undefined): boolean {
  const n = normalizeContainerNumber(raw);
  if (!/^[A-Z]{4}\d{7}$/.test(n)) return false;
  return iso6346CheckDigit(n.substring(0, 10)) === Number(n[10]);
}

/** Validator reativo: ignora vazio (use Validators.required); marca `iso6346` quando inválido. */
export function iso6346Validator(): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const v = control.value as string | null;
    if (!v) return null;
    return isValidIso6346(v) ? null : { iso6346: true };
  };
}
