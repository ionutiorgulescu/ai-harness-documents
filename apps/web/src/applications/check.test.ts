import { describe, expect, it } from 'vitest';
import type { CaseType } from '../api/client';
import { checkApplication, todayIn, toValues } from './check';

/** Like car-sale, with one field of each type that has rules. */
const CASE_TYPE: CaseType = {
  id: 'car-sale',
  version: 1,
  title: 'Sell a car',
  documents: [
    { id: 'contract', title: 'Contract', accept: ['application/pdf'], maxSizeMb: 1, read: [] },
    { id: 'photo', title: 'Photo', accept: ['image/jpeg', 'image/png'], maxSizeMb: 1, read: [] },
  ],
  form: [
    {
      id: 'vin',
      label: 'VIN',
      help: '17 letters and digits.',
      type: 'text',
      required: true,
      maxLength: 17,
      multiline: false,
      pattern: '^[A-HJ-NPR-Z0-9]{17}$',
    },
    {
      id: 'sold-on',
      label: 'Date of sale',
      type: 'date',
      required: true,
      max: 'today',
      min: '2020-01-01',
    },
    {
      id: 'price',
      label: 'Price',
      type: 'number',
      required: true,
      integer: true,
      min: 1,
      max: 100000,
    },
    {
      id: 'colour',
      label: 'Colour',
      type: 'choice',
      required: false,
      options: [{ value: 'red', label: 'Red' }],
    },
    { id: 'first-owner', label: 'First owner', type: 'yes-no', required: false },
    { id: 'email', label: 'Email', type: 'email', required: false },
  ],
};
const TODAY = '2026-12-16';
const PDF = new File(['%PDF-1.7'], 'c.pdf', { type: 'application/pdf' });
const PNG = new File(['png'], 'p.png', { type: 'image/png' });
const VALID = { vin: 'WVWZZZ1KZAW000001', 'sold-on': '2026-12-01', price: '25000' };

function problems(answers: Record<string, string>, files = { contract: PDF, photo: PNG }) {
  return Object.fromEntries(
    checkApplication(CASE_TYPE, { ...VALID, ...answers }, files, TODAY).map((p) => [
      p.at,
      p.message,
    ]),
  );
}

describe('checking an application in the browser, as the API does', () => {
  it('finds nothing wrong with a good one', () => {
    expect(problems({})).toEqual({});
  });

  it('asks for required values, and counts blank text as not given', () => {
    expect(problems({ vin: '   ', price: '' })).toEqual({
      'values.vin': 'Fill this in.',
      'values.price': 'Fill this in.',
    });
  });

  it('checks text against its length, one line and pattern, with the field’s help', () => {
    expect(problems({ vin: 'WVWZZZ1KZAW00000O' })['values.vin']).toBe(
      "Isn't in the expected form. 17 letters and digits.",
    );
    expect(problems({ vin: 'A'.repeat(18) })['values.vin']).toBe('Must be at most 17 characters.');
    expect(problems({ vin: 'WVWZZZ1K\nAW00001' })['values.vin']).toBe('Must be on one line.');
  });

  it('checks dates: a real day, and the limits, with "today" as the applicants’ day', () => {
    expect(problems({ 'sold-on': '2026-02-30' })['values.sold-on']).toBe(
      'Must be a date, as YYYY-MM-DD.',
    );
    expect(problems({ 'sold-on': '2026-12-17' })['values.sold-on']).toBe("Can't be in the future.");
    expect(problems({ 'sold-on': '2019-12-31' })['values.sold-on']).toBe(
      "Can't be before 1 January 2020.",
    );
    expect(problems({ 'sold-on': TODAY })).toEqual({});
  });

  it('checks numbers: a number, whole, within its limits', () => {
    expect(problems({ price: 'lots' })['values.price']).toBe('Must be a number.');
    expect(problems({ price: '10.5' })['values.price']).toBe('Must be a whole number.');
    expect(problems({ price: '0' })['values.price']).toBe('Must be at least 1.');
    expect(problems({ price: '100001' })['values.price']).toBe('Must be at most 100000.');
  });

  it('checks choices, yes-no and email addresses', () => {
    expect(problems({ colour: 'blue', 'first-owner': 'maybe', email: 'not an address' })).toEqual({
      'values.colour': 'Pick one of the options.',
      'values.first-owner': 'Must be yes or no.',
      'values.email': 'Must be an email address.',
    });
  });

  it('checks each document: there, not empty, not too large, of an accepted type', () => {
    const big = new File([new Uint8Array(1024 * 1024 + 1)], 'big.pdf', { type: 'application/pdf' });
    const empty = new File([], 'e.png', { type: 'image/png' });
    expect(problems({}, { contract: big, photo: empty })).toEqual({
      'documents.contract': 'Must be at most 1 MB.',
      'documents.photo': 'The file is empty.',
    });
    expect(problems({}, { contract: PNG, photo: PDF })).toEqual({
      'documents.contract': 'Must be a PDF.',
      'documents.photo': 'Must be a JPEG or PNG.',
    });
    expect(problems({}, {} as never)['documents.contract']).toBe('Attach this document.');
  });
});

describe('the values sent', () => {
  it('are numbers, booleans and text, without the empty ones', () => {
    expect(
      toValues(CASE_TYPE, {
        ...VALID,
        price: ' 25000 ',
        'first-owner': 'no',
        colour: '',
        email: ' a@b.ro ',
      }),
    ).toEqual({
      vin: VALID.vin,
      'sold-on': '2026-12-01',
      price: 25000,
      'first-owner': false,
      email: 'a@b.ro',
    });
  });
});

describe('today', () => {
  it('is the date in the given time zone, not UTC’s', () => {
    // 23:30 UTC on 15 December is already 16 December in Bucharest (UTC+2).
    expect(todayIn('Europe/Bucharest', new Date('2026-12-15T23:30:00Z'))).toBe('2026-12-16');
  });
});
