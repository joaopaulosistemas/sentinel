import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { ISuppression } from '../types';
import { SuppressionsList } from './SuppressionsList';

function renderList(fetchImpl: () => Promise<Response>) {
  vi.stubGlobal('fetch', vi.fn(fetchImpl));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <SuppressionsList systemId={7} />
    </QueryClientProvider>,
  );
}

function suppression(id: number): ISuppression {
  return {
    id,
    fingerprint: `fp-${id}`,
    reason: 'FALSE_POSITIVE',
    justification: 'Entrada já validada no filtro',
    createdBy: 'ana',
    createdAt: '2026-10-28T10:00:00',
    expiresAt: null,
    active: true,
    ruleId: 'java.sqli',
    filePath: 'src/Repo.java',
    title: 'SQL montado com texto',
  };
}

afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); });

describe('SuppressionsList', () => {
  it('com a consulta falhando, avisa o erro em vez de sumir com as decisões', async () => {
    const { container } = renderList(async () => new Response('{}', { status: 500, statusText: 'Server Error' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Não foi possível carregar os achados suprimidos');
    expect(container).not.toBeEmptyDOMElement();
  });

  it('com a lista vazia, não mostra nada', async () => {
    const fetchMock = vi.fn(async () => new Response('[]', { status: 200 }));
    const { container } = renderList(fetchMock);
    await vi.waitFor(() => expect(fetchMock).toHaveBeenCalled());
    await vi.waitFor(() => expect(container).toBeEmptyDOMElement());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('com decisões, lista cada uma com o motivo', async () => {
    renderList(async () => new Response(JSON.stringify([suppression(1)]), { status: 200 }));
    expect(await screen.findByText('Achados suprimidos (1)')).toBeInTheDocument();
    expect(screen.getByText('Falso positivo')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});
