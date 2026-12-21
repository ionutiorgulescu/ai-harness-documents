import type { MantineColor } from '@mantine/core';
import type { RuleOutcome } from '../api/client';

/** Each rule result in the admin's words. TypeScript fails the build if the contract adds one. */
export const RESULT: Record<RuleOutcome['result'], string> = {
  passed: 'Passed',
  failed: 'Failed',
  unsure: 'Unsure',
  'not-run': 'Couldn’t check',
};

export const RESULT_COLOR: Record<RuleOutcome['result'], MantineColor> = {
  passed: 'green',
  failed: 'red',
  unsure: 'yellow',
  'not-run': 'yellow',
};

export const ANSWER: Record<NonNullable<RuleOutcome['answer']>, string> = {
  yes: 'Yes',
  no: 'No',
  unsure: 'Unsure',
  'not-asked': 'Not asked',
};

/** A value as read or typed: dates and numbers as they are, booleans as words. */
export function shown(value: string | number | boolean | undefined): string {
  if (value === undefined) return '—';
  if (typeof value === 'boolean') return value ? 'Yes' : 'No';
  return String(value);
}
