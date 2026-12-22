import { QueryClient } from '@tanstack/react-query';
import { fireEvent, render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  sendApplication,
  type AdminApplication,
  type AdminApplicationSummary,
  type Application,
  type CaseType,
  type CaseTypeSummary,
  type Me,
  type SendResult,
} from '../api/client';
import type * as Client from '../api/client';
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

const SENT: Application = {
  id: '6f1c0c3e-8a0e-4c1b-9d5e-2f7a3b4c5d6e',
  caseType: { id: 'car-sale', version: 1, title: 'Sell a car' },
  status: 'received',
  sentAt: '2026-12-16T12:00:00Z',
  values: { price: 25000, note: 'Second owner.' },
  documents: [
    { id: 'id-card', title: 'Your identity card', contentType: 'image/jpeg', sizeBytes: 2048 },
  ],
  timeline: [{ step: 'sent', at: '2026-12-16T12:00:00Z' }],
};

const REJECTED: Application = {
  ...SENT,
  id: '7a2d1d4f-9b1f-4d2c-8e6f-3a8b4c5d6e7f',
  status: 'rejected',
  timeline: [
    { step: 'sent', at: '2026-12-16T12:00:00Z' },
    { step: 'read', at: '2026-12-16T12:00:40Z' },
    { step: 'rejected', at: '2026-12-16T12:01:10Z' },
  ],
  reasons: ['The price you typed is not the one in the contract.'],
};
const WITH_ADMIN: Application = {
  ...SENT,
  id: '8b3e2e5a-ac2a-4e3d-9f7a-4b9c5d6e7f8a',
  status: 'with-admin',
  timeline: [
    { step: 'sent', at: '2026-12-16T12:00:00Z' },
    { step: 'read', at: '2026-12-16T12:00:40Z' },
    { step: 'with-admin', at: '2026-12-16T12:01:10Z' },
  ],
};

const QUEUE: AdminApplicationSummary[] = [
  {
    id: WITH_ADMIN.id,
    caseType: { id: 'car-sale', version: 1, title: 'Sell a car' },
    status: 'with-admin',
    sentAt: '2026-12-16T12:00:00Z',
    decidedAt: '2026-12-16T12:01:00Z',
    sentToAdminBecause: ['Unsure: The contract is signed by both the seller and the buyer.'],
  },
];

const REVIEW: AdminApplication = {
  id: WITH_ADMIN.id,
  caseType: { id: 'car-sale', version: 1, title: 'Sell a car' },
  status: 'with-admin',
  sentAt: '2026-12-16T12:00:00Z',
  applicantEmail: 'applicant@example.test',
  values: { price: 25000, note: 'Second owner.' },
  documents: [
    {
      id: 'id-card',
      title: 'Your identity card',
      contentType: 'image/jpeg',
      sizeBytes: 2048,
      reading: {
        provider: 'ollama',
        model: 'a-small-model',
        fields: [
          { id: 'full-name', status: 'read', value: 'Ana Test', evidence: 'ANA TEST', page: 1 },
          { id: 'valid-until', status: 'not-read', reason: 'unreadable' },
        ],
      },
    },
  ],
  decision: {
    outcome: 'with-admin',
    decidedAt: '2026-12-16T12:01:00Z',
    escalations: ['any-unsure'],
  },
  rules: [
    {
      id: 'price-matches',
      kind: 'fixed',
      result: 'passed',
      ifFails: 'reject',
      reason: 'The price you typed is not the one in the contract.',
      sentToAdmin: false,
      check: 'same-number',
      fields: ['form.price', 'id-card.full-name'],
      values: [25000, 25000],
      missing: [],
    },
    {
      id: 'signed-by-both',
      kind: 'model',
      result: 'unsure',
      ifFails: 'reject',
      reason: 'The contract is signed by both the seller and the buyer.',
      sentToAdmin: true,
      document: 'id-card',
      question: 'Is the contract signed by both the seller and the buyer?',
      answer: 'unsure',
      unsureReason: 'The second signature is faint.',
    },
  ],
};

