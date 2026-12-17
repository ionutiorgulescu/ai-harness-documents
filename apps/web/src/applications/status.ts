import type { ApplicationSummary } from '../api/client';

/** Each status in the applicant's words. TypeScript fails the build if the contract adds one. */
export const STATUS: Record<ApplicationSummary['status'], string> = {
  received: 'Received',
  reading: 'Reading your documents',
  read: 'Documents read: we’re checking them',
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
