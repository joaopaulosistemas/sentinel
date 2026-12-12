import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { IAuditDiff } from '../types';
import { DiffSummary } from './DiffSummary';

const SKELETON = '.cds--skeleton__text';

function renderDiff(fetchImpl: () => Promise<Response>) {
  vi.stubGlobal('fetch', vi.fn(fetchImpl));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <DiffSummary auditId={44} />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); });

describe('DiffSummary', () => {
  it('com a consulta falhando, avisa o erro em vez de manter o esqueleto para sempre', async () => {
    const { container } = renderDiff(async () => new Response('{}', { status: 500, statusText: 'Server Error' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Não foi possível carregar a comparação');
    expect(container.querySelector(SKELETON)).toBeNull();
    expect(screen.queryByText(/primeira auditoria concluída/)).not.toBeInTheDocument();
  });

  it('sem baseline, explica que ainda não há com o que comparar', async () => {
    const diff: IAuditDiff = {
      auditId: 44,
      baseAuditId: null,
      hasBaseline: false,
      overall: 77,
      baseOverall: null,
      scoreDelta: null,
      newFindings: [],
      resolvedFindings: [],
      persistingCount: 0,
    };
    const { container } = renderDiff(async () => new Response(JSON.stringify(diff), { status: 200 }));
    expect(await screen.findByText(/primeira auditoria concluída desta branch/)).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(container.querySelector(SKELETON)).toBeNull();
  });
});
