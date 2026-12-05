import { AbstractControl, ValidationErrors } from '@angular/forms';

/**
 * Espelha o ImoValidator do backend (Fórmula F3): exatamente 7 dígitos ASCII e
 * (d1*7 + d2*6 + d3*5 + d4*4 + d5*3 + d6*2) mod 10 = d7. Sem normalização.
 */
export function imoValido(imo: string | null | undefined): boolean {
  if (typeof imo !== 'string' || !/^[0-9]{7}$/.test(imo)) return false;
  let soma = 0;
  for (let i = 0; i < 6; i++) soma += Number(imo[i]) * (7 - i);
  return soma % 10 === Number(imo[6]);
}

export const IMO_INVALIDO_MENSAGEM = 'IMO inválido';

/** Validador de formulário: chave de erro `imoInvalido`. Campo vazio fica para `Validators.required`. */
export function imoValidator(control: AbstractControl): ValidationErrors | null {
  const v = control.value;
  if (v === null || v === undefined || v === '') return null;
  return imoValido(String(v)) ? null : { imoInvalido: true };
}
