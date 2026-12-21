import type { MantineColor } from '@mantine/core';
import type { ApplicationSummary } from '../api/client';

/** Each status in the applicant's words. TypeScript fails the build if the contract adds one. */
export const STATUS: Record<ApplicationSummary['status'], string> = {
  received: 'Received',
  reading: 'Reading your documents',
  read: 'Documents read',
  checking: 'Checking your application',
  accepted: 'Accepted',
  rejected: 'Not accepted',
  'with-admin': 'With a person for review',
};

/** The badge's colour: the theme's own on the way, and one per outcome so it stands out. */
export const STATUS_COLOR: Record<ApplicationSummary['status'], MantineColor> = {
  received: 'cyan',
  reading: 'cyan',
  read: 'cyan',
  checking: 'cyan',
  accepted: 'green',
  rejected: 'red',
  'with-admin': 'yellow',
};

/** "16 December 2026, 14:05", in the browser's time zone. */
export function sentAt(iso: string): string {
  return new Date(iso).toLocaleString('en-GB', {
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    hour: '2-digit',
    minute: '2-digit',
  });
}
