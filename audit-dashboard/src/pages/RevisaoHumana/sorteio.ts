/** Gerador pseudoaleatório pequeno e determinístico (mulberry32): a mesma semente dá sempre a mesma sequência. */
function gerador(semente: number): () => number {
  let a = semente >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** Sorteia até n itens sem repetir, de forma reprodutível: a mesma lista e a mesma semente dão a mesma amostra, na ordem original da lista. */
export function sortear<T>(itens: readonly T[], n: number, semente: number): T[] {
  const posicoes = itens.map((_, i) => i);
  const aleatorio = gerador(semente);
  for (let i = posicoes.length - 1; i > 0; i--) {
    const j = Math.floor(aleatorio() * (i + 1));
    [posicoes[i], posicoes[j]] = [posicoes[j], posicoes[i]];
  }
  return posicoes.slice(0, Math.max(0, n)).sort((x, y) => x - y).map((i) => itens[i]);
}
