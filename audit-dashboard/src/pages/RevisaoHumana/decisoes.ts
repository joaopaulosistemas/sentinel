import type { IDecisaoPedido } from './estado';
import type { IPedido, Origem } from './pedidos';

interface IDecisaoArquivo {
  id: string;
  origem: Origem;
  tipo: IDecisaoPedido['tipo'];
  nota: string;
  em: string;
  /** Comando pronto para o enxame; ausente em decisões do ciclo, das auditorias e da operação */
  comando?: string;
}

interface IArquivoDecisoes {
  versao: 1;
  geradoEm: string;
  decisoes: IDecisaoArquivo[];
}

export const NOME_ARQUIVO_DECISOES = 'decisoes-humanas.json';

/** Monta o conteúdo de docs/evolucao/decisoes-humanas.json: só decisões de pedidos reais, mais antigas primeiro. */
export function construirArquivoDecisoes(pedidos: IPedido[], decididos: Record<string, IDecisaoPedido>, agora: Date): IArquivoDecisoes {
  const decisoes: IDecisaoArquivo[] = [];
  for (const [id, decisao] of Object.entries(decididos)) {
    const pedido = pedidos.find((candidato) => candidato.id === id);
    if (!pedido || pedido.exemplo === true) continue;
    const comando = pedido.comandos && decisao.tipo !== 'registrado' ? (decisao.tipo === 'aprovado' ? pedido.comandos.aprovar : pedido.comandos.rejeitar(decisao.nota)) : undefined;
    decisoes.push({ id, origem: pedido.origem, tipo: decisao.tipo, nota: decisao.nota, em: decisao.em, ...(comando ? { comando } : {}) });
  }
  decisoes.sort((primeira, segunda) => primeira.em.localeCompare(segunda.em) || primeira.id.localeCompare(segunda.id));
  return { versao: 1, geradoEm: agora.toISOString(), decisoes };
}

export function textoArquivoDecisoes(arquivo: IArquivoDecisoes): string {
  return `${JSON.stringify(arquivo, null, 2)}\n`;
}
