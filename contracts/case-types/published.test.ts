import { describe, expect, it } from 'vitest';
import { rewrites } from './published.ts';

describe('published case-type versions', () => {
  it('allows a new version next to an old one', () => {
    expect(rewrites('A\tcase-types/car-sale/2.yaml\n')).toEqual([]);
  });

  it('refuses an edited version', () => {
    expect(rewrites('M\tcase-types/car-sale/1.yaml\n')).toEqual([
      { file: 'case-types/car-sale/1.yaml', change: 'changed' },
    ]);
  });

  it('refuses a removed version, and a renamed one as a removal', () => {
    expect(rewrites('D\tcase-types/car-sale/1.yaml\nA\tcase-types/car-sale/2.yaml\n')).toEqual([
      { file: 'case-types/car-sale/1.yaml', change: 'removed' },
    ]);
  });

  it('ignores files that are not versions', () => {
    expect(rewrites('M\tcase-types/README.md\nM\tcontracts/case-type.schema.json\n')).toEqual([]);
  });
});