/** The admin's view of REVIEW: decided once a review is posted. */
let reviewed: AdminApplication = REVIEW;
/** What `POST …/review` answers with; a test may change it. */
let reviewStatus = 201;
/** The bodies the app posted to `…/review`, and the CSRF token each carried. */
let reviews: { body: unknown; token: string | null }[] = [];

// jsdom 31's Blob can't go into a Request under Vitest 5.1 (Vitest can't read its bytes), so the
// page tests replace sending; api/client.test.ts checks what goes over the wire, outside jsdom.
vi.mock('../api/client', async (importOriginal) => ({
  ...(await importOriginal<typeof Client>()),
  sendApplication: vi.fn(),
}));
const send = vi.mocked(sendApplication);

/** Sending answers with this; a test may change it. */
function answer(result: SendResult | Error) {
  send.mockImplementation(() => {
    if (result instanceof Error) return Promise.reject(result);
    if (result.kind === 'sent') saved = [result.application];
    return Promise.resolve(result);
  });
}

/** The applications `GET /applications` lists. */
let saved: Application[] = [];
/** What `GET /applications/{SENT.id}` answers now: a test moves it along. */
let sentNow: Application = SENT;

/** SENT once it has been read and accepted. */
const SENT_ACCEPTED: Application = {
  ...SENT,
  status: 'accepted',
  timeline: [
    { step: 'sent', at: '2026-12-16T12:00:00Z' },
    { step: 'read', at: '2026-12-16T12:00:40Z' },
    { step: 'accepted', at: '2026-12-16T12:01:10Z' },
  ],
};

/** SENT as if sent a moment ago, so the pages still ask about it. */
const justSent = (): Application => ({ ...SENT, sentAt: new Date().toISOString() });

/** Long enough for one poll (3 seconds) to happen. */
const AFTER_A_POLL = { timeout: 4500 };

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
    if (path === '/api/admin/applications') return Promise.resolve(Response.json(QUEUE));
    if (path === `/api/admin/applications/${REVIEW.id}`) {
      return Promise.resolve(Response.json(reviewed));
    }
    if (path === `/api/admin/applications/${REVIEW.id}/review` && request.method === 'POST') {
      return request.json().then((body: { decision: 'approve' | 'reject'; reason?: string }) => {
        reviews.push({ body, token: request.headers.get('X-XSRF-TOKEN') });
        if (reviewStatus !== 201)
          return Response.json({ title: 'Conflict' }, { status: reviewStatus });
        const review = { ...body, decidedAt: '2026-12-17T09:00:00Z' };
        const status = body.decision === 'approve' ? 'accepted' : 'rejected';
        reviewed = { ...REVIEW, status, review };
        return Response.json(review, { status: 201 });
      });
    }
    if (path === '/api/applications') return Promise.resolve(Response.json(saved));
    if (path === `/api/applications/${SENT.id}`) return Promise.resolve(Response.json(sentNow));
    for (const application of [REJECTED, WITH_ADMIN]) {
      if (path === `/api/applications/${application.id}`) {
        return Promise.resolve(Response.json(application));
      }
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
  saved = [];
  sentNow = SENT;
  reviewed = REVIEW;
  reviewStatus = 201;
  reviews = [];
});

beforeEach(() => {
  send.mockReset();
  answer({ kind: 'sent', application: SENT });
});

/** Chooses a file for a document: Mantine's file input keeps the real one hidden. */
function choose(file: File) {
  const input = document.querySelector<HTMLInputElement>('input[type="file"]');
  if (input === null) throw new Error('no file input');
  fireEvent.change(input, { target: { files: [file] } });
}

const ID_CARD = new File(['\xFF\xD8\xFF\xE0 a photo'], 'id.jpg', { type: 'image/jpeg' });

