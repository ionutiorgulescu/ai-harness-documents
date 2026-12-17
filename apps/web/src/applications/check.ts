import type { ApplicationProblem, CaseType, DocumentType, Field, FieldValues } from '../api/client';

/**
 * The applicant's answers as typed: every field's text, '' when left empty. Yes-no fields hold
 * 'yes' or 'no'. Turned into the API's values by {@link toValues}.
 */
export type Answers = Record<string, string>;

/** The file chosen for each document, by document id. */
export type Files = Record<string, File | undefined>;

/**
 * The same checks as the API's (core's ApplicationCheck), with the same words, so the applicant
 * hears about a problem before a 10 MB upload. The API checks again whatever this says: it alone
 * judges a file by its first bytes; here the browser's idea of the file's type is used.
 */
export function checkApplication(
  caseType: CaseType,
  answers: Answers,
  files: Files,
  today: string,
): ApplicationProblem[] {
  const problems: ApplicationProblem[] = [];
  for (const field of caseType.form) {
    const answer = answers[field.id] ?? '';
    // Blank text counts as not filled in, as the API sees it.
    const problem =
      answer.trim() === ''
        ? field.required
          ? 'Fill this in.'
          : null
        : fieldProblem(field, answer, today);
    if (problem !== null) problems.push({ at: `values.${field.id}`, message: problem });
  }
  for (const document of caseType.documents) {
    const problem = fileProblem(document, files[document.id]);
    if (problem !== null) problems.push({ at: `documents.${document.id}`, message: problem });
  }
  return problems;
}

/** The answers as the API takes them: numbers as numbers, yes-no as booleans, empty ones left out. */
export function toValues(caseType: CaseType, answers: Answers): FieldValues {
  const values: FieldValues = {};
  for (const field of caseType.form) {
    const answer = answers[field.id] ?? '';
    if (answer.trim() === '') continue;
    if (field.type === 'number' && NUMBER.test(answer.trim()))
      values[field.id] = Number(answer.trim());
    else if (field.type === 'yes-no') values[field.id] = answer === 'yes';
    else values[field.id] = field.type === 'text' ? answer : answer.trim();
  }
  return values;
}

/** Today's date where the applicants are, as YYYY-MM-DD: what "today" means in a date's limits. */
export function todayIn(timeZone: string, now: Date = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone }).format(now); // en-CA writes YYYY-MM-DD
}

const NUMBER = /^-?\d+(\.\d+)?$/;
const DATE = 'Must be a date, as YYYY-MM-DD.';
// One @, something on each side, a dot in the domain, no spaces: as the API checks.
const EMAIL = /^[^@\s]+@[^@\s]+\.[^@\s]+$/;
const MEGABYTE = 1024 * 1024;

function fieldProblem(field: Field, answer: string, today: string): string | null {
  switch (field.type) {
    case 'text':
      return textProblem(field, answer);
    case 'date':
      return dateProblem(field, answer.trim(), today);
    case 'number':
      return numberProblem(field, answer.trim());
    case 'choice':
      return field.options.some((option) => option.value === answer)
        ? null
        : 'Pick one of the options.';
    case 'yes-no':
      return answer === 'yes' || answer === 'no' ? null : 'Must be yes or no.';
    case 'email':
      return answer.trim().length <= 254 && EMAIL.test(answer.trim())
        ? null
        : 'Must be an email address.';
    default:
      return field satisfies never;
  }
}

function textProblem(field: Extract<Field, { type: 'text' }>, text: string): string | null {
  // Code points, as the API counts them (Java's codePointCount), not UTF-16 units.
  // eslint-disable-next-line @typescript-eslint/no-misused-spread -- code points are what's wanted
  const length = [...text].length;
  if (field.minLength !== undefined && length < field.minLength) {
    return `Must be at least ${field.minLength} characters.`;
  }
  if (length > field.maxLength) return `Must be at most ${field.maxLength} characters.`;
  if (!field.multiline && /[\r\n]/.test(text)) return 'Must be on one line.';
  if (field.pattern !== undefined && !matches(field.pattern, text)) {
    return `Isn't in the expected form.${field.help ? ` ${field.help}` : ''}`;
  }
  return null;
}

/** The whole text against the case type's pattern; one JavaScript can't read is left to the API. */
function matches(pattern: string, text: string): boolean {
  try {
    return new RegExp(`^(?:${pattern})$`, 'u').test(text);
  } catch {
    return true;
  }
}

function dateProblem(
  field: Extract<Field, { type: 'date' }>,
  text: string,
  today: string,
): string | null {
  if (!isDate(text)) return DATE;
  if (field.min !== undefined) {
    const min = field.min === 'today' ? today : field.min;
    if (text < min)
      return field.min === 'today' ? "Can't be in the past." : `Can't be before ${shown(min)}.`;
  }
  if (field.max !== undefined) {
    const max = field.max === 'today' ? today : field.max;
    if (text > max)
      return field.max === 'today' ? "Can't be in the future." : `Can't be after ${shown(max)}.`;
  }
  return null; // YYYY-MM-DD strings compare as dates
}

/** A real day written as YYYY-MM-DD: 2026-02-30 is not. */
function isDate(text: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(text)) return false;
  const date = new Date(`${text}T00:00:00Z`);
  return !Number.isNaN(date.getTime()) && date.toISOString().startsWith(text);
}

function shown(date: string): string {
  return new Date(`${date}T00:00:00Z`).toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  });
}

function numberProblem(field: Extract<Field, { type: 'number' }>, text: string): string | null {
  if (!NUMBER.test(text)) return 'Must be a number.';
  const number = Number(text);
  if (field.integer && !Number.isInteger(number)) return 'Must be a whole number.';
  if (field.min !== undefined && number < field.min) return `Must be at least ${field.min}.`;
  if (field.max !== undefined && number > field.max) return `Must be at most ${field.max}.`;
  return null;
}

function fileProblem(document: DocumentType, file: File | undefined): string | null {
  if (file === undefined) return 'Attach this document.';
  if (file.size === 0) return 'The file is empty.';
  if (file.size > document.maxSizeMb * MEGABYTE) return `Must be at most ${document.maxSizeMb} MB.`;
  if (!(document.accept as string[]).includes(file.type)) return `Must be ${accepted(document)}.`;
  return null;
}

const KIND: Record<DocumentType['accept'][number], string> = {
  'application/pdf': 'PDF',
  'image/jpeg': 'JPEG',
  'image/png': 'PNG',
};

/** "a PDF", "a PDF or PNG", "a PDF, JPEG or PNG": as the API words it. */
function accepted(document: DocumentType): string {
  const kinds = document.accept.map((type) => KIND[type]);
  const last = kinds.pop();
  return kinds.length === 0 ? `a ${last}` : `a ${kinds.join(', ')} or ${last}`;
}
