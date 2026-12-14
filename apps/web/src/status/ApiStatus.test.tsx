import { QueryClient } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { Providers } from '../app/Providers';
import { ApiStatus } from './ApiStatus';

function renderStatus() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <Providers queryClient={queryClient}>
      <ApiStatus />
    </Providers>,
  );
}

function stubFetch(response: () => Promise<Response>) {
  const fetch = vi.fn((_request: Request) => response());
  vi.stubGlobal('fetch', fetch);
  return fetch;
}

describe('ApiStatus', () => {
  it('shows Up when the API reports UP, asking through the proxy', async () => {
    const fetch = stubFetch(() => Promise.resolve(Response.json({ status: 'UP' })));

    renderStatus();

    expect(await screen.findByText('Up')).toBeInTheDocument();
    const [request] = fetch.mock.calls[0] as unknown as [Request];
    expect(new URL(request.url).pathname).toBe('/api/actuator/health');
  });

  it('shows Down when the API answers with an error (e.g. the database is down)', async () => {
    stubFetch(() => Promise.resolve(Response.json({ status: 'DOWN' }, { status: 503 })));

    renderStatus();

    expect(await screen.findByText('Down')).toBeInTheDocument();
  });

  it('shows Down when the API cannot be reached', async () => {
    stubFetch(() => Promise.reject(new TypeError('Failed to fetch')));

    renderStatus();

    expect(await screen.findByText('Down')).toBeInTheDocument();
  });

  it('shows a loader while the first check is running', () => {
    stubFetch(() => new Promise<Response>(() => undefined)); // never answers

    renderStatus();

    expect(screen.getByLabelText('Checking the API')).toBeInTheDocument();
  });
});
