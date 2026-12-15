import { readFileSync, readdirSync, existsSync } from 'node:fs';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import { check } from './case-types.ts';

const examples = new URL('../examples/case-types/', import.meta.url).pathname;
const published = new URL('../../case-types/', import.meta.url).pathname;
const yamlIn = (dir: string, recursive = false) =>
  existsSync(dir)
    ? readdirSync(dir, { recursive, encoding: 'utf8' })
        .filter((f) => f.endsWith('.yaml'))
        .sort()
    : [];

describe('valid examples', () => {
  it.each(yamlIn(join(examples, 'valid')))('%s has no problems', (file) => {
    expect(check(readFileSync(join(examples, 'valid', file), 'utf8'))).toEqual([]);
  });
});

describe('invalid examples', () => {
  // Each one says on its second line which problem it must produce: `# error: <path> <message>`.
  it.each(yamlIn(join(examples, 'invalid')))('%s fails for its stated reason', (file) => {
    const source = readFileSync(join(examples, 'invalid', file), 'utf8');
    const expected = /^# error: (.+)$/m.exec(source)?.[1];
    expect(expected, 'the file names its expected error').toBeDefined();
    const problems = check(source).map((p) => `${p.path} ${p.message}`);
    expect(
      problems.some((p) => p.includes(expected ?? '')),
      problems.join('\n'),
    ).toBe(true);
  });
});

// The schema only changes in compatible ways (ADR 0024): every published version must keep
// validating, whatever is added to the schema later.
describe('published case types', () => {
  const files = yamlIn(published, true);
  it.skipIf(files.length > 0)('none published yet', () => undefined);
  it.each(files)('%s is valid', (file) => {
    expect(check(readFileSync(join(published, file), 'utf8'))).toEqual([]);
  });
});

describe('problems', () => {
  it('give the line of the key at fault', () => {
    const source = readFileSync(join(examples, 'invalid', 'misspelt-limit.yaml'), 'utf8');
    const line = source.split('\n').findIndex((l) => l.includes('maxLenght:')) + 1;
    expect(check(source)).toEqual([expect.objectContaining({ line, path: '/form/0' })]);
  });

  it('are reported once, not again as the errors they cause', () => {
    const source = readFileSync(join(examples, 'invalid', 'broken-pattern.yaml'), 'utf8');
    expect(check(source)).toEqual([
      expect.objectContaining({
        path: '/form/0/pattern',
        message: 'not a valid regular expression',
      }),
    ]);
  });

  it('are all reported at once', () => {
    const source = 'id: Bad\nversion: 0\ntitle: x\ndocuments: []\nform: []\n';
    expect(check(source).map((p) => p.path)).toEqual(['/id', '/version', '/documents']);
  });
});