/** Fills in the car-sale form well enough to send. */
async function fillIn() {
  const price = await screen.findByLabelText(/^Price/); // the form is drawn
  choose(ID_CARD);
  await userEvent.type(price, '25000');
}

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

  it('updates a status by itself while an application is on its way', async () => {
    saved = [justSent()];
    open('/applications', APPLICANT);
    expect(await screen.findByText('Received')).toBeInTheDocument();

    saved = [SENT_ACCEPTED];

    expect(await screen.findByText('Accepted', {}, AFTER_A_POLL)).toBeInTheDocument();
  }, 15_000);

  it('sends a signed-out visitor to the home page', async () => {
    const { router } = open('/applications', 'signed out');

    expect(await link('Sign in')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
  });

  it('sends an admin to the admin area', async () => {
    const { router } = open('/applications', ADMIN);

    expect(await screen.findByRole('heading', { name: 'Waiting for you' })).toBeInTheDocument();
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
      screen.getByText(/PDF or JPEG, up to 10 MB\. We read from it: Full name, Valid until\./),
    ).toBeInTheDocument();
    expect(screen.getByText('Your identity card')).toBeInTheDocument();
    expect(screen.getByLabelText(/^Price/)).toHaveAccessibleDescription(
      'As in the contract. · A whole number in RON, at least 1',
    );
    expect(screen.getByLabelText(/^Note/)).toHaveAccessibleDescription(
      'Text, on several lines, up to 500 characters',
    );
    expect(screen.getByRole('button', { name: 'Send application' })).toBeInTheDocument();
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

    expect(await screen.findByRole('heading', { name: 'Waiting for you' })).toBeInTheDocument();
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

describe('sending an application', () => {
  it('lists every problem before sending, and sends nothing', async () => {
    open('/applications/new/car-sale', APPLICANT);
    await userEvent.type(await screen.findByLabelText(/^Price/), '0.5');

    await userEvent.click(screen.getByRole('button', { name: 'Send application' }));

    expect(await screen.findByText('There are 2 problems')).toBeInTheDocument();
    expect(screen.getByText('Your identity card: Attach this document.')).toBeInTheDocument();
    expect(screen.getByLabelText(/^Price/)).toHaveAccessibleDescription(/Must be a whole number\./);
    expect(screen.getByLabelText(/^Price/)).toHaveAttribute('aria-invalid', 'true');
    expect(send).not.toHaveBeenCalled();
  });

  it('sends the values and files with its key, then lists the application', async () => {
    const { router } = open('/applications/new/car-sale', APPLICANT);
    await fillIn();

    await userEvent.click(screen.getByRole('button', { name: 'Send application' }));

    expect(await screen.findByText('Application sent')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/applications');
    expect(screen.getByRole('link', { name: 'Sell a car' })).toHaveAttribute(
      'href',
      `/applications/${SENT.id}`,
    );
    expect(send).toHaveBeenCalledWith(
      { caseTypeId: 'car-sale', version: 1, values: { price: 25000 } },
      { 'id-card': ID_CARD },
      expect.stringMatching(/^[0-9a-f-]{36}$/),
    );
  });

  it('shows the API’s problems next to their fields', async () => {
    answer({
      kind: 'invalid',
      problems: [{ at: 'documents.id-card', message: 'Must be a PDF or JPEG.' }],
    });
    open('/applications/new/car-sale', APPLICANT);
    await fillIn();

    await userEvent.click(screen.getByRole('button', { name: 'Send application' }));

    expect(await screen.findByText('There is 1 problem')).toBeInTheDocument();
    expect(screen.getByText('Your identity card: Must be a PDF or JPEG.')).toBeInTheDocument();
  });

  it('sends again with the same key after a failure, so it can’t make two', async () => {
    answer(new TypeError('Failed to fetch'));
    open('/applications/new/car-sale', APPLICANT);
    await fillIn();
    await userEvent.click(screen.getByRole('button', { name: 'Send application' }));
    expect(await screen.findByText(/We couldn’t send it/)).toBeInTheDocument();

    answer({ kind: 'sent', application: SENT });
    await userEvent.click(screen.getByRole('button', { name: 'Send application' }));

    expect(await screen.findByText('Application sent')).toBeInTheDocument();
    const keys = send.mock.calls.map(([, , key]) => key);
    expect(keys).toHaveLength(2);
    expect(keys[1]).toBe(keys[0]);
  });

  it('asks for a reload when the form has changed since it was opened', async () => {
    answer({ kind: 'outdated' });
    open('/applications/new/car-sale', APPLICANT);
    await fillIn();

    await userEvent.click(screen.getByRole('button', { name: 'Send application' }));

    expect(
      await screen.findByText(/This form has changed since you opened it/),
    ).toBeInTheDocument();
  });
});

describe('an application', () => {
  it('shows what was sent, with the case type’s labels', async () => {
    open(`/applications/${SENT.id}`, APPLICANT);

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Sell a car' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Received')).toBeInTheDocument();
    expect(screen.getByRole('rowheader', { name: 'Price' })).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: '25000' })).toBeInTheDocument();
    expect(screen.getByText('(JPEG, 2 KB, opens in a new tab)')).toBeInTheDocument();
  });

  it('links each document to the applicant’s own copy, opened in a new tab', async () => {
    open(`/applications/${SENT.id}`, APPLICANT);

    const file = await link('Your identity card');
    expect(file).toHaveAttribute('href', `/api/applications/${SENT.id}/documents/id-card`);
    expect(file).toHaveAttribute('target', '_blank');
  });

  it('shows each step it has reached, with when, in order', async () => {
    open(`/applications/${REJECTED.id}`, APPLICANT);

    const timeline = within(
      await screen.findByRole('region', { name: 'What has happened' }),
    ).getAllByRole('listitem');
    expect(timeline.map((step) => step.textContent)).toEqual([
      expect.stringMatching(/^Sent 16 December 2026/),
      expect.stringMatching(/^Documents read 16 December 2026/),
      expect.stringMatching(/^Not accepted 16 December 2026/),
    ]);
    expect(timeline[0]?.querySelector('time')).toHaveAttribute('datetime', '2026-12-16T12:00:00Z');
  });

  it('moves by itself while on its way, then stops asking', async () => {
    sentNow = justSent();
    const { fetch } = open(`/applications/${SENT.id}`, APPLICANT);
    expect(await screen.findByText('This page updates itself', { exact: false })).toBeVisible();
    expect(within(screen.getByRole('status')).getByText('Received')).toBeInTheDocument();

    sentNow = SENT_ACCEPTED;

    expect(
      await within(screen.getByRole('status')).findByText('Accepted', {}, AFTER_A_POLL),
    ).toBeInTheDocument();
    expect(screen.getByText('Documents read')).toBeInTheDocument();
    expect(screen.queryByText('This page updates itself', { exact: false })).toBeNull();
    const asked = () =>
      fetch.mock.calls.filter(([request]) => request.url.endsWith(SENT.id)).length;
    const askedOnceDecided = asked();
    await new Promise((resolve) => setTimeout(resolve, 3500));
    expect(asked()).toBe(askedOnceDecided);
  }, 15_000);

  it('stops asking about one still on its way 15 minutes after sending', async () => {
    const { fetch } = open(`/applications/${SENT.id}`, APPLICANT); // sent days ago
    expect(await screen.findByText('Received')).toBeInTheDocument();
    expect(screen.queryByText('This page updates itself', { exact: false })).toBeNull();

    await new Promise((resolve) => setTimeout(resolve, 3500));

    expect(fetch.mock.calls.filter(([request]) => request.url.endsWith(SENT.id))).toHaveLength(1);
  }, 15_000);

  it('says why when it wasn’t accepted', async () => {
    open(`/applications/${REJECTED.id}`, APPLICANT);

    expect(
      await screen.findByRole('heading', { level: 2, name: 'Why it wasn’t accepted' }),
    ).toBeInTheDocument();
    expect(within(screen.getByRole('status')).getByText('Not accepted')).toBeInTheDocument();
    expect(
      screen.getByText('The price you typed is not the one in the contract.'),
    ).toBeInTheDocument();
  });

  it('says a person will decide when the checks couldn’t', async () => {
    open(`/applications/${WITH_ADMIN.id}`, APPLICANT);

    expect(await screen.findByText('With a person for review')).toBeInTheDocument();
    expect(screen.getByText(/a person will look at your application/)).toBeInTheDocument();
    expect(screen.queryByText('This page updates itself', { exact: false })).toBeNull();
    expect(
      screen.queryByRole('heading', { name: 'Why it wasn’t accepted' }),
    ).not.toBeInTheDocument();
  });

  it('says so when the applicant has none with that id', async () => {
    open('/applications/00000000-0000-4000-8000-000000000000', APPLICANT);

    expect(await screen.findByRole('heading', { name: 'Not found' })).toBeInTheDocument();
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

  it('shows an admin what waits for them, each with why', async () => {
    open('/admin', ADMIN);

    expect(await link('Sell a car')).toHaveAttribute('href', `/admin/applications/${REVIEW.id}`);
    expect(
      screen.getByText('Unsure: The contract is signed by both the seller and the buyer.'),
    ).toBeInTheDocument();
  });
});

