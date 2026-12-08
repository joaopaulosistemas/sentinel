import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { ITrendPoint } from '../types';
import { TrendChart } from './TrendChart';

const VAZIO = /Nenhuma auditoria concluída ainda/;
const UMA_SO = /Rode mais uma auditoria/;

// O Recharts não mede nada no jsdom: troca o gráfico por um marcador com o número de pontos.
vi.mock('recharts', () => {
  const Nada = () => null;
  return {
    ResponsiveContainer: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
    LineChart: ({ data }: { data: unknown[] }) => <div data-testid="grafico" data-pontos={data.length} />,
    CartesianGrid: Nada,
    Legend: Nada,
    Line: Nada,
    Tooltip: Nada,
    XAxis: Nada,
    YAxis: Nada,
  };
});

function ponto(auditId: number, overall: number): ITrendPoint {
  return {
    auditId,
    branch: 'main',
    completedAt: `2026-10-${String(auditId).padStart(2, '0')}T10:00:00`,
    overall,
    security: overall,
    quality: overall,
    architecture: overall,
    dependencies: overall,
    observability: overall,
    findings: { CRITICAL: 0, HIGH: 0, MEDIUM: 0, LOW: 0, INFO: 0 },
  };
}

function renderTrend(fetchImpl: () => Promise<Response>) {
  vi.stubGlobal('fetch', vi.fn(fetchImpl));
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <TrendChart systemId={7} />
    </QueryClientProvider>,
  );
}

const ok = (body: unknown) => async () => new Response(JSON.stringify(body), { status: 200 });

afterEach(() => vi.unstubAllGlobals());

describe('TrendChart', () => {
  it('com a API fora mostra alerta de erro e não o texto de vazio', async () => {
    renderTrend(async () => {
      throw new Error('API fora do ar');
    });
    const alerta = await screen.findByRole('alert');
    expect(alerta).toHaveTextContent('API fora do ar');
    expect(screen.queryByText(VAZIO)).toBeNull();
    expect(screen.queryByTestId('grafico')).toBeNull();
  });

  it('com resposta 500 mostra alerta de erro e não o texto de vazio', async () => {
    renderTrend(async () => new Response('{}', { status: 500, statusText: 'Server Error' }));
    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.queryByText(VAZIO)).toBeNull();
  });

  it('sem pontos mostra o texto de vazio e nenhum alerta', async () => {
    renderTrend(ok([]));
    expect(await screen.findByText(VAZIO)).toBeInTheDocument();
    expect(screen.queryByRole('alert')).toBeNull();
  });

  it('com 1 ponto pede mais uma auditoria e não desenha o gráfico', async () => {
    renderTrend(ok([ponto(1, 70)]));
    expect(await screen.findByText(UMA_SO)).toBeInTheDocument();
    expect(screen.queryByTestId('grafico')).toBeNull();
    expect(screen.queryByText(VAZIO)).toBeNull();
  });

  it('com 2 ou mais pontos desenha o gráfico com todos eles', async () => {
    renderTrend(ok([ponto(1, 70), ponto(2, 75), ponto(3, 80)]));
    expect(await screen.findByTestId('grafico')).toHaveAttribute('data-pontos', '3');
    expect(screen.queryByText(UMA_SO)).toBeNull();
    expect(screen.queryByText(VAZIO)).toBeNull();
  });
});
