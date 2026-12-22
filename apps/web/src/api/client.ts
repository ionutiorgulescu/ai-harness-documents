import createClient from 'openapi-fetch';
import type { components, paths } from './schema';

/**
 * The typed HTTP client for the Java API, generated from contracts/api.openapi.yaml: paths,
 * parameters and bodies are checked by tsc (like a NestJS client built from its Swagger document).
 * In the browser `/api` is the Vite proxy to the service; `fetch` is looked up on each call so
 * tests can stub it.
 */
const api = createClient<paths>({
  baseUrl: new URL('/api', globalThis.location.origin).href,
  fetch: (request) => globalThis.fetch(request),
});

export type Health = components['schemas']['Health'];
export type ApiHealth = 'up' | 'down';

/** Whether the API (and through it, the database) is up. Never throws: any failure is "down". */
export async function getApiHealth(): Promise<ApiHealth> {
  try {
    const { data } = await api.GET('/actuator/health');
    return data?.status === 'UP' ? 'up' : 'down'; // a 503 has no `data`, only `error`
  } catch {
    return 'down'; // the API isn't running, or the network failed
  }
}

export type Me = components['schemas']['Me'];
export type Realm = Me['realm'];

/**
 * Who is signed in, or `null` when nobody is (a 401). Any other failure throws, so the page shows
 * an error instead of pretending the visitor is signed out.
 */
export async function getMe(): Promise<Me | null> {
  const { data, response } = await api.GET('/me');
  if (data) return data;
  if (response.status === 401) return null;
  throw new Error(`GET /me answered ${response.status}`);
}

/**
 * Where the browser goes to sign in to a realm: a full page load, not a `fetch`, because the API
 * redirects to Keycloak. `register` opens Keycloak's registration form instead (applicants only).
 */
export function signInUrl(realm: Realm, { register = false } = {}): string {
  return `/api/oauth2/authorization/${realm}${register ? '?register' : ''}`;
}

/**
 * Ends the API session and returns Keycloak's sign-out address, which the browser must open to
 * end the Keycloak session too. Sends the CSRF token the API set in the `XSRF-TOKEN` cookie.
 */
export async function signOut(): Promise<string> {
  const { data, response } = await api.POST('/logout', {
    params: { header: { 'X-XSRF-TOKEN': cookie('XSRF-TOKEN') ?? '' } },
  });
  if (!data) throw new Error(`POST /logout answered ${response.status}`);
  return data.signOutUrl;
}

function cookie(name: string): string | undefined {
  const pair = document.cookie.split('; ').find((entry) => entry.startsWith(`${name}=`));
  return pair === undefined ? undefined : decodeURIComponent(pair.slice(name.length + 1));
}

export type CaseTypeSummary = components['schemas']['CaseTypeSummary'];
export type CaseType = components['schemas']['CaseType'];
export type DocumentType = components['schemas']['DocumentType'];
export type Field = components['schemas']['Field'];

/** The kinds of application an applicant can start, each at its latest version. */
export async function getCaseTypes(): Promise<CaseTypeSummary[]> {
  const { data, response } = await api.GET('/case-types');
  if (!data) throw new Error(`GET /case-types answered ${response.status}`);
  return data;
}

/**
 * One kind of application, with its documents and form fields, or `null` when there is no case
 * type with that id (a 404). Any other failure throws.
 */
export async function getCaseType(id: string): Promise<CaseType | null> {
  const { data, response } = await api.GET('/case-types/{id}', { params: { path: { id } } });
  if (data) return data;
  if (response.status === 404) return null;
  throw new Error(`GET /case-types/${id} answered ${response.status}`);
}

export type Application = components['schemas']['Application'];
export type ApplicationSummary = components['schemas']['ApplicationSummary'];
export type ApplicationProblem = components['schemas']['ApplicationProblem'];
export type FieldValues = components['schemas']['FieldValues'];
type ApplicationUpload = components['schemas']['ApplicationUpload'];

/** What sending an application came to: saved, refused with problems, or refused as a whole. */
export type SendResult =
  | { kind: 'sent'; application: Application }
  | { kind: 'invalid'; problems: ApplicationProblem[] }
  | { kind: 'outdated' } // the case type has a newer version (409)
  | { kind: 'too-large' }; // past what the API takes at all (413)

/**
 * Sends an application with its files in one multipart request (ADR 0027). `idempotencyKey` is
 * the form's own: sending again with it answers with the application already saved (ADR 0031).
 * Anything but the answers above throws.
 */
