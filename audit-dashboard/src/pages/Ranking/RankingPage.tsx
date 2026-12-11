import {
  DataTableSkeleton,
  InlineNotification,
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
  Tag,
  Tile,
} from '@carbon/react';
import { PageShell } from '../../components/PageShell';
import { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { useHumanVerdictSummary, useRuleQuality, useSystems } from '../../hooks/useSystems';
import type { ISystemSummaryResponse } from '../../types';
import { formatTrend, summarizeTeams } from '../../utils/ranking';
import { scopeBadgeText } from '../../utils/scopeBadge';
import { TARGET_SCORE as TARGET, scoreColor as barColor, scoreTagType } from '../../utils/scoreBand';
import { timeAgo } from '../../utils/timeAgo';

type SortKey = 'nota' | 'criticos' | 'tendencia';

const sortOptions: Array<{ key: SortKey; label: string }> = [
  { key: 'nota', label: 'Nota' },
  { key: 'criticos', label: 'Críticos' },
  { key: 'tendencia', label: 'Tendência' },
];

const trendColor = { up: 'var(--s-success-text)', down: 'var(--s-danger-text)', flat: 'var(--s-text-3)', none: 'var(--s-text-4)' } as const;


type Cmp = (a: ISystemSummaryResponse, b: ISystemSummaryResponse) => number;

const byName: Cmp = (a, b) => a.name.localeCompare(b.name);
const byScore: Cmp = (a, b) => (b.lastAuditScore ?? -1) - (a.lastAuditScore ?? -1);
const byCritical: Cmp = (a, b) => (b.openCritical ?? 0) - (a.openCritical ?? 0);
const byTrend: Cmp = (a, b) => (b.scoreDelta ?? -Infinity) - (a.scoreDelta ?? -Infinity);

const sortChains: Record<SortKey, Cmp[]> = {
  tendencia: [byTrend, byName],
  nota: [byScore, byName],
  criticos: [byCritical, byScore, byName],
};

/** Ordem da lista: melhor nota primeiro, mais críticos primeiro, ou maior ganho de nota primeiro. Sem dado vai para o fim. */
export function sortSystems(systems: ISystemSummaryResponse[], by: SortKey): ISystemSummaryResponse[] {
  const chain = sortChains[by];
  return [...systems].sort((a, b) => {
    for (const cmp of chain) {
      const difference = cmp(a, b);
      if (difference !== 0) return difference;
    }
    return 0;
  });
}

function scoreTag(score: number | null | undefined) {
  if (score == null) return <Tag type="gray">Nunca auditado</Tag>;
  return <Tag type={scoreTagType(score)}>{Math.round(score)}</Tag>;
}

const GRID_COLUMNS = '56px minmax(180px, 2fr) minmax(220px, 3fr) 90px 110px 130px';

function SortToggle({ sortBy, onChange }: { sortBy: SortKey; onChange: (k: SortKey) => void }) {
  return (
    <div role="group" aria-label="Ordenar por" style={{ display: 'flex' }}>
      {sortOptions.map((o) => {
        const active = sortBy === o.key;
        return (
          <button
            key={o.key}
            type="button"
            aria-pressed={active}
            onClick={() => onChange(o.key)}
            style={{
              height: 36,
              padding: '0 1rem',
              marginLeft: -1,
              border: '1px solid var(--s-border-strong)',
              background: active ? 'var(--s-text)' : 'var(--s-surface)',
              color: active ? 'var(--s-surface)' : 'var(--s-text)',
              cursor: 'pointer',
              font: 'inherit',
              fontSize: '0.8125rem',
            }}
          >
            {o.label}
          </button>
        );
      })}
    </div>
  );
}

function ScoreBar({ score }: { score: number | null | undefined }) {
  if (score == null) return <span><Tag type="gray">Nunca auditado</Tag></span>;
  return (
    // flex 1 e largura mínima: o contêiner é filho de um span flex (com o selo de escopo); sem isso ele encolhe ao conteúdo e a trilha fica com largura 0.
    <span data-testid="barra-da-nota" style={{ display: 'flex', alignItems: 'center', gap: '0.75rem', flex: '1 1 8rem', minWidth: '8rem' }}>
      <span style={{ position: 'relative', flex: 1, height: 10, background: 'var(--s-border)' }}>
        <span style={{ position: 'absolute', left: 0, top: 0, height: 10, width: `${Math.max(0, Math.min(100, score))}%`, background: barColor(score) }} />
        <span style={{ position: 'absolute', left: `${TARGET}%`, top: -4, width: 2, height: 18, background: 'var(--s-text)' }} />
      </span>
      <span style={{ width: 32, fontWeight: 600, color: barColor(score) }}>{Math.round(score)}</span>
    </span>
  );
}

function RankingRow({ system: s, position, onOpen }: { system: ISystemSummaryResponse; position: number; onOpen: () => void }) {
  const trend = formatTrend(s.scoreDelta);
  const critical = s.openCritical ?? 0;
  const scope = scopeBadgeText(s.disabledSides);
  return (
    <button
      type="button"
      className="sentinel-linha-hover"
      onClick={onOpen}
      style={{
        all: 'unset',
        boxSizing: 'border-box',
        width: '100%',
        cursor: 'pointer',
        display: 'grid',
        gridTemplateColumns: GRID_COLUMNS,
        gap: '0.75rem',
        alignItems: 'center',
        padding: '0.875rem 1rem',
        borderTop: '1px solid var(--s-border)',
      }}
    >
      <span style={{ fontSize: '1.25rem', fontWeight: 300 }}>{position}</span>
      <span style={{ display: 'grid' }}>
        <strong style={{ fontWeight: 600 }}>{s.name}</strong>
        <span style={{ fontSize: '0.75rem', color: 'var(--s-text-3)' }}>{s.team || 'Sem time'}</span>
      </span>
      <span style={{ display: 'flex', alignItems: 'center', gap: '0.5rem', flexWrap: 'wrap' }}>
        <ScoreBar score={s.lastAuditScore} />
        {scope && <Tag type="outline" size="sm">{scope}</Tag>}
      </span>
      <span style={{ fontWeight: 500, color: trendColor[trend.tone], fontSize: '0.8125rem' }}>{trend.text}</span>
      <span style={{ fontWeight: 600, color: critical > 0 ? 'var(--s-danger-text)' : 'var(--s-success-text)' }}>{critical}</span>
      <span style={{ fontSize: '0.8125rem', color: 'var(--s-text-3)' }}>{timeAgo(s.lastAuditDate)}</span>
    </button>
  );
}

function RankingList({ ranking, onOpen }: { ranking: ISystemSummaryResponse[]; onOpen: (id: number) => void }) {
  return (
    <section aria-label="Sistemas por risco" style={{ background: 'var(--s-surface)', border: '1px solid var(--s-border)' }}>
      <div
        style={{
          display: 'grid',
          gridTemplateColumns: GRID_COLUMNS,
          gap: '0.75rem',
          padding: '0.75rem 1rem',
          background: 'var(--s-header-row)',
          fontSize: '0.75rem',
          fontWeight: 600,
        }}
      >
        <span>Posição</span>
        <span>Sistema</span>
        <span>Nota (a linha marca a meta {TARGET})</span>
        <span>Tendência</span>
        <span>Críticos</span>
        <span>Última auditoria</span>
      </div>
      {ranking.map((s, i) => (
        <RankingRow key={s.id} system={s} position={i + 1} onOpen={() => onOpen(s.id)} />
      ))}
    </section>
  );
}

function TeamsTable({ teams }: { teams: ReturnType<typeof summarizeTeams> }) {
  return (
    <Tile style={{ padding: '1.25rem' }}>
      <h2 style={{ fontSize: '1rem', fontWeight: 600, marginBottom: '0.75rem' }}>Por time</h2>
      <Table size="md">
        <TableHead>
          <TableRow>
            <TableHeader>Time</TableHeader>
            <TableHeader>Sistemas</TableHeader>
            <TableHeader>Auditados</TableHeader>
            <TableHeader>Score médio</TableHeader>
            <TableHeader>Críticos</TableHeader>
            <TableHeader>Altos</TableHeader>
            <TableHeader>Prioridade</TableHeader>
          </TableRow>
        </TableHead>
        <TableBody>
          {teams.map((t) => (
            <TableRow key={t.team}>
              <TableCell>{t.team}</TableCell>
              <TableCell>{t.systems}</TableCell>
              <TableCell>{t.audited}</TableCell>
              <TableCell>{scoreTag(t.avgScore)}</TableCell>
              <TableCell>{t.critical}</TableCell>
              <TableCell>{t.high}</TableCell>
              <TableCell>{t.worst?.name ?? '—'}</TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </Tile>
  );
}

type RuleQualityRows = NonNullable<ReturnType<typeof useRuleQuality>['data']>;

function RulesTable({ rules, verdicts }: { rules: RuleQualityRows; verdicts: Map<string, { falsePositive: number; truePositive: number }> }) {
  return (
    <Table size="md">
      <TableHead>
        <TableRow>
          <TableHeader>Regra</TableHeader>
          <TableHeader>Ferramenta</TableHeader>
          <TableHeader>Ocorrências</TableHeader>
          <TableHeader>Falso positivo</TableHeader>
          <TableHeader>FP conferido</TableHeader>
          <TableHeader>Risco aceito</TableHeader>
          <TableHeader>Situação</TableHeader>
        </TableRow>
      </TableHead>
      <TableBody>
        {rules.slice(0, 15).map((r) => (
          <TableRow key={r.ruleId}>
            <TableCell>{r.ruleId}</TableCell>
            <TableCell>{r.tool ?? '—'}</TableCell>
            <TableCell>{r.total}</TableCell>
            <TableCell>
              {r.falsePositive} ({Math.round(r.falsePositiveRate * 100)}%)
            </TableCell>
            <TableCell>{textoConferido(verdicts.get(r.ruleId))}</TableCell>
            <TableCell>{r.acceptedRisk}</TableCell>
            <TableCell>
              {r.needsReview ? <Tag type="red">Revisar</Tag> : <Tag type="gray">OK</Tag>}
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}

/** "2 de 5 (40%)" entre os achados que uma pessoa conferiu e decidiu; "—" quando ninguém conferiu a regra. */
export function textoConferido(v: { falsePositive: number; truePositive: number } | undefined): string {
  const decididos = v ? v.falsePositive + v.truePositive : 0;
  return v && decididos > 0 ? `${v.falsePositive} de ${decididos} (${Math.round((v.falsePositive / decididos) * 100)}%)` : '—';
}

function RuleQualityTile({ rules, verdicts }: { rules: RuleQualityRows | undefined; verdicts: Map<string, { falsePositive: number; truePositive: number }> }) {
  return (
    <Tile style={{ padding: '1.25rem' }}>
      <h2 style={{ fontSize: '1rem', fontWeight: 600, marginBottom: '0.25rem' }}>Qualidade das regras</h2>
      <p style={{ fontSize: '0.875rem', color: 'var(--s-text-3)', marginBottom: '0.75rem' }}>
        Taxa de falso positivo, a partir do que o time suprimiu; &quot;FP conferido&quot; é o que uma pessoa conferiu na tela Revisão humana. Só pede revisão com 5+ ocorrências e 40%+ de falsos positivos.
      </p>
      {!rules || rules.length === 0 ? (
        <p style={{ color: 'var(--s-text-3)' }}>Ainda não há findings para avaliar.</p>
      ) : (
        <RulesTable rules={rules} verdicts={verdicts} />
      )}
    </Tile>
  );
}

/** Visão consolidada: onde olhar primeiro (sistemas) e como cada time está (times). */
export function RankingPage() {
  const navigate = useNavigate();
  const [sortBy, setSortBy] = useState<SortKey>('nota');
  const { data, isLoading, error } = useSystems();
  const { data: rules } = useRuleQuality();
  const { data: vereditos } = useHumanVerdictSummary();
  const verdicts = new Map((Array.isArray(vereditos) ? vereditos : []).map((v) => [v.ruleId, v] as const));

  if (isLoading) return <DataTableSkeleton columnCount={5} rowCount={5} />;
  if (error) {
    return (
      <InlineNotification
        kind="error"
        title="Erro ao carregar sistemas"
        subtitle={error instanceof Error ? error.message : 'Erro desconhecido'}
      />
    );
  }

  const systems = data ?? [];
  return (
    <PageShell crumbs={[{ label: 'Início', to: '/' }, { label: 'Ranking de Sistemas' }]}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-end', gap: '1rem', flexWrap: 'wrap' }}>
        <div>
          <h1 style={{ margin: '0 0 0.25rem', fontSize: 26, fontWeight: 400 }}>Ranking de Sistemas</h1>
          <p style={{ color: 'var(--s-text-3)' }}>
            Compare os sistemas pela nota da última auditoria. Meta da organização: {TARGET}.
          </p>
        </div>
        <SortToggle sortBy={sortBy} onChange={setSortBy} />
      </div>
      <RankingList ranking={sortSystems(systems, sortBy)} onOpen={(id) => void navigate(`/systems/${id}`)} />
      <TeamsTable teams={summarizeTeams(systems)} />
      <RuleQualityTile rules={rules} verdicts={verdicts} />
    </PageShell>
  );
}
