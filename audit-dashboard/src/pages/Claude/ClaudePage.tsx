import type { KeyboardEvent } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import type { ISystemSummaryResponse } from '../../types';
import { AbaBotao, proximaAbaDe } from '../../components/AbaBotao';
import { McpAdjustPanel, McpConnectPanel } from '../../components/McpPanel';
import { PageShell } from '../../components/PageShell';
import { useClaudeSystems, useDecisions } from '../../hooks/useClaudeArea';
import { useSystems } from '../../hooks/useSystems';
import { ClaudeActivity } from './ClaudeActivity';
import { ClaudeDecisions } from './ClaudeDecisions';
import { ClaudeOverview } from './ClaudeOverview';
import { SystemPicker, emptyStyle } from './ClaudeParts';

const ABAS = [
  { id: 'visao', nome: 'Visão geral' },
  { id: 'conectar', nome: 'Conectar' },
  { id: 'decisoes', nome: 'Decisões' },
  { id: 'atividade', nome: 'Atividade' },
  { id: 'permissoes', nome: 'Permissões' },
] as const;

type AbaId = (typeof ABAS)[number]['id'];

const isAba = (v: string | null): v is AbaId => ABAS.some((a) => a.id === v);

function abaDaUrl(valor: string | null): AbaId {
  return isAba(valor) ? valor : 'visao';
}

const ABA_IDS = ABAS.map((aba) => aba.id);

const abaTabId = (id: AbaId) => `claude-aba-${id}`;
const abaPanelId = (id: AbaId) => `claude-painel-aba-${id}`;

function TabBar({ aba, decisions, onSelect }: { aba: AbaId; decisions: number; onSelect: (id: AbaId) => void }) {
  const onKeyDown = (e: KeyboardEvent<HTMLButtonElement>, atual: AbaId) => {
    const destino = proximaAbaDe(ABA_IDS, atual, e.key);
    if (!destino) return;
    e.preventDefault();
    onSelect(destino);
    document.getElementById(abaTabId(destino))?.focus();
  };
  return (
    <div role="tablist" aria-label="Seções do Claude (MCP)" style={{ display: 'flex', borderBottom: '1px solid var(--s-border-subtle)', flexWrap: 'wrap' }}>
      {ABAS.map((item) => (
        <AbaBotao key={item.id} tabId={abaTabId(item.id)} panelId={abaPanelId(item.id)} ativa={item.id === aba} onSelect={() => onSelect(item.id)} onKeyDown={(e) => onKeyDown(e, item.id)}>
          {item.nome}
          {item.id === 'decisoes' && decisions > 0 && <span aria-label={`${decisions} esperando`}> ({decisions})</span>}
        </AbaBotao>
      ))}
    </div>
  );
}

/** Abas que mexem na configuração de um sistema: Conectar (chave e registro) e Permissões (o que o Claude pode ver). */
function PainelDoSistema({ aba, system, systems, onPick }: { aba: AbaId; system: ISystemSummaryResponse | undefined; systems: ISystemSummaryResponse[]; onPick: (id: number) => void }) {
  if (!system) return <div style={emptyStyle}>Nenhum sistema cadastrado. Cadastre um em Sistemas para conectar o Claude.</div>;
  return (
    <>
      <SystemPicker systems={systems} value={system.id} onChange={onPick} />
      {aba === 'conectar' ? <McpConnectPanel key={system.id} system={system} /> : <McpAdjustPanel key={system.id} system={system} />}
      {aba === 'permissoes' && (
        <p style={{ margin: 0, fontSize: 13, color: 'var(--s-text-3)' }}>
          Gerar uma chave nova ou revogar a atual: <Link to={`/claude?aba=conectar&systemId=${system.id}`}>aba Conectar</Link>.
        </p>
      )}
    </>
  );
}

/**
 * Área Claude (MCP): tudo sobre o Claude Code consultando o Sentinel em um lugar só, na ordem em que se usa:
 * ver a situação, conectar um sistema, decidir o que o Claude deixou esperando, acompanhar a atividade e ajustar as permissões.
 */
export function ClaudePage() {
  const [params, setParams] = useSearchParams();
  const aba = abaDaUrl(params.get('aba'));
  const { data: systems = [] } = useSystems();
  const { rows, loading } = useClaudeSystems();
  const decisions = useDecisions();
  const requested = Number(params.get('systemId') ?? '0');
  const system = systems.find((s) => s.id === requested) ?? systems[0];

  const setParam = (chave: string, valor: string) => {
    const nextParams = new URLSearchParams(params);
    nextParams.set(chave, valor);
    setParams(nextParams);
  };

  return (
    <PageShell crumbs={[{ label: 'Início', to: '/' }, { label: 'Claude (MCP)' }]}>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
        <h1 style={{ margin: 0, fontSize: 26, fontWeight: 400 }}>Claude (MCP)</h1>
        <span style={{ color: 'var(--s-text-3)' }}>
          Deixe o Claude Code consultar suas auditorias, sugerir melhorias e pedir ações, sempre com a sua aprovação. A nota continua sendo calculada só
          pelo motor de regras.
        </span>
      </div>
      <TabBar aba={aba} decisions={decisions.waiting} onSelect={(next) => setParam('aba', next)} />
      <div role="tabpanel" id={abaPanelId(aba)} aria-labelledby={abaTabId(aba)} style={{ display: 'grid', gap: 16 }}>
        {aba === 'visao' && <ClaudeOverview rows={rows} decisions={decisions.waiting} loading={loading} />}
        {aba === 'decisoes' && <ClaudeDecisions items={decisions.items} loading={decisions.loading} systems={systems} initialSystemId={system?.id} />}
        {aba === 'atividade' && <ClaudeActivity rows={rows} />}
        {(aba === 'conectar' || aba === 'permissoes') && <PainelDoSistema aba={aba} system={system} systems={systems} onPick={(id) => setParam('systemId', String(id))} />}
      </div>
    </PageShell>
  );
}
