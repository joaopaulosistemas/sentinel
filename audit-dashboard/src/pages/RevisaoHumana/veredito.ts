import type { IHumanVerdictRequest } from '../../types';
import type { ILinha, Veredito } from './revisao';

const TIPO = { VP: 'TRUE_POSITIVE', FP: 'FALSE_POSITIVE', '?': 'UNSURE' } as const;
const URL_DO_ACHADO = /\/blob\/[^/]+\/(.+)#L(\d+)$/;

/** Identifica o veredito de uma pessoa sobre um achado (a chave do DELETE); null se faltar revisor ou o link não der arquivo e linha. */
export function chaveDoVeredito(linha: ILinha, revisor: string): Pick<IHumanVerdictRequest, 'ruleId' | 'filePath' | 'lineNumber' | 'reviewer'> | null {
  const nome = revisor.trim();
  const achado = URL_DO_ACHADO.exec(linha.url);
  if (nome === '' || !achado) return null;
  return { ruleId: linha.regra, filePath: `${linha.repo}/${achado[1]}`, lineNumber: Number(achado[2]), reviewer: nome };
}

/** Corpo do PUT /api/v1/reviews/verdicts para uma linha da amostra; null se faltar revisor ou o link do achado não der arquivo e linha. */
export function corpoDoVeredito(linha: ILinha, revisor: string, v: Veredito): IHumanVerdictRequest | null {
  const chave = chaveDoVeredito(linha, revisor);
  return chave ? { ...chave, verdict: TIPO[v] } : null;
}
