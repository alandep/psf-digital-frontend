/** Funções puras de máscara usadas pelo InputMaskDirective. Recebem apenas dígitos. */

export function maskCpf(d: string): string {
  const s = d.slice(0, 11);
  let out = s;
  if (s.length > 9) {
    out = `${s.slice(0, 3)}.${s.slice(3, 6)}.${s.slice(6, 9)}-${s.slice(9)}`;
  } else if (s.length > 6) {
    out = `${s.slice(0, 3)}.${s.slice(3, 6)}.${s.slice(6)}`;
  } else if (s.length > 3) {
    out = `${s.slice(0, 3)}.${s.slice(3)}`;
  }
  return out;
}

export function maskCnpj(d: string): string {
  const s = d.slice(0, 14);
  let out = s;
  if (s.length > 12) {
    out = `${s.slice(0, 2)}.${s.slice(2, 5)}.${s.slice(5, 8)}/${s.slice(8, 12)}-${s.slice(12)}`;
  } else if (s.length > 8) {
    out = `${s.slice(0, 2)}.${s.slice(2, 5)}.${s.slice(5, 8)}/${s.slice(8)}`;
  } else if (s.length > 5) {
    out = `${s.slice(0, 2)}.${s.slice(2, 5)}.${s.slice(5)}`;
  } else if (s.length > 2) {
    out = `${s.slice(0, 2)}.${s.slice(2)}`;
  }
  return out;
}

export function maskTelefone(d: string): string {
  const s = d.slice(0, 11);
  if (s.length === 0) {
    return '';
  }
  if (s.length <= 2) {
    return `(${s}`;
  }
  if (s.length <= 6) {
    return `(${s.slice(0, 2)}) ${s.slice(2)}`;
  }
  if (s.length <= 10) {
    return `(${s.slice(0, 2)}) ${s.slice(2, 6)}-${s.slice(6)}`;
  }
  return `(${s.slice(0, 2)}) ${s.slice(2, 7)}-${s.slice(7)}`;
}

/** NCM 0000.00.00 (aceita prefixos de 2 a 8 digitos: 0901, 0901.11). */
export function maskNcm(d: string): string {
  const s = d.slice(0, 8);
  if (s.length > 6) return `${s.slice(0, 4)}.${s.slice(4, 6)}.${s.slice(6)}`;
  if (s.length > 4) return `${s.slice(0, 4)}.${s.slice(4)}`;
  return s;
}
