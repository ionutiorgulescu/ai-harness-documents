import { queryOptions } from '@tanstack/react-query';
import { getAdminApplication, getReviewQueue } from '../api/client';

/** Every admin query starts with this, so a decision refreshes them all. */
export const adminKey = ['admin'];

/** What waits for a person. Fetched on each visit: another admin may have decided since. */
export const reviewQueueQuery = queryOptions({
  queryKey: [...adminKey, 'queue'],
  queryFn: getReviewQueue,
  staleTime: 0,
});

export function adminApplicationQuery(id: string) {
  return queryOptions({
    queryKey: [...adminKey, 'applications', id],
    queryFn: () => getAdminApplication(id),
    staleTime: 0,
  });
}
