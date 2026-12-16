import { describe, expect, it } from 'vitest';
import type { DocumentType, Field } from '../api/client';
import { describeField, describeFiles } from './describe';

const BASE = { id: 'f', label: 'F', required: true };

describe('describeField', () => {
  it.each<[Field, string]>([
    [{ ...BASE, type: 'text', maxLength: 100, multiline: false }, 'Text, up to 100 characters'],
    [
      { ...BASE, type: 'text', minLength: 2, maxLength: 9, multiline: true },
      'Text, on several lines, 2 to 9 characters',
    ],
    [{ ...BASE, type: 'date' }, 'A date'],
    [{ ...BASE, type: 'date', min: 'today' }, 'A date, not in the past'],
    [{ ...BASE, type: 'date', max: 'today' }, 'A date, not in the future'],
    [
      { ...BASE, type: 'date', min: '2020-01-01', max: '2030-12-31' },
      'A date, on or after 1 January 2020, on or before 31 December 2030',
    ],
    [{ ...BASE, type: 'number', integer: false }, 'A number'],
    [
      { ...BASE, type: 'number', integer: true, min: 1, max: 5, unit: 'RON' },
      'A whole number in RON, at least 1, at most 5',
    ],
    [
      {
        ...BASE,
        type: 'choice',
        options: [
          { value: 'a', label: 'Petrol' },
          { value: 'b', label: 'Diesel' },
        ],
      },
      'One of: Petrol, Diesel',
    ],
    [{ ...BASE, type: 'yes-no' }, 'Yes or no'],
    [{ ...BASE, type: 'email' }, 'An email address'],
  ])('describes %o as “%s”', (field, words) => {
    expect(describeField(field)).toBe(words);
  });
});

describe('describeFiles', () => {
  const document = (accept: DocumentType['accept']): DocumentType => ({
    id: 'd',
    title: 'D',
    accept,
    maxSizeMb: 10,
    read: [],
  });

  it.each<[DocumentType['accept'], string]>([
    [['application/pdf'], 'PDF, up to 10 MB'],
    [['application/pdf', 'image/png'], 'PDF or PNG, up to 10 MB'],
    [['application/pdf', 'image/jpeg', 'image/png'], 'PDF, JPEG or PNG, up to 10 MB'],
  ])('describes %o', (accept, words) => {
    expect(describeFiles(document(accept))).toBe(words);
  });
});
