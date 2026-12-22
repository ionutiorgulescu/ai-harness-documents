import type { ApplicationSummary } from '../api/client';

/** How often a page asks again while an application is on its way (ADR 0045). */
export const POLL_MS = 3000;

/**
 * How long after sending a page keeps asking. Reading and checking take a minute or two; one still
 * on its way after this is stuck, and shows its status on the next visit instead (ADR 0045).
 */
export const POLL_FOR_MS = 15 * 60 * 1000;

/** The statuses that still change on their own within a minute or two. */
const MOVING: ReadonlySet<ApplicationSummary['status']> = new Set([
  'received',
  'reading',
  'read',
  'checking',
]);

/** Whether an application is still on its way: decided and with-admin ones don't move by themselves. */
export function moving(status: ApplicationSummary['status']): boolean {
  return MOVING.has(status);
}

/** Whether to keep asking about it: on its way, and sent recently enough to still be moving. */
export function worthPolling(
  application: Pick<ApplicationSummary, 'status' | 'sentAt'>,
  now: number = Date.now(),
): boolean {
  return moving(application.status) && now - Date.parse(application.sentAt) < POLL_FOR_MS;
}
