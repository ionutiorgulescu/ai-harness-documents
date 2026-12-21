import type { ApplicationSummary } from '../api/client';

/** How often a page asks again while an application is on its way (ADR 0045). */
export const POLL_MS = 3000;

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
