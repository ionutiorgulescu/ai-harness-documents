// @vitest-environment node
// Outside jsdom: Node's own FormData, Blob and File, as a browser sends them (jsdom 31's Blob
// can't go into a Request under Vitest 5.1).
import { afterEach, describe, expect, it, vi } from 'vitest';
import { getApplication, sendApplication } from './client';

// The client reads the page's origin once, when it loads: there is no page here.
vi.hoisted(() => {
  vi.stubGlobal('location', { origin: 'http://localhost:5173' });
});

const KEY = '6f1c0c3e-8a0e-4c1b-9d5e-2f7a3b4c5d6e';
const FORM = { caseTypeId: 'car-sale', version: 1, values: { price: 25000, owner: true } };
const ID_CARD = new File(['\xFF\xD8\xFF a photo'], 'id.jpg', { type: 'image/jpeg' });

/** Stubs the API with one answer; returns the requests sent to it. */
function apiAnswers(response: Response | Error) {
  vi.stubGlobal('document', { cookie: 'XSRF-TOKEN=token-from-the-api' });
  const fetch = vi.fn((_request: Request) =>
    response instanceof Error ? Promise.reject(response) : Promise.resolve(response),
  );
  vi.stubGlobal('fetch', fetch);
  return fetch;
}

const problem = (status: number, extra: object = {}) =>
  Response.json(
    { title: 'Problem', status, ...extra },
    { status, headers: { 'Content-Type': 'application/problem+json' } },
  );

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('sending an application', () => {
  it('sends the form as JSON and each file as its own part, with the CSRF token and the key', async () => {
    const fetch = apiAnswers(Response.json({ id: 'saved' }, { status: 201 }));

    const result = await sendApplication(FORM, { 'id-card': ID_CARD }, KEY);

    expect(result).toEqual({ kind: 'sent', application: { id: 'saved' } });
    const [request] = fetch.mock.calls[0] ?? [];
    expect(request?.method).toBe('POST');
    expect(request?.url).toBe('http://localhost:5173/api/applications');
    expect(request?.headers.get('X-XSRF-TOKEN')).toBe('token-from-the-api');
    expect(request?.headers.get('Idempotency-Key')).toBe(KEY);
    expect(request?.headers.get('Content-Type')).toMatch(/^multipart\/form-data; boundary=/);
    const body = await request?.formData();
    const application = body?.get('application');
    expect(application).toBeInstanceOf(Blob);
    expect((application as Blob).type).toBe('application/json');
    expect(JSON.parse(await (application as Blob).text())).toEqual(FORM);
    const file = body?.get('document:id-card') as File;
    expect(file.name).toBe('id.jpg');
    expect(await file.text()).toBe(await ID_CARD.text());
  });

  it.each([
    [
      problem(400, { problems: [{ at: 'values.vin', message: 'Fill this in.' }] }),
      {
        kind: 'invalid',
        problems: [{ at: 'values.vin', message: 'Fill this in.' }],
      },
    ],
    [problem(409), { kind: 'outdated' }],
    [problem(413), { kind: 'too-large' }],
  ])('turns an answer of %#  into what the form shows', async (response, result) => {
    apiAnswers(response);

    expect(await sendApplication(FORM, {}, KEY)).toEqual(result);
  });

  it('throws on anything else, so the form offers to send again', async () => {
    apiAnswers(problem(500));

    await expect(sendApplication(FORM, {}, KEY)).rejects.toThrow('POST /applications answered 500');
  });
});

describe('reading an application', () => {
  it('is null when the applicant has none with that id', async () => {
    apiAnswers(problem(404));

    expect(await getApplication('missing')).toBeNull();
  });
});
