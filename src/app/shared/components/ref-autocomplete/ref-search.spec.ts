import * as fc from 'fast-check';
import { normalizeRef, refMatches } from './ref-search';

// Feature: logistica-embarques-portos-transportadoras-producao, Property 17: Busca normalizada em Combo_Referencia
// **Validates: Requirements 19.3**
describe('ref-search (Property 17)', () => {
  const alphabet = [...'abcdeiou ãáâàéêíóôõúüçÃÁÉÍÓÚÇ01-'];
  const text = fc.array(fc.constantFrom(...alphabet), { maxLength: 12 }).map(a => a.join(''));
  const option = fc.record({ nome: text, codigo: text });

  /** Variação de caixa e de acentuação (NFC/NFD/sem acento) do termo. */
  const variant = (base: string, flags: boolean[], mode: number): string => {
    const cased = [...base].map((c, i) => (flags[i % flags.length] ? c.toUpperCase() : c.toLowerCase())).join('');
    if (mode === 0) return cased.normalize('NFC');
    if (mode === 1) return cased.normalize('NFD');
    return cased.normalize('NFD').replace(/[\u0300-\u036f]/g, '');
  };

  const filter = (opts: { nome: string; codigo: string }[], term: string) =>
    opts.filter(o => refMatches(o.nome, term) || refMatches(o.codigo, term));

  it('filtrar por variações de caixa/acento equivale a filtrar pelo termo normalizado', () => {
    fc.assert(
      fc.property(
        fc.array(option, { maxLength: 15 }),
        text,
        fc.array(fc.boolean(), { minLength: 1, maxLength: 12 }),
        fc.integer({ min: 0, max: 2 }),
        (opts, base, flags, mode) => {
          const term = variant(base, flags, mode);
          const expected = opts.filter(
            o => normalizeRef(o.nome).includes(normalizeRef(term)) || normalizeRef(o.codigo).includes(normalizeRef(term))
          );
          const actual = filter(opts, term);
          // mesmo conjunto que o obtido pelo termo já normalizado
          const viaNormalized = filter(opts, normalizeRef(term));
          return (
            JSON.stringify(actual) === JSON.stringify(expected) &&
            JSON.stringify(actual) === JSON.stringify(viaNormalized)
          );
        }
      ),
      { numRuns: 100 }
    );
  });

  it('termo vazio retorna todas as opções e normalizeRef é idempotente', () => {
    fc.assert(
      fc.property(fc.array(option, { maxLength: 10 }), text, (opts, s) => {
        return filter(opts, '').length === opts.length && normalizeRef(normalizeRef(s)) === normalizeRef(s);
      }),
      { numRuns: 100 }
    );
  });
});
