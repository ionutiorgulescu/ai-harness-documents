import type { QueryClient } from '@tanstack/react-query';
import { redirect, type RouteObject } from 'react-router';
import { AdminPage } from '../pages/AdminPage';
import { ApplicationsPage } from '../pages/ApplicationsPage';
import { ErrorPage } from '../pages/ErrorPage';
import { HomePage } from '../pages/HomePage';
import { NotFoundPage } from '../pages/NotFoundPage';
import { currentUser, HOME_OF, requireRealm } from '../session/session';
import { Layout } from './Layout';

/**
 * The app's pages. Each loader asks the API who is signed in before its page renders (ADR 0022),
 * so a page never shows to the wrong person, even for a moment. The API still checks every
 * request: these guards decide what to show, not what is allowed.
 */
export function routes(queryClient: QueryClient): RouteObject[] {
  return [
    {
      element: <Layout />,
      errorElement: <ErrorPage />,
      loader: () => currentUser(queryClient),
      children: [
        {
          index: true,
          element: <HomePage />,
          // Signed-in people have nothing to do on the public page: send them to their area.
          loader: async () => {
            const me = await currentUser(queryClient);
            return me === null ? null : redirect(HOME_OF[me.realm]);
          },
        },
        {
          path: 'applications',
          element: <ApplicationsPage />,
          loader: requireRealm(queryClient, 'applicants'),
        },
        {
          // Not guarded by redirects: the page itself offers the admin sign-in, or explains that
          // an applicant's session can't be used here.
          path: 'admin',
          element: <AdminPage />,
          loader: () => currentUser(queryClient),
        },
        { path: '*', element: <NotFoundPage /> },
      ],
    },
  ];
}
