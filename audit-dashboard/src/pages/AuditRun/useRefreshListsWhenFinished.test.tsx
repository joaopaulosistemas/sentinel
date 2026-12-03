import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { useRefreshListsWhenFinished } from './AuditRunPage';

function Probe({ finished, runId }: { finished: boolean; runId: number }) {
  useRefreshListsWhenFinished({ finished, runId });
  return null;
}

interface IEstado {
  finished: boolean;
}

function montar(inicial: IEstado) {
  const client = new QueryClient();
  const spy = vi.spyOn(client, 'invalidateQueries');
  const ui = (estado: IEstado) => (
    <QueryClientProvider client={client}>
      <Probe finished={estado.finished} runId={27} />
    </QueryClientProvider>
  );
  const view = render(ui(inicial));
  return { spy, rerender: (estado: IEstado) => view.rerender(ui(estado)) };
}

const chaves = (spy: { mock: { calls: unknown[][] } }) => spy.mock.calls.map((c) => JSON.stringify((c[0] as { queryKey: unknown[] }).queryKey));

describe('useRefreshListsWhenFinished', () => {
  it('enquanto a auditoria roda não invalida nada', () => {
    const { spy } = montar({ finished: false });
    expect(spy).not.toHaveBeenCalled();
  });

  it('ao concluir refaz os insights e os achados desta auditoria, para a lista de analisadores não ficar vazia', () => {
    const { spy, rerender } = montar({ finished: false });
    rerender({ finished: true });
    expect(chaves(spy)).toEqual(expect.arrayContaining([JSON.stringify(['insights', 27]), JSON.stringify(['findings', 27]), JSON.stringify(['systems'])]));
  });
});
