import type { QueryClient } from '@tanstack/react-query';
import { redirect, type LoaderFunctionArgs, type RouteObject } from 'react-router';
import { adminApplicationQuery, reviewQueueQuery } from '../admin/queries';
import { applicationQuery, applicationsQuery } from '../applications/queries';
import { caseTypeQuery, caseTypesQuery } from '../casetypes/queries';
import type { AdminApplicationData } from '../pages/AdminApplicationPage';
import type { AdminData } from '../pages/AdminPage';
import { ApplicationPage, type ApplicationData } from '../pages/ApplicationPage';
import { ApplicationsPage, type ApplicationsData } from '../pages/ApplicationsPage';
import { CaseTypePage } from '../pages/CaseTypePage';
import { ErrorPage } from '../pages/ErrorPage';
import { HomePage } from '../pages/HomePage';
import { NotFoundPage } from '../pages/NotFoundPage';
import { StartApplicationPage } from '../pages/StartApplicationPage';
import { currentUser, HOME_OF, requireRealm } from '../session/session';
import { Layout } from './Layout';

/**
 * The app's pages. Each loader asks the API who is signed in before its page renders (ADR 0022),
 * so a page never shows to the wrong person, even for a moment. The API still checks every
 * request: these guards decide what to show, not what is allowed.
 */
export function routes(queryClient: QueryClient): RouteObject[] {
  /** Lets only applicants in, then loads what the page shows, so it never renders half-empty. */
  function applicantsOnly<T>(load: (args: LoaderFunctionArgs) => Promise<T>) {
    const guard = requireRealm(queryClient, 'applicants');
    return async (args: LoaderFunctionArgs): Promise<T | Response> => {
      const me = await guard();
      return me instanceof Response ? me : load(args);
    };
  }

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
          loader: async (): Promise<ApplicationsData | Response> => {
            const me = await requireRealm(queryClient, 'applicants')();
            if (me instanceof Response) return me;
            return { me, applications: await queryClient.query(applicationsQuery) };
          },
        },
        {
          path: 'applications/new',
          element: <StartApplicationPage />,
          loader: applicantsOnly(() => queryClient.query(caseTypesQuery)),
        },
        {
          path: 'applications/new/:caseTypeId',
          element: <CaseTypePage />,
          loader: applicantsOnly(({ params }) =>
            queryClient.query(caseTypeQuery(params.caseTypeId ?? '')),
          ),
        },
        {
          path: 'applications/:applicationId',
          element: <ApplicationPage />,
          loader: applicantsOnly(async ({ params }): Promise<ApplicationData> => {
            const application = await queryClient.query(
              applicationQuery(params.applicationId ?? ''),
            );
            const caseType =
              application === null
                ? null
                : await queryClient.query(caseTypeQuery(application.caseType.id));
            return { application, caseType };
          }),
        },
        {
          // Not guarded by redirects: the page itself offers the admin sign-in, or explains that
          // an applicant's session can't be used here.
          path: 'admin',
          // Admin pages load on first visit, so applicants never download them.
          lazy: async () => ({ Component: (await import('../pages/AdminPage')).AdminPage }),
          loader: async (): Promise<AdminData> => {
            const me = await currentUser(queryClient);
            if (me === null) return { me };
            if (me.realm === 'applicants') return { me: { ...me, realm: 'applicants' } };
            return {
              me: { ...me, realm: 'admins' },
              queue: await queryClient.query(reviewQueueQuery),
            };
          },
        },
        {
          path: 'admin/applications/:applicationId',
          lazy: async () => ({
            Component: (await import('../pages/AdminApplicationPage')).AdminApplicationPage,
          }),
          loader: async ({ params }): Promise<AdminApplicationData | Response> => {
            const me = await requireRealm(queryClient, 'admins')();
            if (me instanceof Response) return me;
            const application = await queryClient.query(
              adminApplicationQuery(params.applicationId ?? ''),
            );
            const caseType =
              application === null
                ? null
                : await queryClient.query(caseTypeQuery(application.caseType.id));
            return { application, caseType };
          },
        },
        { path: '*', element: <NotFoundPage /> },
      ],
    },
  ];
}
