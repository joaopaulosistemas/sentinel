import { mono } from '../Claude/ClaudeParts';
import type { IRuleQuality, IRuleVerdictSummary } from '../../types';

export interface ILinhaVeredito {
  ruleId: string;
  procede: number;
  naoProcede: number;
  duvida: number;
  /** Falso positivo conferido: não procede sobre (procede + não procede); null quando só houve dúvida */
  taxaConferida: number | null;
  /** Falso positivo marcado pelo time (supressões) para a mesma regra; null quando a regra não está no Ranking */
  taxaDoTime: number | null;
}

/** Junta o que as pessoas conferiram com o que o time marcou; a regra com maior taxa conferida primeiro. */
export function linhasDeVereditos(vereditos: IRuleVerdictSummary[], regras: IRuleQuality[] | undefined): ILinhaVeredito[] {
  const doTime = new Map((regras ?? []).map((r) => [r.ruleId, r.falsePositiveRate] as const));
  return vereditos
    .map((v) => ({
      ruleId: v.ruleId,
      procede: v.truePositive,
      naoProcede: v.falsePositive,
      duvida: v.unsure,
      taxaConferida: v.truePositive + v.falsePositive > 0 ? v.falsePositive / (v.truePositive + v.falsePositive) : null,
      taxaDoTime: doTime.get(v.ruleId) ?? null,
    }))
    .sort((a, b) => (b.taxaConferida ?? -1) - (a.taxaConferida ?? -1) || a.ruleId.localeCompare(b.ruleId));
}

const pct = (x: number | null) => (x === null ? '—' : `${Math.round(x * 100)}%`);

interface IVereditosProps {
  vereditos: IRuleVerdictSummary[] | undefined;
  regras: IRuleQuality[] | undefined;
  carregando: boolean;
  erro: boolean;
}

export function Vereditos({ vereditos, regras, carregando, erro }: IVereditosProps) {
  if (carregando) return <div role="status" style={{ fontSize: 14, color: 'var(--s-text-3)', padding: '16px 0' }}>Carregando os vereditos…</div>;
  if (erro || !Array.isArray(vereditos)) {
    return <div role="alert" style={{ fontSize: 14, color: 'var(--s-danger-text)', padding: '16px 0' }}>Não consegui ler os vereditos do servidor. Tente de novo em instantes.</div>;
  }
  const linhas = linhasDeVereditos(vereditos, regras);
  if (linhas.length === 0) {
    return <div style={{ fontSize: 14, color: 'var(--s-text-3)', padding: '16px 0' }}>Nenhum veredito gravado ainda. Na aba Revisão por amostragem, informe o seu nome e marque os achados: cada marcação vem para cá.</div>;
  }
  return (
    <div style={{ overflowX: 'auto' }}>
      <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: 13 }}>
        <caption style={{ textAlign: 'left', fontSize: 12, color: 'var(--s-text-3)', paddingBottom: 6 }}>
          O que as pessoas conferiram, por regra. A taxa conferida ignora as dúvidas; a taxa do time vem das supressões do Ranking.
        </caption>
        <thead>
          <tr style={{ background: 'var(--s-header-row)', textAlign: 'left' }}>
            {['Regra', 'Procede', 'Não procede', 'Dúvida', 'FP conferido', 'FP marcado pelo time'].map((h) => (
              <th key={h} scope="col" style={{ padding: '8px 10px', fontWeight: 600 }}>{h}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {linhas.map((l) => (
            <tr key={l.ruleId} style={{ borderBottom: '1px solid var(--s-border)' }}>
              <th scope="row" style={{ padding: '8px 10px', fontWeight: 400, textAlign: 'left' }}><code style={{ fontFamily: mono }}>{l.ruleId}</code></th>
              <td style={{ padding: '8px 10px' }}>{l.procede}</td>
              <td style={{ padding: '8px 10px' }}>{l.naoProcede}</td>
              <td style={{ padding: '8px 10px' }}>{l.duvida}</td>
              <td style={{ padding: '8px 10px' }}>{pct(l.taxaConferida)}</td>
              <td style={{ padding: '8px 10px' }}>{pct(l.taxaDoTime)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
