import type { IHumanVerdictRequest } from '../../types';
import type { ILinha, Veredito } from './revisao';

const TIPO = { VP: 'TRUE_POSITIVE', FP: 'FALSE_POSITIVE', '?': 'UNSURE' } as const;
const URL_DO_ACHADO = /\/blob\/[^/]+\/(.+)#L(\d+)$/;

/** Corpo do PUT /api/v1/reviews/verdicts para uma linha da amostra; null se faltar revisor ou o link do achado não der arquivo e linha. */
export function corpoDoVeredito(linha: ILinha, revisor: string, v: Veredito): IHumanVerdictRequest | null {
  const nome = revisor.trim();
  const m = URL_DO_ACHADO.exec(linha.url);
  if (nome === '' || !m) return null;
  return { ruleId: linha.regra, filePath: `${linha.repo}/${m[1]}`, lineNumber: Number(m[2]), reviewer: nome, verdict: TIPO[v] };
}
