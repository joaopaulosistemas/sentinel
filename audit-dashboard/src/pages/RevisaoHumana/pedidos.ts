import type { IRuleQuality, IRuleVerdictSummary } from '../../types';
import type { IIntervencao } from './revisao';

/*
 * PROTÓTIPO · Pedidos de intervenção: a entidade única da Mesa. Cada fonte (enxame, ciclo, auditorias, operação)
 * vira pedidos com o mesmo formato; a fila só lê e ordena. A Mesa não grava nas fontes: mostra o comando pronto e baixa o arquivo de decisões.
 */
export type Origem = 'enxame' | 'ciclo' | 'auditoria' | 'operacao';

export const ORIGENS: Record<Origem, string> = { enxame: 'Enxame', ciclo: 'Ciclo e specs', auditoria: 'Auditorias', operacao: 'Operação' };

export interface IPedido {
  id: string;
  origem: Origem;
  tipo: string;
  titulo: string;
  detalhe: string;
  /** Para o trabalho inteiro de uma fonte até alguém decidir */
  bloqueante: boolean;
  impacto: string;
  /** Horas esperando; null quando a fonte não registra a data */
  idadeH: number | null;
  alertas: string[];
  /** Comandos que o enxame entende; o rejeitar recebe o motivo */
  comandos?: { aprovar: string; rejeitar: (motivo: string) => string };
  /** Dado ilustrativo, marcado como tal na tela e fora do arquivo de decisões */
  exemplo?: boolean;
  /** Pedido que se resolve na aba de amostragem, não por decisão avulsa */
  abaDeTrabalho?: 'amostra';
}

interface IPropostaEnxame {
  id: string;
  titulo: string;
  area: string;
  onda: number;
  entrouEm: string;
  testes: string;
  semNumero: number;
  naoVerificado: boolean;
  conflitos: string[];
  segundaLeitura: string;
}
export interface IDadosEnxame {
  geradoEm: string;
  onda: number;
  stage: IPropostaEnxame[];
  melhorias: { id: string; titulo: string; evidencia: string }[];
}

const horas = (de: string, ate: string) => Math.max(0, Math.round((Date.parse(ate) - Date.parse(de)) / 36e5));

export function pedidosDoEnxame(d: IDadosEnxame | null): IPedido[] {
  if (!d) return [];
  const propostas: IPedido[] = d.stage.map((p) => ({
    id: p.id,
    origem: 'enxame',
    tipo: 'Aprovar proposta',
    titulo: `${p.id} · ${p.titulo}`,
    detalhe: `Onda ${p.onda}. Testes que passaram: ${p.testes}.`,
    bloqueante: false,
    impacto: `Área ${p.area}`,
    idadeH: horas(p.entrouEm, d.geradoEm),
    alertas: [
      ...(p.semNumero > 0 ? [`${p.semNumero} métricas sem número`] : []),
      ...(p.naoVerificado ? ['Há itens declarados como não verificados'] : []),
      ...p.conflitos.map((c) => `Conflita com ${c}`),
      ...(p.segundaLeitura !== 'nao-precisa' ? ['Pede segunda leitura'] : []),
    ],
    comandos: { aprovar: `python -m enxame aprovar ${p.id}`, rejeitar: (m) => `python -m enxame rejeitar ${p.id} --motivo "${m.replace(/"/g, "'")}"` },
  }));
  const melhorias: IPedido[] = d.melhorias.map((m) => ({
    id: m.id,
    origem: 'enxame',
    tipo: 'Aprovar melhoria do enxame',
    titulo: `${m.id} · ${m.titulo}`,
    detalhe: m.evidencia,
    bloqueante: false,
    impacto: 'Processo do enxame',
    idadeH: null,
    alertas: [],
    comandos: { aprovar: `python -m enxame melhoria aprovar ${m.id}`, rejeitar: () => `python -m enxame melhoria rejeitar ${m.id}` },
  }));
  return [...propostas, ...melhorias];
}

function detalheConferido(v: IRuleVerdictSummary | undefined): string {
  const decididos = v ? v.truePositive + v.falsePositive : 0;
  return v && decididos > 0 ? ` Já conferido por pessoas: ${v.falsePositive} de ${decididos} não procedem (${Math.round(v.falsePositiveRate * 100)}%).` : '';
}

/** Pedidos de auditorias: uma conferência por regra que o Ranking marca como "Revisar" (taxa de falso positivo do time acima do limite). */
export function pedidosDeAuditorias(regras: IRuleQuality[] | undefined, vereditos: IRuleVerdictSummary[] = []): IPedido[] {
  const conferidos = new Map(vereditos.map((v) => [v.ruleId, v] as const));
  return (regras ?? [])
    .filter((r) => r.needsReview)
    .map((r) => ({
      id: `fp-${r.ruleId}`,
      origem: 'auditoria' as const,
      tipo: 'Conferir amostra de falso positivo',
      titulo: `Conferir a amostra da regra ${r.ruleId}`,
      detalhe: `O time marcou ${r.falsePositive} de ${r.total} achados desta regra como falso positivo (${Math.round(r.falsePositiveRate * 100)}%), acima do limite que a põe em "Revisar" no Ranking. Confira uma amostra para saber se a regra erra ou se o time marcou demais.${detalheConferido(conferidos.get(r.ruleId))}`,
      bloqueante: false,
      impacto: 'PLACAR eixos 2 e 10',
      idadeH: null,
      alertas: [],
      abaDeTrabalho: 'amostra' as const,
    }));
}

const ORIGEM_DA_CATEGORIA = { amostragem: 'auditoria', autorizacao: 'ciclo', decisao: 'ciclo', operacao: 'operacao' } as const;
const BLOQUEANTES = new Set(['alerta-volta-51']);

function pedidosDoCatalogo(itens: IIntervencao[]): IPedido[] {
  return itens.map((i) => ({
    id: i.id,
    origem: ORIGEM_DA_CATEGORIA[i.categoria],
    tipo: i.categoria === 'autorizacao' ? 'Autorizar' : i.categoria === 'decisao' ? 'Decidir' : i.categoria === 'amostragem' ? 'Conferir achados' : 'Executar',
    titulo: i.titulo,
    detalhe: `${i.porque} Origem: ${i.origem}.`,
    bloqueante: BLOQUEANTES.has(i.id),
    impacto: i.bloqueia,
    idadeH: null,
    alertas: [],
    abaDeTrabalho: i.id === 'amostra-60' ? 'amostra' : undefined,
  }));
}

/** Bloqueantes primeiro; depois quem espera há mais tempo (sem data, por último); desempate pelo id. */
export function ordenar(pedidos: IPedido[]): IPedido[] {
  return [...pedidos].sort((a, b) => Number(b.bloqueante) - Number(a.bloqueante) || (b.idadeH ?? -1) - (a.idadeH ?? -1) || a.id.localeCompare(b.id));
}

export function construirPedidos(enxame: IDadosEnxame | null, catalogo: IIntervencao[], regras?: IRuleQuality[], vereditos?: IRuleVerdictSummary[]): IPedido[] {
  return ordenar([...pedidosDoEnxame(enxame), ...pedidosDeAuditorias(regras, vereditos), ...pedidosDoCatalogo(catalogo)]);
}

const HORAS_POR_DIA = 24;
const LIMITE_EM_HORAS = 2 * HORAS_POR_DIA;

export function textoIdade(horas: number | null): string {
  if (horas === null) return 'sem data';
  if (horas < 1) return 'menos de 1 h';
  if (horas < LIMITE_EM_HORAS) return `${horas} h`;
  return `${Math.round(horas / HORAS_POR_DIA)} dias`;
}
