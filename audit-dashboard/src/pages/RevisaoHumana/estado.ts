import type { Decisoes } from './revisao';

/** PROTÓTIPO: guarda só no navegador (localStorage protegido) e oferece exportação; a fonte de verdade continua sendo o .md. */
const CHAVE = 'sentinel.revisao-humana.v2';

export type TipoDecisao = 'aprovado' | 'rejeitado' | 'registrado';

export interface IDecisaoPedido {
  tipo: TipoDecisao;
  nota: string;
  em: string;
}

interface IGuardado {
  decisoes: Decisoes;
  pedidos: Record<string, IDecisaoPedido>;
  /** Nome de quem confere; sem ele a marcação fica só no navegador */
  revisor: string;
}

const VAZIO: IGuardado = { decisoes: {}, pedidos: {}, revisor: '' };
const TIPOS: TipoDecisao[] = ['aprovado', 'rejeitado', 'registrado'];

function ehObjeto(valor: unknown): valor is Record<string, unknown> {
  return typeof valor === 'object' && valor !== null;
}

function lerDecisoes(bruto: unknown): Decisoes {
  const decisoes: Decisoes = {};
  if (!ehObjeto(bruto)) return decisoes;
  for (const [chave, veredito] of Object.entries(bruto)) {
    if (veredito === 'VP' || veredito === 'FP' || veredito === '?') decisoes[Number(chave)] = veredito;
  }
  return decisoes;
}

function ehDecisaoPedido(valor: unknown): valor is IDecisaoPedido {
  if (!ehObjeto(valor)) return false;
  const tipoValido = TIPOS.includes(valor.tipo as TipoDecisao);
  const textosValidos = typeof valor.nota === 'string' && typeof valor.em === 'string';
  return tipoValido && textosValidos;
}

function lerPedidos(bruto: unknown): Record<string, IDecisaoPedido> {
  const pedidos: Record<string, IDecisaoPedido> = {};
  if (!ehObjeto(bruto)) return pedidos;
  for (const [chave, decisao] of Object.entries(bruto)) {
    if (ehDecisaoPedido(decisao)) pedidos[chave] = { tipo: decisao.tipo, nota: decisao.nota, em: decisao.em };
  }
  return pedidos;
}

export function ler(): IGuardado {
  try {
    const texto = window.localStorage.getItem(CHAVE);
    if (!texto) return VAZIO;
    const guardado: unknown = JSON.parse(texto);
    if (!ehObjeto(guardado)) return VAZIO;
    const revisor = typeof guardado.revisor === 'string' ? guardado.revisor : '';
    return { decisoes: lerDecisoes(guardado.decisoes), pedidos: lerPedidos(guardado.pedidos), revisor };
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
