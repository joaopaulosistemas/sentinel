import { describe, expect, it } from 'vitest';
import { sortear } from './sorteio';

const itens = Array.from({ length: 100 }, (_, i) => i + 1);

describe('sortear', () => {
  it('a mesma semente dá sempre a mesma amostra, sem repetir e na ordem da lista', () => {
    const a = sortear(itens, 20, 5202);
    expect(sortear(itens, 20, 5202)).toEqual(a);
    expect(new Set(a).size).toBe(20);
    expect(a).toEqual([...a].sort((x, y) => x - y));
  });
  it('sementes diferentes dão amostras diferentes', () => {
    expect(sortear(itens, 20, 1)).not.toEqual(sortear(itens, 20, 2));
  });
  it('n maior que a lista devolve tudo; n zero ou negativo devolve nada; lista vazia não quebra', () => {
    expect(sortear([1, 2, 3], 10, 7)).toEqual([1, 2, 3]);
    expect(sortear(itens, 0, 7)).toEqual([]);
    expect(sortear(itens, -3, 7)).toEqual([]);
    expect(sortear([], 5, 7)).toEqual([]);
  });
  it('não altera a lista original', () => {
    const copia = [...itens];
    sortear(itens, 20, 9);
    expect(itens).toEqual(copia);
  });
});
