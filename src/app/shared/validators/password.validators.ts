import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

export type PasswordStrengthLevel = 'empty' | 'weak' | 'medium' | 'strong' | 'very-strong';

export interface PasswordCheck {
  key: 'length' | 'letter' | 'digit' | 'case' | 'symbol';
  label: string;
  ok: boolean;
}

export interface PasswordStrength {
  level: PasswordStrengthLevel;
  /** 0-100, para o mat-progress-bar. */
  percent: number;
  label: string;
  /** Cor do tema Material: warn (fraca), accent (media) e primary (forte). */
  color: 'warn' | 'accent' | 'primary';
  checks: PasswordCheck[];
}

/** Avalia a forca da senha enquanto o usuario digita (so orienta; a regra minima esta em passwordPolicyValidator). */
export function evaluatePasswordStrength(value: string | null | undefined): PasswordStrength {
  const v = value ?? '';
  const checks: PasswordCheck[] = [
    { key: 'length', label: 'Mínimo de 8 caracteres', ok: v.length >= 8 },
    { key: 'letter', label: 'Letras', ok: /[A-Za-z]/.test(v) },
    { key: 'digit', label: 'Números', ok: /\d/.test(v) },
    { key: 'case', label: 'Maiúsculas e minúsculas', ok: /[a-z]/.test(v) && /[A-Z]/.test(v) },
    { key: 'symbol', label: 'Símbolo (ex.: ! @ # $)', ok: /[^A-Za-z0-9]/.test(v) },
  ];
  if (!v) {
    return { level: 'empty', percent: 0, label: '', color: 'warn', checks };
  }
  let score = checks.filter((c) => c.ok).length;
  if (v.length >= 12) {
    score += 1;
  }
  // Senha curta nunca passa de "fraca"; sequencias/repeticoes derrubam um nivel.
  const repetitive = /^(.)\1+$/.test(v) || /(.)\1{3,}/.test(v) || /(0123|1234|2345|3456|4567|5678|6789|abcd|qwer|senha|password)/i.test(v);
  if (repetitive) {
    score -= 2;
  }
  if (v.length < 8) {
    score = Math.min(score, 2);
  }
  if (score <= 2) {
    return { level: 'weak', percent: 25, label: 'Fraca', color: 'warn', checks };
  }
  if (score <= 4) {
    return { level: 'medium', percent: 55, label: 'Média', color: 'accent', checks };
  }
  if (score === 5) {
    return { level: 'strong', percent: 80, label: 'Forte', color: 'primary', checks };
  }
  return { level: 'very-strong', percent: 100, label: 'Muito forte', color: 'primary', checks };
}

/** Regra minima aceita pelo backend: 8+ caracteres com letras e numeros. */
export function passwordPolicyValidator(): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const v = (control.value as string | null) ?? '';
    if (!v) {
      return null;
    }
    return /[A-Za-z]/.test(v) && /\d/.test(v) ? null : { passwordPolicy: true };
  };
}

/** Valida que o campo e igual ao controle irmao informado (ex.: confirmar senha). */
export function matchesControl(otherName: string): ValidatorFn {
  return (control: AbstractControl): ValidationErrors | null => {
    const other = control.parent?.get(otherName);
    if (!other) {
      return null;
    }
    return control.value === other.value ? null : { mismatch: true };
  };
}