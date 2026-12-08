import { InlineNotification } from '@carbon/react';
import { Link } from 'react-router-dom';
import { useRecentAudits } from '../hooks/useAuditRuns';
import type { IAuditRunResponse } from '../types';
import { analyzerCounts, isActiveRun, phaseIndex, PHASES } from '../utils/auditProgress';
import { scoreColor } from '../utils/systemAttention';
import { timeAgo } from '../utils/timeAgo';
import { DataTable } from './DataTable';
import { SpinnerIcon } from './StatusIcons';

/** "Na fila", "Clonando", "Analisando 4/12", "Pontuando" — onde a auditoria em andamento está. */
function stepText(run: IAuditRunResponse): string {
  const i = phaseIndex(run);
  if (run.status === 'PENDING' || i === 0) return 'Na fila';
  if (i === 1) return 'Clonando';
  if (i === 2) {
    const { done, total } = analyzerCounts(run.progress?.analyzers ?? []);
    return total > 0 ? `Analisando ${done}/${total}` : 'Analisando';
  }
  return i === SCORING_PHASE_INDEX ? 'Pontuando' : (PHASES[Math.min(i, PHASES.length - 1)]?.label ?? 'Em execução');
}

const SCORING_PHASE_INDEX = 3;
const cell = { padding: '12px 8px' } as const;

function RunStatus({ run }: { run: IAuditRunResponse }) {
  if (isActiveRun(run)) {
    return (
      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, color: 'var(--s-link)', fontWeight: 500 }}>
        <SpinnerIcon size={14} color="#0043ce" />
        {stepText(run)}
      </span>
    );
  }
  const finished: Record<string, { text: string; color: string }> = {
    COMPLETED: { text: 'Concluída', color: 'var(--s-success-strong)' },
    FAILED: { text: 'Falhou', color: 'var(--s-danger-text)' },
  };
  const { text, color } = finished[run.status] ?? { text: 'Cancelada', color: 'var(--s-text-3)' };
  return <span style={{ color, fontWeight: 500 }}>{text}</span>;
}

function RunRow({ run }: { run: IAuditRunResponse }) {
  const score = run.riskScore ? Math.round(run.riskScore.overall) : null;
  return (
    <tr style={{ borderBottom: '1px solid var(--s-border)', background: isActiveRun(run) ? 'var(--s-selected)' : 'var(--s-surface)' }}>
      <td style={{ padding: '12px 16px' }}>
        <Link to={`/audits/${run.id}`} style={{ fontWeight: 500, textDecoration: 'none' }}>#{run.id}</Link>
        <div style={{ fontSize: 12, color: 'var(--s-text-3)' }}>{timeAgo(run.startedAt)}</div>
      </td>
      <td style={{ ...cell, fontWeight: 500 }}>{run.systemName}</td>
      <td style={cell}><RunStatus run={run} /></td>
      <td style={{ padding: '12px 16px', textAlign: 'right', fontWeight: 600, color: scoreColor(score) }}>{score ?? '-'}</td>
    </tr>
  );
}

function RunsTable({ rows }: { rows: IAuditRunResponse[] }) {
  return (
    <DataTable label="Auditorias recentes" density="confortavel" minWidth={560} columns={[{ label: 'Auditoria' }, { label: 'Sistema' }, { label: 'Situação' }, { label: 'Nota', align: 'right' }]}>
      {rows.map((run) => <RunRow key={run.id} run={run} />)}
    </DataTable>
  );
}

function ErrorNotice({ error }: { error: unknown }) {
  return (
    <div style={{ padding: 16 }}>
      <InlineNotification role="alert" kind="error" title="Não foi possível carregar as auditorias" subtitle={error instanceof Error ? error.message : 'Erro desconhecido'} hideCloseButton />
    </div>
  );
}

function RecentBody({ loading, error, rows }: { loading: boolean; error: unknown; rows: IAuditRunResponse[] }) {
  if (loading) return <p style={{ padding: '1rem', color: 'var(--s-text-3)' }}>Carregando…</p>;
  // Sem isto, a API fora virava "Nenhuma auditoria ainda": um vazio falso.
  if (error && rows.length === 0) return <ErrorNotice error={error} />;
  if (rows.length === 0) return <p style={{ padding: '1rem', color: 'var(--s-text-3)' }}>Nenhuma auditoria ainda. Inicie a primeira em um sistema.</p>;
  return <RunsTable rows={rows} />;
}

/** Últimas auditorias de todos os sistemas, numa única consulta; atualiza sozinha enquanto houver alguma em andamento. */
export function RecentAudits() {
  // Mesma consulta da Visão geral (cache compartilhado); a lista mostra só as 8 mais recentes.
  const { data, isLoading, error } = useRecentAudits(20);
  const rows = (data ?? []).slice(0, 8);
  const live = (data ?? []).some(isActiveRun);

  return (
    <section aria-label="Últimas auditorias" style={{ background: 'var(--s-surface)', border: '1px solid var(--s-border)' }}>
      <div style={{ padding: '14px 16px', borderBottom: '1px solid var(--s-border)', display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
        <h2 style={{ margin: 0, fontSize: 16, fontWeight: 600 }}>Últimas auditorias</h2>
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, fontSize: 12, color: 'var(--s-text-3)' }}>
          <span aria-hidden="true" style={{ width: 8, height: 8, borderRadius: 4, background: live ? '#0f62fe' : '#198038' }} />
          {live ? 'Atualizando sozinha a cada 3 s' : 'Atualizada agora'}
        </span>
      </div>
      <RecentBody loading={isLoading} error={error} rows={rows} />
    </section>
  );
}
