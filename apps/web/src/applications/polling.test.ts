import { describe, expect, it } from 'vitest';
import { POLL_FOR_MS, worthPolling } from './polling';

const NOW = Date.parse('2026-12-22T09:00:00Z');
const sentAgo = (ms: number) => new Date(NOW - ms).toISOString();

describe('polling', () => {
  it('asks again about one on its way, sent a moment ago', () => {
    expect(worthPolling({ status: 'read', sentAt: sentAgo(60_000) }, NOW)).toBe(true);
  });

  it('stops for one still on its way 15 minutes after sending: it is stuck', () => {
    expect(worthPolling({ status: 'read', sentAt: sentAgo(POLL_FOR_MS) }, NOW)).toBe(false);
  });

  it('never asks about one decided or with a person', () => {
    expect(worthPolling({ status: 'accepted', sentAt: sentAgo(1000) }, NOW)).toBe(false);
    expect(worthPolling({ status: 'with-admin', sentAt: sentAgo(1000) }, NOW)).toBe(false);
  });
});
