/**
 * The Java API's health, read through the Vite proxy (`/api` → the service). A plain `fetch` for
 * now; step 1.8 replaces it with the typed client generated from the API contract.
 */
export type ApiHealth = 'up' | 'down';

export async function getApiHealth(): Promise<ApiHealth> {
  try {
    const response = await fetch('/api/actuator/health');
    if (!response.ok) return 'down';
    const body = (await response.json()) as { status?: unknown };
    return body.status === 'UP' ? 'up' : 'down';
  } catch {
    return 'down'; // the API isn't running, or the network failed
  }
}
