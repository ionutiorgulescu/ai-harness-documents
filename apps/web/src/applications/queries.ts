import { queryOptions } from '@tanstack/react-query';
import { getApplication, getApplications } from '../api/client';
import { POLL_MS, worthPolling } from './polling';

/** Every applications query starts with this, so sending one refreshes them all. */
export const applicationsKey = ['applications'];

/**
 * The applicant's applications. Fetched on each visit, and every few seconds while one sent in the
 * last few minutes is on its way (ADR 0045).
 */
export const applicationsQuery = queryOptions({
  queryKey: applicationsKey,
  queryFn: getApplications,
  staleTime: 0,
  refetchInterval: (query) =>
    query.state.data?.some((application) => worthPolling(application)) === true ? POLL_MS : false,
});

/**
 * One application, asked for again every few seconds until it is decided or with a person, for at
 * most a few minutes after sending.
 */
export function applicationQuery(id: string) {
  return queryOptions({
    queryKey: [...applicationsKey, id],
    queryFn: () => getApplication(id),
    staleTime: 0,
    refetchInterval: (query) => {
      const application = query.state.data;
      return application !== null && application !== undefined && worthPolling(application)
        ? POLL_MS
        : false;
    },
  });
}
