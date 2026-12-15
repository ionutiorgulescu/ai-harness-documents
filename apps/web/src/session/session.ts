import { queryOptions, type QueryClient } from '@tanstack/react-query';
import { redirect } from 'react-router';
import { getMe, type Me, type Realm } from '../api/client';

/**
 * Who is signed in, cached by TanStack Query. Fresh for 10 seconds: page changes within that time
 * reuse the answer, later ones ask the API again, so an expired session is noticed on the next
 * page change.
 */
export const meQuery = queryOptions({
  queryKey: ['me'],
  queryFn: getMe,
  staleTime: 10_000,
  retry: false,
});

export function currentUser(queryClient: QueryClient): Promise<Me | null> {
  return queryClient.query(meQuery);
}

/** The page each realm belongs on; the API sends people there after they sign in. */
export const HOME_OF: Record<Realm, string> = { applicants: '/applications', admins: '/admin' };

/**
 * A route loader that lets only one realm in, like a NestJS guard on a controller: signed-out
 * visitors go to the public home page, the other realm to its own area.
 */
export function requireRealm(queryClient: QueryClient, realm: Realm) {
  return async (): Promise<Me | Response> => {
    const me = await currentUser(queryClient);
    if (me === null) return redirect('/');
    if (me.realm !== realm) return redirect(HOME_OF[me.realm]);
    return me;
  };
}

/** Full-page navigation, behind an object so tests can watch it (jsdom can't leave the page). */
export const browser = {
  open(url: string) {
    window.location.assign(url);
  },
};
