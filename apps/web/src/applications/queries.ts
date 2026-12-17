import { queryOptions } from '@tanstack/react-query';
import { getApplication, getApplications } from '../api/client';

/** Every applications query starts with this, so sending one refreshes them all. */
export const applicationsKey = ['applications'];

/** The applicant's applications. Fetched on each visit: a status may have changed since. */
export const applicationsQuery = queryOptions({
  queryKey: applicationsKey,
  queryFn: getApplications,
  staleTime: 0,
});

export function applicationQuery(id: string) {
  return queryOptions({
    queryKey: [...applicationsKey, id],
    queryFn: () => getApplication(id),
    staleTime: 0,
  });
}
