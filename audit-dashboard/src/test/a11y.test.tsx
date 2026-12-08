import { describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router-dom';
import { AppShell } from '../components/Layout/AppShell';
import { RiskBadge } from '../components/RiskBadge';
import { ScoreGauge } from '../components/ScoreGauge';
import { FindingsFilters, PaginationFooter } from '../pages/Findings/FindingsFilters';
import { SystemsTable } from '../pages/Systems/SystemsTable';
import type { ISystemSummaryResponse } from '../types';
import { expectNoAxeViolations } from './axe';

const sistema = (id: number, over: Partial<ISystemSummaryResponse> = {}): ISystemSummaryResponse => ({
  id, name: `sistema-${id}`, stack: 'JAVA', team: 'Time', lastAuditScore: 80,
  lastAuditDate: '2026-11-22T12:00:00Z', auditCount: 3, openCritical: 1, openHigh: 2, ...over,
});

describe('acessibilidade (axe)', () => {
  it('casca da aplicação sem violações', async () => {
    const { container } = render(
      <QueryClientProvider client={new QueryClient()}><MemoryRouter>
        <AppShell>
          <h1>Visão geral</h1>
        </AppShell>
      </MemoryRouter></QueryClientProvider>,
    );
    await expectNoAxeViolations(container);
  });

  it('badge e nota sem violações', async () => {
    const { container } = render(
      <div>
        <RiskBadge severity="HIGH" />
        <ScoreGauge score={55} />
      </div>,
    );
    await expectNoAxeViolations(container);
  });

  it('filtros de achados (com filtros ativos) sem violações', async () => {
    const noop = vi.fn();
    const { container } = render(
      <FindingsFilters
        auditMode={false} systems={[sistema(1)]} currentSystemValue="1" onPickSystem={noop}
        severity="all" onSeverity={noop} category={undefined} onCategory={noop} iso={undefined} onIso={noop}
        situation="open" onSituation={noop} grouped={false} onGrouped={noop}
        lowTotal={0} lowHidden={0} showLow={false} onShowLow={noop}
        chips={[{ key: 'severity', label: 'Severidade: Alta', tone: 'blue' }]} isDefault={false} onRestore={noop}
      />,
    );
    // aria-label em div sem papel é ignorado por leitores de tela: o grupo precisa de role
    expect(screen.getByRole('group', { name: 'Filtros ativos' })).toBeInTheDocument();
    await expectNoAxeViolations(container);
  });

  it('tabela de sistemas sem violações', async () => {
    const noop = vi.fn();
    const { container } = render(
      <MemoryRouter>
        <SystemsTable
          systems={[sistema(1), sistema(2, { lastAuditDate: null, lastAuditScore: null, auditCount: 0 })]}
          selectedId={null} now={Date.parse('2026-11-23T12:00:00Z')} onAudit={noop} onEdit={noop} onDelete={noop}
        />
      </MemoryRouter>,
    );
    await expectNoAxeViolations(container);
  });

  it('rodapé de paginação sem violações', async () => {
    const noop = vi.fn();
    const { container } = render(
      <PaginationFooter text="1 a 20 de 45" page={2} pages={3} pageSize={20} onPage={noop} onPageSize={noop} />,
    );
    await expectNoAxeViolations(container);
  });
});
