import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { renderHook, waitFor } from '@testing-library/react';
import { createElement, type ReactNode } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { usePendingClaude } from './usePendingClaude';

const systems = [
  { id: 1, name: 'conta', stack: 'JAVA', team: 'T', lastAuditScore: 90, lastAuditDate: null, openCritical: 0, openHigh: 0 },
  { id: 2, name: 'portal', stack: 'JAVA', team: 'T', lastAuditScore: 90, lastAuditDate: null, openCritical: 0, openHigh: 0 },
];
const pending = { id: 1, kind: 'START_AUDIT', summary: 's', status: 'PENDING', createdAt: '', expiresAt: '', decidedAt: null, resultNote: null, auditRunId: null };

function stub(pendingFor: (url: string) => Response) {
  vi.stubGlobal(
    'fetch',
    vi.fn(async (url: string) => {
      const u = String(url);
      if (u.includes('/pending-actions/')) return pendingFor(u);
      return new Response(JSON.stringify(systems), { status: 200 });
    }),
  );
}

const wrapper = ({ children }: { children: ReactNode }) =>
  createElement(QueryClientProvider, { client: new QueryClient({ defaultOptions: { queries: { retry: false } } }) }, children);

afterEach(() => vi.unstubAllGlobals());

describe('usePendingClaude', () => {
  it('soma os pendentes e não aponta falha quando todas as consultas respondem', async () => {
    stub(() => new Response(JSON.stringify([pending]), { status: 200 }));
    const { result } = renderHook(() => usePendingClaude(), { wrapper });
    await waitFor(() => expect(result.current.total).toBe(2));
    expect(result.current.bySystem.map((r) => r.system.name)).toEqual(['conta', 'portal']);
    expect(result.current.failed).toEqual([]);
  });

  it('separa os sistemas cuja consulta falhou em vez de contá-los como zero', async () => {
    stub((u) => (u.endsWith('/pending-actions/2') ? new Response('{}', { status: 500 }) : new Response(JSON.stringify([pending]), { status: 200 })));
    const { result } = renderHook(() => usePendingClaude(), { wrapper });
    await waitFor(() => expect(result.current.failed).toHaveLength(1));
    expect(result.current.failed[0].name).toBe('portal');
    expect(result.current.total).toBe(1);
  });
});
