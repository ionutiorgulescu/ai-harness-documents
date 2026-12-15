import { QueryClient } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Me } from '../api/client';
import { browser } from '../session/session';
import { Providers } from './Providers';
import { routes } from './routes';

const APPLICANT: Me = { realm: 'applicants', name: 'Ana Test', email: 'applicant@example.test' };
const ADMIN: Me = { realm: 'admins', name: 'Alex Admin', email: 'admin@example.test' };
const SIGN_OUT_URL = 'http://127.0.0.1:8180/realms/applicants/protocol/openid-connect/logout';

type Visitor = Me | 'signed out' | 'api down';

/** Stubs the API as a given visitor sees it; returns the requests the app made. */
function stubApi(visitor: Visitor) {
  const fetch = vi.fn((request: Request) => {
    const path = new URL(request.url).pathname;
    if (path === '/api/me') {
      if (visitor === 'api down') return Promise.resolve(new Response(null, { status: 502 }));
      if (visitor === 'signed out') return Promise.resolve(Response.json({}, { status: 401 }));
      return Promise.resolve(Response.json(visitor));
    }
    if (path === '/api/logout' && request.method === 'POST') {
      return Promise.resolve(Response.json({ signOutUrl: SIGN_OUT_URL }));
    }
    if (path === '/api/actuator/health') return Promise.resolve(Response.json({ status: 'UP' }));
    return Promise.resolve(new Response(null, { status: 404 }));
  });
  vi.stubGlobal('fetch', fetch);
  return fetch;
}

function open(path: string, visitor: Visitor) {
  const fetch = stubApi(visitor);
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const router = createMemoryRouter(routes(queryClient), { initialEntries: [path] });
  render(
    <Providers queryClient={queryClient}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return { router, fetch };
}

function link(name: string) {
  return screen.findByRole('link', { name });
}

afterEach(() => {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  vi.restoreAllMocks();
});

describe('the home page', () => {
  it('offers applicants sign-in and registration, and no admin sign-in', async () => {
    open('/', 'signed out');

    expect(await link('Sign in')).toHaveAttribute('href', '/api/oauth2/authorization/applicants');
    expect(await link('Register')).toHaveAttribute(
      'href',
      '/api/oauth2/authorization/applicants?register',
    );
    expect(screen.queryByRole('link', { name: /admin/i })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Sign out' })).not.toBeInTheDocument();
  });

  it('says so when a sign-in didn’t finish', async () => {
    open('/?signInFailed', 'signed out');

    expect(await screen.findByText('Sign-in didn’t finish')).toBeInTheDocument();
  });

  it.each([
    [APPLICANT, '/applications'],
    [ADMIN, '/admin'],
  ])('sends a signed-in %o to their area', async (me, area) => {
    const { router } = open('/', me);

    expect(await screen.findByText(new RegExp(`Hello, ${me.name}`))).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(area);
  });
});

describe('the applicant area', () => {
  it('shows an applicant their applications, with their name in the header', async () => {
    open('/applications', APPLICANT);

    expect(await screen.findByRole('heading', { name: 'Your applications' })).toBeInTheDocument();
    expect(screen.getByText('Ana Test', { selector: 'header *' })).toBeInTheDocument();
  });

  it('sends a signed-out visitor to the home page', async () => {
    const { router } = open('/applications', 'signed out');

    expect(await link('Sign in')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
  });

  it('sends an admin to the admin area', async () => {
    const { router } = open('/applications', ADMIN);

    expect(await screen.findByText(/Nothing needs your review/)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/admin');
    expect(screen.queryByText('Your applications')).not.toBeInTheDocument();
  });
});

describe('the admin area', () => {
  it('offers a signed-out visitor the admin sign-in, without registration', async () => {
    open('/admin', 'signed out');

    expect(await link('Sign in as admin')).toHaveAttribute(
      'href',
      '/api/oauth2/authorization/admins',
    );
    expect(screen.queryByRole('link', { name: 'Register' })).not.toBeInTheDocument();
  });

  it('tells an applicant it is for admins, and offers sign-out', async () => {
    open('/admin', APPLICANT);

    expect(await screen.findByText(/This area is for admins/)).toBeInTheDocument();
    expect(screen.queryByText(/Nothing needs your review/)).not.toBeInTheDocument();
    expect(screen.getAllByRole('button', { name: 'Sign out' })).toHaveLength(2); // page and header
  });

  it('shows an admin their area', async () => {
    open('/admin', ADMIN);

    expect(await screen.findByText(/Hello, Alex Admin/)).toBeInTheDocument();
  });
});

describe('signing out', () => {
  it('sends the CSRF token, then opens Keycloak’s sign-out page', async () => {
    document.cookie = 'XSRF-TOKEN=token-from-the-api';
    const opened = vi.spyOn(browser, 'open').mockImplementation(() => undefined);
    const { fetch } = open('/applications', APPLICANT);

    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }));

    await vi.waitFor(() => {
      expect(opened).toHaveBeenCalledWith(SIGN_OUT_URL);
    });
    const logout = fetch.mock.calls
      .map(([request]) => request)
      .find((request) => new URL(request.url).pathname === '/api/logout');
    expect(logout?.method).toBe('POST');
    expect(logout?.headers.get('X-XSRF-TOKEN')).toBe('token-from-the-api');
  });
});

describe('when something is wrong', () => {
  it('shows an error, not a signed-out page, when the API can’t say who is signed in', async () => {
    open('/applications', 'api down');

    expect(
      await screen.findByRole('heading', { name: 'Something went wrong' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Sign in' })).not.toBeInTheDocument();
  });

  it('shows “not found” for an unknown address', async () => {
    open('/nowhere', 'signed out');

    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
  });
});
