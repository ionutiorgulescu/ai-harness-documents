// Reads a case-type file the way ADR 0024 says: strict YAML 1.2, plain data only, then the JSON
// Schema in contracts/case-type.schema.json. Used by the schema tests and `pnpm case-types:check`;
// the Java API has its own loader (step 3.4), tested against the same files.
import { readFileSync } from 'node:fs';
import { Ajv2020, type ErrorObject } from 'ajv/dist/2020.js';
import addFormats from 'ajv-formats';
import {
  LineCounter,
  isAlias,
  isMap,
  isNode,
  isScalar,
  parseDocument,
  visit,
  type Document,
} from 'yaml';

/** One thing wrong with a file: where (line, and the path inside the data) and what. */
export interface Problem {
  line: number;
  path: string;
  message: string;
}

export const schemaPath = new URL('../case-type.schema.json', import.meta.url);

// strict: a mistake in the schema itself (an unknown keyword, a misspelt one) fails here, not
// silently. allErrors: every problem in a file at once, not just the first.
const ajv = new Ajv2020({ strict: true, allErrors: true });
addFormats.default(ajv, ['regex']);
const validate = ajv.compile(JSON.parse(readFileSync(schemaPath, 'utf8')) as object);

/** Every problem in one case-type file; an empty list means it is valid. */
export function check(source: string): Problem[] {
  const lines = new LineCounter();
  const doc = parseDocument(source, {
    version: '1.2', // `no`, `on` and `1:30` stay strings; only true and false are booleans
    schema: 'core',
    uniqueKeys: true,
    merge: false,
    lineCounter: lines,
  });
  const lineOf = (offset: number | undefined) =>
    offset === undefined ? 1 : lines.linePos(offset).line;

  // Unresolved tags are reported below, with the rest of what isn't plain data.
  const parserProblems = [...doc.errors, ...doc.warnings].filter(
    (e) => e.code !== 'TAG_RESOLVE_FAILED',
  );
  const problems: Problem[] = parserProblems.map((e) => ({
    line: lineOf(e.pos[0]),
    path: '',
    message: (e.message.split('\n')[0] ?? e.code).replace(/ at line \d+, column \d+:?$/, ''),
  }));
  // A case type is plain data: no anchors, aliases or explicit tags, which the parser accepts.
  visit(doc, (_, node) => {
    if (!isNode(node) && !isAlias(node)) return;
    const line = lineOf(node.range?.[0]);
    if (isAlias(node))
      problems.push({ line, path: '', message: `alias *${node.source} not allowed` });
    if (isNode(node) && node.anchor)
      problems.push({ line, path: '', message: `anchor &${node.anchor} not allowed` });
    if (isNode(node) && node.tag)
      problems.push({ line, path: '', message: `tag ${node.tag} not allowed` });
  });
  if (problems.length > 0) return problems;

  if (validate(doc.toJS())) return [];
  const errors = validate.errors ?? [];
  return errors
    .filter((e) => !isKnockOn(e, errors))
    .map((e) => {
      const key = unknownKey(e);
      const node = nodeAt(doc, e.instancePath);
      const keyNode =
        key !== undefined && isMap(node)
          ? node.items.find((pair) => isScalar(pair.key) && pair.key.value === key)?.key
          : undefined;
      return {
        line: lineOf((isNode(keyNode) ? keyNode : node)?.range?.[0]),
        path: e.instancePath || '/',
        message: describe(e),
      };
    });
}

// Errors that only repeat another one: "must match the then schema" wraps the real error, and a
// key whose own value failed is also reported as unknown, because a failed branch evaluates
// nothing.
function isKnockOn(e: ErrorObject, all: ErrorObject[]): boolean {
  if (e.keyword === 'if') return true;
  const key = unknownKey(e);
  return (
    key !== undefined && all.some((o) => o.instancePath.startsWith(`${e.instancePath}/${key}`))
  );
}

function unknownKey(e: ErrorObject): string | undefined {
  const p = e.params as Record<string, unknown>;
  const key = p.unevaluatedProperty ?? p.additionalProperty;
  return typeof key === 'string' ? key : undefined;
}

function nodeAt(doc: Document, pointer: string) {
  const path = pointer
    .split('/')
    .slice(1)
    .map((part) =>
      /^\d+$/.test(part) ? Number(part) : part.replaceAll('~1', '/').replaceAll('~0', '~'),
    );
  const node: unknown = path.length === 0 ? doc.contents : doc.getIn(path, true);
  return isNode(node) ? node : undefined;
}

// Ajv's messages, made specific where they are vague.
function describe(e: ErrorObject): string {
  const p = e.params as Record<string, unknown>;
  switch (e.keyword) {
    case 'unevaluatedProperties':
    case 'additionalProperties': {
      const key = String(p.unevaluatedProperty ?? p.additionalProperty);
      const inField = /\/(form|read)\/\d+$/.test(e.instancePath);
      return `unknown key "${key}" (misspelt, or not allowed ${inField ? "for this field's type" : 'here'})`;
    }
    case 'required':
      return `missing "${String(p.missingProperty)}"`;
    case 'enum':
      return `must be one of: ${(p.allowedValues as unknown[]).map(String).join(', ')}`;
    case 'format':
      return p.format === 'regex' ? 'not a valid regular expression' : (e.message ?? e.keyword);
    default:
      return e.message ?? e.keyword;
  }
}
