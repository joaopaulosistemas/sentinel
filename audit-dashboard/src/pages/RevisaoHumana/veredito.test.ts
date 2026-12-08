import { describe, expect, it } from 'vitest';
import type { ILinha } from './revisao';
import { chaveDoVeredito, corpoDoVeredito } from './veredito';

const linha: ILinha = {
  id: 1, rodada: 'r', repo: 'acme/loja', regra: 'sentinel-sql-injection', severidade: 'HIGH', local: 'UserDao.java:42',
  url: 'https://github.com/acme/loja/blob/13db1fc/src/main/java/app/UserDao.java#L42', agente: 'VP', humano: '',
};

describe('corpoDoVeredito', () => {
  it('monta regra, repositório/caminho, linha e o tipo do veredito', () => {
    expect(corpoDoVeredito(linha, ' maria ', 'FP')).toEqual({
      ruleId: 'sentinel-sql-injection', filePath: 'acme/loja/src/main/java/app/UserDao.java', lineNumber: 42, reviewer: 'maria', verdict: 'FALSE_POSITIVE',
    });
    expect(corpoDoVeredito(linha, 'maria', 'VP')?.verdict).toBe('TRUE_POSITIVE');
    expect(corpoDoVeredito(linha, 'maria', '?')?.verdict).toBe('UNSURE');
  });
  it('sem revisor ou sem link de arquivo e linha não há o que enviar', () => {
    expect(corpoDoVeredito(linha, '   ', 'VP')).toBeNull();
    expect(corpoDoVeredito({ ...linha, url: '' }, 'maria', 'VP')).toBeNull();
    expect(corpoDoVeredito({ ...linha, url: 'https://github.com/acme/loja/blob/abc/arquivo.java' }, 'maria', 'VP')).toBeNull();
  });
});

describe('chaveDoVeredito', () => {
  it('identifica o achado e o revisor sem o veredito', () => {
    expect(chaveDoVeredito(linha, ' maria ')).toEqual({ ruleId: 'sentinel-sql-injection', filePath: 'acme/loja/src/main/java/app/UserDao.java', lineNumber: 42, reviewer: 'maria' });
    expect(chaveDoVeredito(linha, '')).toBeNull();
    expect(chaveDoVeredito({ ...linha, url: '' }, 'maria')).toBeNull();
  });
});
