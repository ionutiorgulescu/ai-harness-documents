import type { DocumentType, Field } from '../api/client';

/**
 * What a field accepts, in plain words: "A date, not in the future". Patterns aren't shown; the
 * field's help says the same thing for people. One case per field type, like the React side of
 * a NestJS DTO: TypeScript fails the build if the contract adds a type this doesn't handle.
 */
export function describeField(field: Field): string {
  switch (field.type) {
    case 'text':
      return sentence(field.multiline ? 'Text, on several lines' : 'Text', length(field));
    case 'date':
      return sentence(
        'A date',
        dateLimit('on or after', 'not in the past', field.min),
        dateLimit('on or before', 'not in the future', field.max),
      );
    case 'number':
      return sentence(
        `${field.integer ? 'A whole number' : 'A number'}${field.unit ? ` in ${field.unit}` : ''}`,
        field.min === undefined ? undefined : `at least ${field.min}`,
        field.max === undefined ? undefined : `at most ${field.max}`,
      );
    case 'choice':
      return `One of: ${field.options.map((option) => option.label).join(', ')}`;
    case 'yes-no':
      return 'Yes or no';
    case 'email':
      return 'An email address';
    default:
      return field satisfies never;
  }
}

/** "PDF, JPEG or PNG, up to 10 MB". */
export function describeFiles(document: DocumentType): string {
  const kinds = document.accept.map((type) => FILE_KIND[type]);
  const last = kinds.pop();
  const list = kinds.length === 0 ? last : `${kinds.join(', ')} or ${last}`;
  return `${list}, up to ${document.maxSizeMb} MB`;
}

const FILE_KIND: Record<DocumentType['accept'][number], string> = {
  'application/pdf': 'PDF',
  'image/jpeg': 'JPEG',
  'image/png': 'PNG',
};

function length(field: { minLength?: number; maxLength: number }): string {
  return field.minLength === undefined
    ? `up to ${field.maxLength} characters`
    : `${field.minLength} to ${field.maxLength} characters`;
}

function dateLimit(before: string, today: string, limit: string | undefined): string | undefined {
  if (limit === undefined) return undefined;
  if (limit === 'today') return today;
  const date = new Date(`${limit}T00:00:00Z`).toLocaleDateString('en-GB', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  });
  return `${before} ${date}`;
}

function sentence(start: string, ...limits: (string | undefined)[]): string {
  return [start, ...limits.filter((limit) => limit !== undefined)].join(', ');
}
