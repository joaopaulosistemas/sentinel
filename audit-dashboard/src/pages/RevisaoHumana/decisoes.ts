import type { IDecisaoPedido } from './estado';
import type { IPedido, Origem } from './pedidos';

export interface IDecisaoArquivo {
  id: string;
  origem: Origem;
  tipo: IDecisaoPedido['tipo'];
  nota: string;
  em: string;
  /** Comando pronto para o enxame; ausente em decisões do ciclo, das auditorias e da operação */
  comando?: string;
}

export interface IArquivoDecisoes {
  versao: 1;
  geradoEm: string;
  decisoes: IDecisaoArquivo[];
}

export const NOME_ARQUIVO_DECISOES = 'decisoes-humanas.json';

/** Monta o conteúdo de docs/evolucao/decisoes-humanas.json: só decisões de pedidos reais, mais antigas primeiro. */
export function construirArquivoDecisoes(pedidos: IPedido[], decididos: Record<string, IDecisaoPedido>, agora: Date): IArquivoDecisoes {
  const decisoes: IDecisaoArquivo[] = [];
  for (const [id, d] of Object.entries(decididos)) {
    const p = pedidos.find((x) => x.id === id);
    if (!p || p.exemplo === true) continue;
    const comando = p.comandos && d.tipo !== 'registrado' ? (d.tipo === 'aprovado' ? p.comandos.aprovar : p.comandos.rejeitar(d.nota)) : undefined;
    decisoes.push({ id, origem: p.origem, tipo: d.tipo, nota: d.nota, em: d.em, ...(comando ? { comando } : {}) });
  }
  decisoes.sort((a, b) => a.em.localeCompare(b.em) || a.id.localeCompare(b.id));
  return { versao: 1, geradoEm: agora.toISOString(), decisoes };
}

export function textoArquivoDecisoes(arquivo: IArquivoDecisoes): string {
  return `${JSON.stringify(arquivo, null, 2)}\n`;
}
