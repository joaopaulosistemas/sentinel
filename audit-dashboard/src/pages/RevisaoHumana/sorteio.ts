/** Gerador pseudoaleatório pequeno e determinístico (mulberry32): a mesma semente dá sempre a mesma sequência. */
function gerador(semente: number): () => number {
  let estado = semente >>> 0;
  return () => {
    estado = (estado + 0x6d2b79f5) >>> 0;
    let misto = estado;
    misto = Math.imul(misto ^ (misto >>> 15), misto | 1);
    misto ^= misto + Math.imul(misto ^ (misto >>> 7), misto | 61);
    return ((misto ^ (misto >>> 14)) >>> 0) / 4294967296;
  };
}

/** Sorteia até n itens sem repetir, de forma reprodutível: a mesma lista e a mesma semente dão a mesma amostra, na ordem original da lista. */
export function sortear<T>(itens: readonly T[], n: number, semente: number): T[] {
  const posicoes = itens.map((_, posicao) => posicao);
  const aleatorio = gerador(semente);
  for (let atual = posicoes.length - 1; atual > 0; atual--) {
    const sorteada = Math.floor(aleatorio() * (atual + 1));
    [posicoes[atual], posicoes[sorteada]] = [posicoes[sorteada], posicoes[atual]];
  }
  return posicoes.slice(0, Math.max(0, n)).sort((primeira, segunda) => primeira - segunda).map((posicao) => itens[posicao]);
}
