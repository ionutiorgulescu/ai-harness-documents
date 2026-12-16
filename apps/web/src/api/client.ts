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
