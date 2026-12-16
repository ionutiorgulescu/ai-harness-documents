// `pnpm case-types:published [base]`: fails if this branch changes or removes a case-type version
// that is on the base (default origin/main). A change belongs in a new version file (ADR 0025).
import { execFileSync } from 'node:child_process';
import { rewrites } from './published.ts';

const base = process.argv[2] ?? 'origin/main';
const diff = execFileSync(
  'git',
  ['diff', '--name-status', '--no-renames', `${base}...HEAD`, '--', ':(top)case-types'],
  { encoding: 'utf8' },
);

const found = rewrites(diff);
for (const { file, change } of found)
  process.stdout.write(
    `FAIL  ${file}  ${change}, but it is published on ${base}; put the change in a new version file\n`,
  );
if (found.length === 0) process.stdout.write(`ok    no published version changed since ${base}\n`);
process.exitCode = found.length > 0 ? 1 : 0;
