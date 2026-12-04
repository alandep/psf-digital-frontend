import * as fc from 'fast-check';
import { formatDateBr, parseDateBr, toIsoDate, parseIsoDate } from './date-utils';

describe('date-utils (property)', () => {
  // Feature: logistica-embarques-portos-transportadoras-producao, Property 15: Ida e volta de formatação de data
  // **Validates: Requirements 21.6**
  it('Property 15: formatDateBr -> parseDateBr devolve a data original sem deslocamento de fuso', () => {
    const calendarDate = fc
      .record({
        year: fc.integer({ min: 1900, max: 2100 }),
        month: fc.integer({ min: 1, max: 12 }),
        day: fc.integer({ min: 1, max: 31 }),
      })
      .filter(({ year, month, day }) => {
        const d = new Date(year, month - 1, day);
        return d.getFullYear() === year && d.getMonth() === month - 1 && d.getDate() === day;
      });

    fc.assert(
      fc.property(calendarDate, fc.integer({ min: 0, max: 23 }), ({ year, month, day }, hour) => {
        // horário arbitrário no dia: não deve influenciar o resultado
        const original = new Date(year, month - 1, day, hour, 30);
        const text = formatDateBr(original);
        expect(text).toMatch(/^\d{2}\/\d{2}\/\d{4}$/);

        const parsed = parseDateBr(text);
        expect(parsed).not.toBeNull();
        expect(parsed!.getFullYear()).toBe(year);
        expect(parsed!.getMonth()).toBe(month - 1);
        expect(parsed!.getDate()).toBe(day);

        // consistência com ISO (sem toISOString)
        expect(parseIsoDate(toIsoDate(parsed))!.getTime()).toBe(parsed!.getTime());
      }),
      { numRuns: 200 },
    );
  });

  it('exemplos: 29/02 bissexto e virada de ano', () => {
    expect(formatDateBr(parseDateBr('29/02/2024'))).toBe('29/02/2024');
    expect(parseDateBr('29/02/2023')).toBeNull();
    expect(formatDateBr(parseDateBr('31/12/1999'))).toBe('31/12/1999');
    expect(formatDateBr(parseDateBr('01/01/2000'))).toBe('01/01/2000');
  });
});