describe('reviewing an application', () => {
  it('shows why it’s here first, then the files, the details and every rule', async () => {
    open(`/admin/applications/${REVIEW.id}`, ADMIN);

    const headings = (await screen.findAllByRole('heading', { level: 2 })).map(
      (heading) => heading.textContent,
    );
    expect(headings).toEqual([
      'Why it’s with you',
      'Your decision',
      'Documents',
      'Details the applicant gave',
      'Every rule',
    ]);
    const why = screen.getByRole('region', { name: 'Why it’s with you' });
    expect(why).toHaveTextContent('The contract is signed by both the seller and the buyer.');
    expect(why).toHaveTextContent('The second signature is faint.');
    expect(why).not.toHaveTextContent('The price you typed');
    expect(screen.getByRole('link', { name: 'Open the file' })).toHaveAttribute(
      'href',
      `/api/admin/applications/${REVIEW.id}/documents/id-card`,
    );
    expect(screen.getByRole('link', { name: 'Open the file' })).toHaveAttribute('target', '_blank');
    expect(screen.getByRole('rowheader', { name: 'Full name' })).toBeInTheDocument();
    expect(screen.getByText(/Not read: unreadable/)).toBeInTheDocument();
    expect(screen.getByRole('rowheader', { name: 'Price' })).toBeInTheDocument();
    expect(screen.getByText('Price, Full name: 25000 · 25000')).toBeInTheDocument();
  });

  it('approves only once confirmed, with the CSRF token, then shows the decision', async () => {
    document.cookie = 'XSRF-TOKEN=a-token';
    open(`/admin/applications/${REVIEW.id}`, ADMIN);

    await userEvent.click(await screen.findByRole('button', { name: 'Approve' }));
    expect(reviews).toHaveLength(0);
    await userEvent.click(screen.getByRole('button', { name: 'Yes, approve' }));

    expect(await screen.findByText('Approved by an admin')).toBeInTheDocument();
    expect(reviews).toEqual([{ body: { decision: 'approve' }, token: 'a-token' }]);
  });

  it('rejects only with a reason, which it sends', async () => {
    open(`/admin/applications/${REVIEW.id}`, ADMIN);

    await userEvent.click(await screen.findByRole('button', { name: 'Reject' }));
    expect(screen.getByText('Write why, for the applicant.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Yes, reject' })).not.toBeInTheDocument();

    await userEvent.type(
      screen.getByLabelText(/Reason, if you reject/),
      '  Send the signed page. ',
    );
    await userEvent.click(screen.getByRole('button', { name: 'Reject' }));
    await userEvent.click(screen.getByRole('button', { name: 'Yes, reject' }));

    expect(await screen.findByText('Rejected by an admin')).toBeInTheDocument();
    expect(screen.getByText('Send the signed page.')).toBeInTheDocument();
    expect(reviews.map((review) => review.body)).toEqual([
      { decision: 'reject', reason: 'Send the signed page.' },
    ]);
  });

  it('says so when someone decided first', async () => {
    reviewStatus = 409;
    open(`/admin/applications/${REVIEW.id}`, ADMIN);

    await userEvent.click(await screen.findByRole('button', { name: 'Approve' }));
    await userEvent.click(screen.getByRole('button', { name: 'Yes, approve' }));

    expect(await screen.findByText('Decided already')).toBeInTheDocument();
  });

  it('sends an applicant to their own area, without asking for the application', async () => {
    const { router, fetch } = open(`/admin/applications/${REVIEW.id}`, APPLICANT);

    expect(await screen.findByRole('heading', { name: 'Your applications' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/applications');
    expect(fetch.mock.calls.map(([request]) => new URL(request.url).pathname)).not.toContain(
      `/api/admin/applications/${REVIEW.id}`,
    );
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
