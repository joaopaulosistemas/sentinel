import type { Decisoes } from './revisao';

/** PROTÓTIPO: guarda só no navegador (localStorage protegido) e oferece exportação; a fonte de verdade continua sendo o .md. */
const CHAVE = 'sentinel.revisao-humana.v2';

export type TipoDecisao = 'aprovado' | 'rejeitado' | 'registrado';

export interface IDecisaoPedido {
  tipo: TipoDecisao;
  nota: string;
  em: string;
}

export interface IGuardado {
  decisoes: Decisoes;
  pedidos: Record<string, IDecisaoPedido>;
  /** Nome de quem confere; sem ele a marcação fica só no navegador */
  revisor: string;
}

const VAZIO: IGuardado = { decisoes: {}, pedidos: {}, revisor: '' };
const TIPOS: TipoDecisao[] = ['aprovado', 'rejeitado', 'registrado'];

export function ler(): IGuardado {
  try {
    const bruto = window.localStorage.getItem(CHAVE);
    if (!bruto) return VAZIO;
    const v: unknown = JSON.parse(bruto);
    if (typeof v !== 'object' || v === null) return VAZIO;
    const o = v as { decisoes?: unknown; pedidos?: unknown };
    const decisoes: Decisoes = {};
    if (typeof o.decisoes === 'object' && o.decisoes !== null) {
      for (const [k, val] of Object.entries(o.decisoes as Record<string, unknown>)) {
        if (val === 'VP' || val === 'FP' || val === '?') decisoes[Number(k)] = val;
      }
    }
    const pedidos: Record<string, IDecisaoPedido> = {};
    if (typeof o.pedidos === 'object' && o.pedidos !== null) {
      for (const [k, val] of Object.entries(o.pedidos as Record<string, unknown>)) {
        const d = val as Partial<IDecisaoPedido> | null;
        if (d && TIPOS.includes(d.tipo as TipoDecisao) && typeof d.nota === 'string' && typeof d.em === 'string') pedidos[k] = { tipo: d.tipo as TipoDecisao, nota: d.nota, em: d.em };
      }
    }
    const revisor = typeof (o as { revisor?: unknown }).revisor === 'string' ? (o as { revisor: string }).revisor : '';
    return { decisoes, pedidos, revisor };
  } catch {
    return VAZIO;
  }
}

export function gravar(valor: IGuardado): void {
  try {
    window.localStorage.setItem(CHAVE, JSON.stringify(valor));
  } catch {
    /* sem armazenamento: a tela segue funcionando em memória e a exportação continua valendo */
  }
}
