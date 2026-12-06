import { useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { ClaudeReviewSummary } from '../../components/ClaudeReviewSummary';
import { PageShell } from '../../components/PageShell';
import { ReauditPanel } from '../../components/ReauditPanel';
import { useAudit } from '../../hooks/useAuditRuns';
import { useSystems } from '../../hooks/useSystems';
import type { IAuditRunResponse, ISystemSummaryResponse } from '../../types';
import { findingsCrumbs } from './findingsRows';
import { FindingsTab } from './FindingsTab';
import { abaPanelId, abaTabId, PageHeading, TabBar, type AbaId } from './FindingsParts';
import { useFindingFilters } from './useFindingsPage';

/** Sistema da auditoria aberta: pelo id, ou pelo nome quando a resposta ainda não traz o id. */
function findAuditSystemId(audit: IAuditRunResponse | undefined, systems: ISystemSummaryResponse[]): number | undefined {
  return audit?.systemId ?? systems.find((s) => s.name === audit?.systemName)?.id;
}

/** Sistema em foco: o da auditoria aberta (vindo de "Ver todos os achados") ou o escolhido no filtro. */
interface IFocusedSystemInput {
  auditMode: boolean;
  audit: IAuditRunResponse | undefined;
  systems: ISystemSummaryResponse[] | undefined;
  filterSystemId: number | undefined;
}

function useFocusedSystem({ auditMode, audit, systems, filterSystemId }: IFocusedSystemInput) {
  const auditSystemId = auditMode ? findAuditSystemId(audit, systems ?? []) : undefined;
  return { auditSystemId, activeSystemId: auditMode ? auditSystemId : filterSystemId };
}

const initialAba = (params: URLSearchParams): AbaId => (params.get('aba') === 'reauditoria' ? 'reauditoria' : 'achados');

/**
 * Achados. Sem auditoria na URL, mostra os de todos os sistemas (última auditoria concluída de cada um) e deixa
 * filtrar por sistema; com `?auditId=`, mostra os daquela auditoria.
 */
export function FindingsPage() {
  const [searchParams] = useSearchParams();
  const auditId = Number(searchParams.get('auditId') ?? '0');
  const auditMode = auditId > 0;
  const filters = useFindingFilters(searchParams);
  const [aba, setAba] = useState<AbaId>(() => initialAba(searchParams));
  const { data: systems } = useSystems();
  const { data: audit } = useAudit(auditId);

  // As três abas partem do sistema em foco, então quem escolheu o sistema não precisa escolher de novo.
  const { auditSystemId, activeSystemId } = useFocusedSystem({ auditMode, audit, systems, filterSystemId: filters.systemId });
  const panelProps = { systems: systems ?? [], initialSystemId: activeSystemId };
  const panelKey = activeSystemId ?? 'sem-sistema';

  return (
    <PageShell crumbs={findingsCrumbs({ auditMode, audit, auditId })}>
      <PageHeading auditMode={auditMode} auditId={auditId} systemName={audit?.systemName} />
      <TabBar aba={aba} onSelect={setAba} />
      <div role="tabpanel" id={abaPanelId(aba)} aria-labelledby={abaTabId(aba)} style={{ display: 'flex', flexDirection: 'column', gap: 24, minWidth: 0 }}>
        {aba === 'revisao' && <ClaudeReviewSummary key={panelKey} system={(systems ?? []).find((s) => s.id === panelProps.initialSystemId) ?? (systems ?? [])[0]} />}
        {aba === 'reauditoria' && <ReauditPanel key={panelKey} {...panelProps} />}
        {aba === 'achados' && (
          <FindingsTab
            auditMode={auditMode}
            auditId={auditId}
            audit={audit}
            systems={systems}
            filters={filters}
            auditSystemId={auditSystemId}
            activeSystemId={activeSystemId}
          />
        )}
      </div>
    </PageShell>
  );
}
