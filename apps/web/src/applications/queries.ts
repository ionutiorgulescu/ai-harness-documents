import { queryOptions } from '@tanstack/react-query';
import { getApplication, getApplications } from '../api/client';
import { moving, POLL_MS } from './polling';

/** Every applications query starts with this, so sending one refreshes them all. */
export const applicationsKey = ['applications'];

/**
 * The applicant's applications. Fetched on each visit, and every few seconds while any of them is
 * on its way (ADR 0045).
 */
export const applicationsQuery = queryOptions({
  queryKey: applicationsKey,
  queryFn: getApplications,
  staleTime: 0,
  refetchInterval: (query) =>
    query.state.data?.some((application) => moving(application.status)) === true ? POLL_MS : false,
});

/** One application, asked for again every few seconds until it is decided or with a person. */
export function applicationQuery(id: string) {
  return queryOptions({
    queryKey: [...applicationsKey, id],
    queryFn: () => getApplication(id),
    staleTime: 0,
    refetchInterval: (query) => {
      const status = query.state.data?.status;
      return status !== undefined && moving(status) ? POLL_MS : false;
    },
  });
}
