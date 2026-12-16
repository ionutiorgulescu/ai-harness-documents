import { queryOptions } from '@tanstack/react-query';
import { getCaseType, getCaseTypes } from '../api/client';

/**
 * Case types change only when the API restarts with a new version file, so a minute's cache is
 * plenty: moving between the list and a case type doesn't ask the API again.
 */
const FRESH_FOR = 60_000;

export const caseTypesQuery = queryOptions({
  queryKey: ['case-types'],
  queryFn: getCaseTypes,
  staleTime: FRESH_FOR,
});

export function caseTypeQuery(id: string) {
  return queryOptions({
    queryKey: ['case-types', id],
    queryFn: () => getCaseType(id),
    staleTime: FRESH_FOR,
  });
}