export async function sendApplication(
  form: { caseTypeId: string; version: number; values: FieldValues },
  files: Record<string, File>,
  idempotencyKey: string,
): Promise<SendResult> {
  const body = new FormData();
  body.append('application', new Blob([JSON.stringify(form)], { type: 'application/json' }));
  for (const [documentId, file] of Object.entries(files))
    body.append(`document:${documentId}`, file);
  const { data, error, response } = await api.POST('/applications', {
    params: {
      header: { 'X-XSRF-TOKEN': cookie('XSRF-TOKEN') ?? '', 'Idempotency-Key': idempotencyKey },
    },
    // The generated type can't describe parts named by document; the FormData is what's sent.
    body: form as unknown as ApplicationUpload,
    bodySerializer: () => body,
  });
  if (data) return { kind: 'sent', application: data };
  if (response.status === 400 && 'problems' in error) {
    return { kind: 'invalid', problems: error.problems };
  }
  if (response.status === 409) return { kind: 'outdated' };
  if (response.status === 413) return { kind: 'too-large' };
  throw new Error(`POST /applications answered ${response.status}`);
}

/** The applicant's own applications, newest first. */
export async function getApplications(): Promise<ApplicationSummary[]> {
  const { data, response } = await api.GET('/applications');
  if (!data) throw new Error(`GET /applications answered ${response.status}`);
  return data;
}

/** One of the applicant's applications, or `null` when there is none with that id (a 404). */
export async function getApplication(id: string): Promise<Application | null> {
  const { data, response } = await api.GET('/applications/{id}', { params: { path: { id } } });
  if (data) return data;
  if (response.status === 404) return null;
  throw new Error(`GET /applications/${id} answered ${response.status}`);
}

export type AdminApplicationSummary = components['schemas']['AdminApplicationSummary'];
export type AdminApplication = components['schemas']['AdminApplication'];
export type AdminDocument = components['schemas']['AdminDocument'];
export type RuleOutcome = components['schemas']['RuleOutcome'];
export type Review = components['schemas']['Review'];
export type ReviewRequest = components['schemas']['ReviewRequest'];

/** The applications waiting for a person, oldest first, each with why it's there (admins only). */
export async function getReviewQueue(): Promise<AdminApplicationSummary[]> {
  const { data, response } = await api.GET('/admin/applications');
  if (!data) throw new Error(`GET /admin/applications answered ${response.status}`);
  return data;
}

/**
 * One application as an admin reviews it, or `null` when there is none with that id. The API
 * logs every time this is fetched (ADR 0044).
 */
export async function getAdminApplication(id: string): Promise<AdminApplication | null> {
  const { data, response } = await api.GET('/admin/applications/{id}', {
    params: { path: { id } },
  });
  if (data) return data;
  if (response.status === 404) return null;
  throw new Error(`GET /admin/applications/${id} answered ${response.status}`);
}

/**
 * Where an uploaded file opens: streamed by the API, logged, never cached (ADR 0044). A plain link,
 * so the browser shows it with its own PDF or image viewer.
 */
export function documentUrl(applicationId: string, documentId: string): string {
  return `/api/admin/applications/${encodeURIComponent(applicationId)}/documents/${encodeURIComponent(documentId)}`;
}

/** What deciding came to: saved, or someone decided first (409). */
export type ReviewResult = { kind: 'saved'; review: Review } | { kind: 'decided-already' };

/** Approves, or rejects with a reason; anything but the answers above throws. */
export async function reviewApplication(id: string, request: ReviewRequest): Promise<ReviewResult> {
  const { data, response } = await api.POST('/admin/applications/{id}/review', {
    params: { header: { 'X-XSRF-TOKEN': cookie('XSRF-TOKEN') ?? '' }, path: { id } },
    body: request,
  });
  if (data) return { kind: 'saved', review: data };
  if (response.status === 409) return { kind: 'decided-already' };
  throw new Error(`POST /admin/applications/${id}/review answered ${response.status}`);
}

export type TimelineStep = components['schemas']['TimelineStep'];

/** Where an applicant's own file opens: streamed by the API, never cached (ADR 0046). */
export function ownDocumentUrl(applicationId: string, documentId: string): string {
  return `/api/applications/${encodeURIComponent(applicationId)}/documents/${encodeURIComponent(documentId)}`;
}
