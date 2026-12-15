import { Button, InlineNotification, SkeletonText, Tag } from '@carbon/react';
import { useNavigate } from 'react-router-dom';
import { useDiff } from '../hooks/useLifecycle';
import { PageSection } from './PageSection';
import { RiskBadge } from './RiskBadge';

function Stat({ value, label, color }: { value: number; label: string; color?: string }) {
  return (
    <div>
      <div style={{ fontSize: 40, fontWeight: 300, lineHeight: 1, color }}>{value}</div>
      <div style={{ fontSize: 13, color: 'var(--s-text-3)', marginTop: 4 }}>{label}</div>
    </div>
  );
}

function scoreTagType(delta: number): 'green' | 'red' | 'warm-gray' {
  if (delta > 0) return 'green';
  return delta < 0 ? 'red' : 'warm-gray';
}

/** Quantos achados novos aparecem na lista; o resto vira "…e mais N". */
const MAX_NEW_FINDINGS_SHOWN = 5;

type Comparacao = NonNullable<ReturnType<typeof useDiff>['data']>;

function ScoreDelta({ delta, baseAuditId }: { delta: number; baseAuditId: number | null }) {
  return (
    <Tag type={scoreTagType(delta)}>
      Score {delta > 0 ? '+' : ''}
      {delta} (auditoria #{baseAuditId})
    </Tag>
  );
}

function NovosAchados({ novos }: { novos: Comparacao['newFindings'] }) {
  return (
    <ul style={{ margin: 0, padding: 0, listStyle: 'none' }}>
      {novos.slice(0, MAX_NEW_FINDINGS_SHOWN).map((f) => (
        <li key={f.id} className="sentinel-linha-hover" style={{ display: 'flex', gap: 12, alignItems: 'center', padding: '8px 0', borderTop: '1px solid var(--s-border)' }}>
          <RiskBadge severity={f.severity} />
          <span style={{ fontSize: 14 }}>{f.title}</span>
        </li>
      ))}
      {novos.length > MAX_NEW_FINDINGS_SHOWN && (
        <li style={{ padding: '8px 0', borderTop: '1px solid var(--s-border)', fontSize: 13, color: 'var(--s-text-3)' }}>…e mais {novos.length - MAX_NEW_FINDINGS_SHOWN}</li>
      )}
    </ul>
  );
}

function ComparacaoPronta({ data, auditId }: { data: Comparacao; auditId: number }) {
  const navigate = useNavigate();
  const temNovos = data.newFindings.length > 0;
  return (
    <>
      <div style={{ display: 'flex', gap: '24px 56px', alignItems: 'flex-end', marginBottom: 20, flexWrap: 'wrap' }}>
        <Stat value={data.newFindings.length} label="novos" color={temNovos ? 'var(--s-danger-text)' : 'var(--s-success-text)'} />
        <Stat value={data.resolvedFindings.length} label="corrigidos" color="var(--s-success-text)" />
        <Stat value={data.persistingCount} label="continuam" />
        {data.scoreDelta !== null && <ScoreDelta delta={data.scoreDelta} baseAuditId={data.baseAuditId} />}
        {temNovos && (
          <Button kind="tertiary" size="sm" onClick={() => void navigate(`/findings?auditId=${auditId}&onlyNew=1`)}>
            Ver só os novos
          </Button>
        )}
      </div>
      {temNovos && <NovosAchados novos={data.newFindings} />}
    </>
  );
}

function ErroDaComparacao({ error }: { error: unknown }) {
  // Sem isto, a API fora deixava o esqueleto girando para sempre.
  return <InlineNotification role="alert" kind="error" title="Não foi possível carregar a comparação" subtitle={error instanceof Error ? error.message : 'Erro desconhecido'} hideCloseButton />;
}

function Corpo({ auditId }: { auditId: number }) {
  const { data, isLoading, error } = useDiff(auditId);
  if (error && !data) return <ErroDaComparacao error={error} />;
  if (isLoading || !data) return <SkeletonText lineCount={3} />;
  if (!data.hasBaseline) {
    return <p style={{ margin: 0, color: 'var(--s-text-3)' }}>Esta é a primeira auditoria concluída desta branch: ainda não há com o que comparar.</p>;
  }
  return <ComparacaoPronta data={data} auditId={auditId} />;
}

/** O que mudou desde a auditoria anterior: novos, corrigidos e variação do score. */
export function DiffSummary({ auditId }: { auditId: number }) {
  return (
    <PageSection id="mudou" title="O que mudou desde a auditoria anterior">
      <Corpo auditId={auditId} />
    </PageSection>
  );
}
