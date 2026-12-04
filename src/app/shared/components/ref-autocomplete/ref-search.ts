/** Funções puras de busca/validação para listas de referência (sem dependência de Angular). */

export const REF_INVALID_MESSAGE = 'Selecione um item da lista';

/** Minúscula, sem acentos e sem espaços nas pontas. */
export function normalizeRef(s: string | null | undefined): string {
  return (s ?? '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().toLowerCase();
}

/** true se o texto normalizado de `haystack` contém o termo normalizado `term`. */
export function refMatches(haystack: string | null | undefined, term: string | null | undefined): boolean {
  return normalizeRef(haystack).includes(normalizeRef(term));
}

/**
 * Regra ao sair do campo: texto vazio limpa o valor sem erro; texto que não corresponde a
 * nenhum item resulta em erro 'Selecione um item da lista'.
 */
export function evaluateRefBlur(
  rawText: string | null | undefined,
  match: unknown | undefined
): { clear: boolean; error: string | null } {
  if (!(rawText ?? '').trim()) return { clear: true, error: null };
  if (match) return { clear: false, error: null };
  return { clear: true, error: REF_INVALID_MESSAGE };
}
