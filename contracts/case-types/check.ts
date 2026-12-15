// `pnpm case-types:check [files...]`: checks case-type files against the schema and prints every
// problem as file:line path message. With no arguments, checks every published case type.
import { existsSync, readFileSync, readdirSync } from 'node:fs';
import { join, relative } from 'node:path';
import { check } from './case-types.ts';

const published = new URL('../../case-types', import.meta.url).pathname;
const files =
  process.argv.length > 2
    ? process.argv.slice(2)
    : existsSync(published)
      ? readdirSync(published, { recursive: true, encoding: 'utf8' })
          .filter((f) => f.endsWith('.yaml'))
          .map((f) => join(published, f))
      : [];

let failed = 0;
for (const file of files) {
  const problems = check(readFileSync(file, 'utf8'));
  const name = relative(process.cwd(), file);
  if (problems.length === 0) {
    process.stdout.write(`ok    ${name}\n`);
    continue;
  }
  failed++;
  for (const p of problems)
    process.stdout.write(`FAIL  ${name}:${p.line}  ${p.path}  ${p.message}\n`);
}
process.exitCode = failed > 0 ? 1 : 0;
