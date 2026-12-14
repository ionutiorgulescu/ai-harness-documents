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
