import * as fc from 'fast-check';

describe('fast-check smoke', () => {
  it('soma é comutativa (100 iterações)', () => {
    fc.assert(
      fc.property(fc.integer(), fc.integer(), (a, b) => a + b === b + a),
      { numRuns: 100 }
    );
  });
});
