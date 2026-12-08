import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { IAnalyzerProgress, IAuditRunResponse } from '../types';
import { RecentAudits } from './RecentAudits';

const VAZIO = /Nenhuma auditoria ainda/;

function analyzer(name: string, status: IAnalyzerProgress['status']): IAnalyzerProgress {
  return { name, status, findings: 0, durationMs: 0, note: null };
}

function run(id: number, extra: Partial<IAuditRunResponse> = {}): IAuditRunResponse {
  return {
    id,
    systemId: 7,
    systemName: 'frequency',
    branch: 'main',
    status: 'COMPLETED',
    riskScore: { overall: 82, security: 0, quality: 0, architecture: 0, dependencies: 0, observability: 0 },
    findingsSummary: { CRITICAL: 0, HIGH: 0, MEDIUM: 0, LOW: 0, INFO: 0 },
    startedAt: '2026-10-01T10:00:00',
    completedAt: '2026-10-01T10:05:00',
    ...extra,
  };
}

function renderRecent(fetchImpl: () => Promise<Response>) {
  vi.stubGlobal('fetch', vi.fn(fetchImpl));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <MemoryRouter>
        <RecentAudits />
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

const ok = (body: unknown) => async () => new Response(JSON.stringify(body), { status: 200 });

afterEach(() => vi.unstubAllGlobals());

describe('RecentAudits', () => {
  it('com a API fora mostra alerta de erro e não o texto de vazio', async () => {
    renderRecent(async () => {
      throw new Error('API fora do ar');
    });
    const alerta = await screen.findByRole('alert');
    expect(alerta).toHaveTextContent('API fora do ar');
    expect(screen.queryByText(VAZIO)).toBeNull();
  });

  it('com resposta 500 mostra alerta de erro e não o texto de vazio', async () => {
    renderRecent(async () => new Response('{}', { status: 500, statusText: 'Server Error' }));
    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.queryByText(VAZIO)).toBeNull();
  });

  it('sem auditorias mostra o texto de vazio e nenhum alerta', async () => {
    renderRecent(ok([]));
    expect(await screen.findByText(VAZIO)).toBeInTheDocument();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('auditoria concluída aparece na tabela com a nota', async () => {
    renderRecent(ok([run(41)]));
    expect(await screen.findByText('#41')).toBeInTheDocument();
    expect(screen.getByText('Concluída')).toBeInTheDocument();
    expect(screen.getByText('82')).toBeInTheDocument();
    expect(screen.getByText('Atualizada agora')).toBeInTheDocument();
  });

  it('auditoria em execução mostra "Analisando n/m" e o aviso de atualização', async () => {
    const ativa = run(42, {
      status: 'RUNNING',
      riskScore: null,
      progress: {
        phase: 'ANALISE',
        analyzers: [analyzer('semgrep', 'OK'), analyzer('trivy', 'EXECUTANDO'), analyzer('lint', 'ESPERANDO')],
        events: [],
      },
    });
    renderRecent(ok([ativa]));
    expect(await screen.findByText('Analisando 1/3')).toBeInTheDocument();
    expect(screen.getByText('Atualizando sozinha a cada 3 s')).toBeInTheDocument();
  });
});
