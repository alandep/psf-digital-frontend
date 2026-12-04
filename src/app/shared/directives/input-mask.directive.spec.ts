import * as fc from 'fast-check';
import { maskCnpj, maskCpf, maskTelefone } from './input-mask.functions';

const digits = (len: number) =>
  fc.array(fc.integer({ min: 0, max: 9 }), { minLength: len, maxLength: len }).map(a => a.join(''));
const onlyDigits = (s: string) => s.replace(/\D/g, '');

// Feature: logistica-embarques-portos-transportadoras-producao, Property 14: Ida e volta e idempotência de máscara de documento/telefone
// **Validates: Requirements 9.7, 24.6**
describe('InputMask - Property 14: ida e volta e idempotência', () => {
  const cases: Array<[string, (d: string) => string, number]> = [
    ['CPF', maskCpf, 11],
    ['CNPJ', maskCnpj, 14],
    ['telefone 10 dígitos', maskTelefone, 10],
    ['telefone 11 dígitos', maskTelefone, 11]
  ];

  for (const [name, mask, len] of cases) {
    it(`${name}: desmascarar o resultado devolve os dígitos originais`, () => {
      fc.assert(
        fc.property(digits(len), d => onlyDigits(mask(d)) === d),
        { numRuns: 100 }
      );
    });

    it(`${name}: aplicar a máscara sobre o resultado é idempotente`, () => {
      fc.assert(
        fc.property(digits(len), d => {
          const m = mask(d);
          return mask(onlyDigits(m)) === m;
        }),
        { numRuns: 100 }
      );
    });
  }
});
