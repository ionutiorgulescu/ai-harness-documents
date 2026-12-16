import { QueryClient } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { CaseType, CaseTypeSummary, Me } from '../api/client';
import { browser } from '../session/session';
import { Providers } from './Providers';
import { routes } from './routes';

const APPLICANT: Me = { realm: 'applicants', name: 'Ana Test', email: 'applicant@example.test' };
const ADMIN: Me = { realm: 'admins', name: 'Alex Admin', email: 'admin@example.test' };
const SIGN_OUT_URL = 'http://127.0.0.1:8180/realms/applicants/protocol/openid-connect/logout';

const CAR_SALE: CaseType = {
  id: 'car-sale',
  version: 1,
  title: 'Sell a car',
  description: 'For the seller of a car.',
  documents: [
    {
      id: 'id-card',
      title: 'Your identity card',
      help: 'The front of the card.',
      accept: ['application/pdf', 'image/jpeg'],
      maxSizeMb: 10,
      read: [
        {
          id: 'full-name',
          label: 'Full name',
          type: 'text',
          required: true,
          maxLength: 100,
          multiline: false,
        },
        { id: 'valid-until', label: 'Valid until', type: 'date', required: true, min: 'today' },
      ],
    },
  ],
  form: [
    {
      id: 'price',
      label: 'Price',
      help: 'As in the contract.',
      type: 'number',
      required: true,
      integer: true,
      min: 1,
      unit: 'RON',
    },
    { id: 'note', label: 'Note', type: 'text', required: false, maxLength: 500, multiline: true },
  ],
};
const CASE_TYPES: CaseTypeSummary[] = [
  { id: 'car-sale', version: 1, title: 'Sell a car', description: 'For the seller of a car.' },
];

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
    if (path === '/api/case-types') return Promise.resolve(Response.json(CASE_TYPES));
    if (path === '/api/case-types/car-sale') return Promise.resolve(Response.json(CAR_SALE));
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

describe('starting an application', () => {
  it('is reached from the applicant’s area', async () => {
    const { router } = open('/applications', APPLICANT);

    await userEvent.click(await link('Start an application'));

    expect(
      await screen.findByRole('heading', { name: 'Start an application' }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/applications/new');
  });

  it('lists what an applicant can apply for, each linking to what it asks for', async () => {
    open('/applications/new', APPLICANT);

    expect(await link('Sell a car')).toHaveAttribute('href', '/applications/new/car-sale');
    expect(screen.getByText('For the seller of a car.')).toBeInTheDocument();
    expect(document.title).toBe('Start an application | Document checks');
  });

  it('shows the documents and details a case type asks for, from its definition', async () => {
    open('/applications/new/car-sale', APPLICANT);

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Sell a car' }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole('heading', { level: 3, name: 'Your identity card' }),
    ).toBeInTheDocument();
    expect(screen.getByText('PDF or JPEG, up to 10 MB')).toBeInTheDocument();
    expect(screen.getByText('We read from it: Full name, Valid until.')).toBeInTheDocument();
    expect(screen.getByText('A whole number in RON, at least 1')).toBeInTheDocument();
    expect(screen.getByText('As in the contract.')).toBeInTheDocument();
    expect(screen.getByText('Text, on several lines, up to 500 characters')).toBeInTheDocument();
    expect(screen.getAllByText('Optional')).toHaveLength(1); // the note, not the price
    expect(screen.queryByRole('button', { name: /send|submit/i })).not.toBeInTheDocument();
  });

  it('says so when there is no case type with that id', async () => {
    open('/applications/new/house-sale', APPLICANT);

    expect(await screen.findByRole('heading', { name: 'Not found' })).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'All applications you can start' }),
    ).toBeInTheDocument();
  });

  it('sends an admin to the admin area, without asking for the case types', async () => {
    const { router, fetch } = open('/applications/new/car-sale', ADMIN);

    expect(await screen.findByText(/Nothing needs your review/)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/admin');
    const asked = fetch.mock.calls.map(([request]) => new URL(request.url).pathname);
    expect(asked.filter((path) => path.startsWith('/api/case-types'))).toEqual([]);
  });

  it('sends a signed-out visitor to the home page', async () => {
    const { router } = open('/applications/new', 'signed out');

    expect(await link('Sign in')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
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
